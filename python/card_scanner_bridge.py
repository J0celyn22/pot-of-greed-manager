"""Long-lived stdout-streaming sidecar for the camera card scanner's live preview and detection.

Unit 4 of the camera card-scanner feature (see docs/camera-scanner-plan.md) proved the
Python-to-Java live video path end-to-end with a "dumb" feed only. Unit 6 adds the actual
detection step, and a later pass decoupled it from the capture loop: OCR now runs on its own
dedicated thread, always working on the most recently captured frame rather than a fixed-cadence
subset of frames, so a slow OCR cycle can never stall preview capture. Whatever text is read
with confidence above OCR_CONFIDENCE_THRESHOLD is pushed to Java as a "detection" event. This
script still only reports raw recognized text — resolving that text into an actual Card,
deciding whether it's confident enough to add, and the add/lock/release debounce logic all live
on the Java side (see Controller.CardScannerCoordinator and Model.CardScanner.
ScanLockDebouncer) so this stays a thin, replaceable OCR sensor rather than growing its own copy
of the app's card-matching logic.

A further pass split capture itself out from preview-sending, into three threads that hand
frames off to each other rather than two: stream_preview_frames() used to call
VideoCapture.read() directly, throttled to TARGET_PREVIEW_FPS by sleeping between reads. Any
capture backend that doesn't discard frames it hasn't been asked for yet (not all do, despite
the CAP_PROP_BUFFERSIZE hint set in main()) turns that sleep into a growing backlog of stale
frames, since the next read() only advances one buffered frame at a time rather than jumping
straight to whatever the camera is showing right now — observed in practice as preview latency
present from the very first frame, collapsing the effective preview frame rate within seconds.
run_capture_loop() now owns every call to VideoCapture.read(), running flat-out on its own
thread with nothing else interleaved, and stream_preview_frames()/run_detection_loop() both just
read whatever it most recently published — see run_capture_loop()'s own docstring for the full
rationale.

Protocol: unlike python/cardmarket_bridge.py, which is strictly request-in / response-out, this
script's stdout is an ASYNC EVENT STREAM — one JSON object per line, pushed by this process on
its own schedule, not in response to a specific request:
  {"type": "status", "status": "camera_opened"}
  {"type": "frame", "jpeg_base64": "<base64-encoded JPEG bytes>"}
  {"type": "detection", "candidates": [{"text": "...", "confidence": 0.87}, ...]}
  {"type": "error", "message": "<description>"}
A "detection" event's candidates list is ordered highest-confidence first and may be empty (a
detection cycle ran but nothing crossed OCR_CONFIDENCE_THRESHOLD) — it is never omitted or
skipped just because it's empty, since Java's debounce logic needs to see "nothing detected this
cycle" as its own event, not infer it from a gap between frame events.
Java's write side (stdin here) stays request-shaped, but one-way — no response line is paired
with a command:
  {"action": "shutdown"}
Because the main thread's time is spent in the preview-send loop, not in a blocking read on
stdin, a dedicated background thread listens for stdin commands throughout this process's life;
it does not read every camera frame itself (see listen_for_commands()/main() below). The
preview-send loop itself no longer touches the camera at all — see run_capture_loop() — so it
can never be blocked waiting on VideoCapture.read() either.

Which camera to open is set once at startup via a `--camera-index N` argument (default 0), not a
command this long-lived process listens for — Unit 10 added a "choose camera" button on the Java
side, but switching cameras restarts the whole sidecar on a new index rather than reopening the
device mid-session (see Controller.CardScannerCoordinator's own comments for why).

A separate, short-lived invocation with a `--list-cameras` argument skips the whole camera-open/
streaming flow above entirely: it probes a handful of device indices, reports which ones opened
successfully as a single `{"type": "camera_list", "cameras": [...]}` line, and exits. This is
deliberately its own process rather than a command sent to an already-running instance of this
script — that instance's process only exists at all if its own camera already opened
successfully (see main() below), so a command-based approach couldn't discover a working camera
in the case that actually matters most: the default camera failing to open at all. See
list_available_cameras() for the probe itself.

Same stdout-fd-corruption fix as cardmarket_bridge.py, and for the same category of reason:
opencv-python (and, as of Unit 6, rapidocr/onnxruntime) is exactly the kind of native-backed
library (camera-backend init banners, codec warnings, ONNX Runtime session-creation logging) that
can write straight to the real stdout file descriptor regardless of what sys.stdout points at in
Python — see that script's own docstring for the full incident this was traced from. The fix has
to run before the cv2 and rapidocr imports below, for the same reason it has to run before
cardmarket_bridge.py's seleniumbase import: once a third-party import has a chance to write a
startup banner, it is too late to redirect it.
"""

import os
import sys

# Duplicate the real stdout file descriptor before the cv2 import below gets a chance to write
# to it, then repoint fd 1 (and the Python-level sys.stdout object) at stderr for the rest of
# this process's life. send_response() is the only function allowed to write through STDOUT_FD
# — see cardmarket_bridge.py's docstring for the full rationale, which applies here unchanged.
STDOUT_FD = os.dup(sys.stdout.fileno())
os.dup2(sys.stderr.fileno(), sys.stdout.fileno())
sys.stdout = open(1, "w", buffering=1, closefd=False)

import base64  # noqa: E402 - after the fd redirection above, which must run first
import json  # noqa: E402
import threading  # noqa: E402
import time  # noqa: E402

import cv2  # noqa: E402
from rapidocr import RapidOCR  # noqa: E402

# Which OS camera device to open when --camera-index isn't given on the command line — see
# parse_camera_index_arg(). Kept as a named default rather than an inline literal so main() and
# this comment stay in one place.
DEFAULT_CAMERA_INDEX = 0

# How many camera indices list_available_cameras() probes (0 up to, but not including, this
# value). Starting point covering "built-in webcam plus one or two USB cameras" — a machine with
# more than this many cameras attached is an edge case not worth a configurable option for yet.
MAX_CAMERAS_TO_PROBE = 5

# Preview frame rate sent to Java. OCR detection is no longer tied to this rate — see
# run_detection_loop() — so this only governs how often stream_preview_frames() captures,
# encodes, and sends a "frame" event. Starting point per the project's plan doc; tune once this
# is actually running against real hardware.
TARGET_PREVIEW_FPS = 12

# Capture resolution requested from the camera at startup, in main(). Left unrequested before,
# capture ran at whatever resolution the camera/backend defaulted to, which on some hardware is
# far higher than a card scanner needs — every extra pixel costs more JPEG-encode time in
# stream_preview_frames() and more OCR time in run_detection_loop(), on every single frame/cycle.
# VideoCapture.set() is itself best-effort, same caveat as CAP_PROP_BUFFERSIZE below: a camera
# that can't produce this exact size negotiates its own closest match rather than failing.
# Starting point, not tuned against real hardware — high enough that print-code text stays
# legible to OCR after rapid-scan mode's own crop, low enough to meaningfully bound worst-case
# per-frame cost on a camera that would otherwise default much higher.
CAPTURE_FRAME_WIDTH = 1280
CAPTURE_FRAME_HEIGHT = 720

# JPEG quality (0-100) for preview frames. Preview only needs to look reasonable on screen, not
# be detection-grade, so this favors smaller/faster frames over maximum fidelity.
JPEG_QUALITY = 70

# How long run_detection_loop() sleeps between polls of the shared latest-frame slot when it has
# already processed the newest frame available. Short enough to add negligible latency once a
# new frame does show up, long enough not to spin the detection thread's CPU core between OCR
# cycles.
DETECTION_POLL_INTERVAL_SECONDS = 0.01

# Same idea as DETECTION_POLL_INTERVAL_SECONDS, but for stream_preview_frames()'s own poll of
# the shared latest-frame slot when nothing newer than the last frame it sent has arrived yet.
PREVIEW_POLL_INTERVAL_SECONDS = 0.005

# How long run_capture_loop() waits after a failed VideoCapture.read() before retrying. This
# loop otherwise paces itself against nothing but the camera/backend's own speed (see its own
# docstring for why), so this exists purely to avoid spinning a full CPU core re-attempting
# reads if the webcam disconnects outright.
FAILED_READ_RETRY_INTERVAL_SECONDS = 0.1

# How long main() waits for run_capture_loop()'s thread to notice shutdown_event and exit on
# its own before releasing the camera anyway. Generous relative to a single read() call under
# normal conditions, not a tuned value — see run_capture_loop()'s own docstring for what happens
# if this elapses while that thread is still blocked inside read().
CAPTURE_THREAD_JOIN_TIMEOUT_SECONDS = 2.0

# Minimum OCR confidence (RapidOCR's own per-line score, 0-1) for a recognized text line to be
# forwarded to Java at all. Starting value, not tuned against any real scan yet — see
# Model.Database.CardNameIndex's own javadoc for the matching threshold on the Java side
# (edit-distance for print codes), which has the same "needs real data to tune" caveat.
OCR_CONFIDENCE_THRESHOLD = 0.6

# Caps how many recognized lines get sent per detection cycle, so a frame full of flavor-text
# noise doesn't turn into an oversized "candidates" array Java has to try matching one by one.
MAX_DETECTION_CANDIDATES = 5

# Caps how many CPU threads onnxruntime (the inference engine behind RapidOCR here) is allowed
# to use for a single OCR call. RapidOCR's own default leaves this unset (-1), which onnxruntime
# interprets as "one thread per physical core," each one spinning (busy-waiting, not sleeping)
# between operators by default rather than parking — and since run_detection_loop() runs
# continuously with no rate cap of its own, an unbounded pool competes for CPU with
# run_capture_loop() and stream_preview_frames() (and the JVM on the Java side of this pipe) on
# every single OCR cycle, not just occasionally. Leaving at least one core of headroom keeps
# those other threads from being squeezed out by OCR specifically. Not a tuned value — a
# starting point that scales down gracefully on a low-core machine and doesn't hand out more
# threads than a model this small benefits from on a many-core one.
OCR_MAX_THREADS = max(1, min(4, (os.cpu_count() or 4) - 1))

# Constructed once, lazily, by get_ocr_engine() below and reused for the process's whole life —
# RapidOCR() loads its models on construction (auto-downloaded to the package directory on the
# very first run anywhere on the machine, then cached locally), which is too slow to redo on
# every detection cycle. Stays None if construction ever fails, so detection can be cleanly
# disabled for the session without taking the whole sidecar (and the still-working preview) down
# with it.
ocr_engine = None
ocr_engine_failed = False

# The most recently captured frame, handed off from run_capture_loop() (the dedicated capture
# thread) to both stream_preview_frames() (the preview-send thread) and run_detection_loop()
# (the detection thread) without a queue: both readers always work on whatever is newest here,
# never a backlog, since a card held up to the camera is best served by the freshest frame
# available rather than catching up on stale ones once encoding or OCR falls behind.
# latest_frame_id increments on every capture so a reader can tell whether a new frame has
# arrived since the last one it processed. Both fields are only ever read or written together,
# under latest_frame_lock.
latest_frame = None
latest_frame_id = 0
latest_frame_lock = threading.Lock()

# Set by a "set_detection_roi" command from Java (see listen_for_commands and
# parse_detection_roi_request): None means run OCR on the full captured frame — the default —
# otherwise an (x, y, width, height) tuple of fractions in [0, 1] of the frame's own dimensions
# to crop to before OCR, "rapid scanning mode"'s actual speed lever. A single reference, swapped
# atomically under the GIL by listen_for_commands' own thread; unlike latest_frame/
# latest_frame_id above, this is one field rather than a pair that has to move together, so no
# separate lock is needed to read or write it safely from run_detection_loop's thread.
detection_roi = None

# Returned by parse_detection_roi_request() to mean "this command was malformed; leave
# detection_roi exactly as it was" — distinct from a valid parse that legitimately returns None
# (meaning "explicitly disable cropping"), since both are otherwise indistinguishable sentinels.
_ROI_PARSE_FAILED = object()

shutdown_event = threading.Event()


def log(message):
    """Diagnostic output goes to stderr; STDOUT_FD (the real, untouched stdout) is reserved for
    the JSON event stream via send_response() — same discipline as cardmarket_bridge.py's log().
    """
    print(message, file=sys.stderr, flush=True)


def send_response(response_dict):
    """The only function in this script allowed to write to the real stdout (STDOUT_FD). Writes
    and flushes directly against the duplicated file descriptor, bypassing Python's own stdout
    buffering/object layer entirely — same approach as cardmarket_bridge.py's send_response().
    """
    line = (json.dumps(response_dict) + "\n").encode("utf-8")
    os.write(STDOUT_FD, line)


def get_ocr_engine():
    """Lazily constructs and caches the module-level OCR engine on first use, so model loading
    happens once, after the webcam is already confirmed open, rather than delaying startup (or
    failing outright) before Java even knows the camera worked. Returns None if construction
    fails, logging the failure once rather than retrying (and re-failing) every detection cycle.

    Uses RapidOCR's default model configuration — Chinese and English text recognition, which
    also covers accented Latin-script text (French, Spanish, German, Italian, Portuguese) at
    reduced accuracy for the accented characters specifically, tolerable here since matching
    on the Java side already strips diacritics before comparing (see
    Utils.CardTextMatcher#normalizeForNameCompare / Utils.CardNameUtils#normalizeForCompare).
    Japanese and Korean card text will not read reliably against this default configuration —
    RapidOCR supports dedicated language packs for those (Rec.lang_type), but wiring one up needs
    a real decision about which non-Latin languages actually matter for this collection, which is
    a Unit 7-style follow-up rather than a default to guess at here.

    Also caps onnxruntime's own thread pool at OCR_MAX_THREADS — see that constant's own comment
    for why an unbounded pool competes with the capture and preview-send threads (and the JVM)
    rather than just using otherwise-idle cores.
    """
    global ocr_engine, ocr_engine_failed
    if ocr_engine is not None or ocr_engine_failed:
        return ocr_engine
    try:
        ocr_engine = RapidOCR(params={
            "EngineConfig.onnxruntime.intra_op_num_threads": OCR_MAX_THREADS,
            "EngineConfig.onnxruntime.inter_op_num_threads": OCR_MAX_THREADS,
        })
        log("OCR engine loaded.")
    except Exception as ocr_load_error:  # noqa: BLE001 - any failure here should degrade, not crash
        ocr_engine_failed = True
        send_response({
            "type": "error",
            "message": f"Could not load the OCR engine; card detection is disabled for this "
                       f"session, but the preview will keep working. ({ocr_load_error})",
        })
        log(f"Failed to load OCR engine: {ocr_load_error}")
    return ocr_engine


def run_detection(frame):
    """Runs OCR on a single frame and returns the recognized text lines whose confidence clears
    OCR_CONFIDENCE_THRESHOLD, ordered highest-confidence first and capped at
    MAX_DETECTION_CANDIDATES. Returns an empty list (never None) if the engine isn't available or
    nothing on the frame was read confidently — an empty result is a normal, expected outcome for
    most detection cycles (most frames aren't holding a card up to the camera), not an error.
    """
    engine = get_ocr_engine()
    if engine is None:
        return []

    try:
        result = engine(frame)
    except Exception as ocr_call_error:  # noqa: BLE001 - one bad frame shouldn't end detection
        log(f"OCR call failed on a frame, skipping this detection cycle: {ocr_call_error}")
        return []

    if not result or not result.txts:
        return []

    scored_lines = [
        (text.strip(), score) for text, score in zip(result.txts, result.scores)
        if text and text.strip() and score >= OCR_CONFIDENCE_THRESHOLD
    ]
    scored_lines.sort(key=lambda scored_line: scored_line[1], reverse=True)
    return scored_lines[:MAX_DETECTION_CANDIDATES]


def crop_frame_to_roi(frame, roi):
    """Returns a cropped copy of frame for the given (x, y, width, height) fraction tuple (see
    parse_detection_roi_request), converting fractions to pixel bounds against this specific
    frame's own dimensions so the same ROI works regardless of the camera's actual resolution.
    Bounds are clamped defensively in case rounding ever pushes a computed edge a pixel past the
    frame's own — OCR running on a very slightly smaller-than-requested crop is harmless; an
    index error taking down the detection thread over a one-pixel rounding difference is not.
    """
    frame_height, frame_width = frame.shape[:2]
    roi_x, roi_y, roi_width, roi_height = roi

    left = max(0, min(frame_width, round(roi_x * frame_width)))
    top = max(0, min(frame_height, round(roi_y * frame_height)))
    right = max(left, min(frame_width, round((roi_x + roi_width) * frame_width)))
    bottom = max(top, min(frame_height, round((roi_y + roi_height) * frame_height)))

    return frame[top:bottom, left:right].copy()


def run_detection_loop():
    """Runs for the sidecar's whole life on its own thread, independent of and never blocking
    stream_preview_frames()'s capture loop. Each cycle waits (via a short poll, see
    DETECTION_POLL_INTERVAL_SECONDS) for a frame newer than the last one it processed, then runs
    OCR on whatever is currently newest in the shared latest_frame slot — never a queued backlog,
    since working through stale frames after falling behind would only add latency to detections
    that matter, not reduce it. When detection_roi is set, OCR runs on a crop of that frame (see
    crop_frame_to_roi) instead of the whole thing — "rapid scanning mode"'s actual speed lever,
    since less pixels in means less OCR time per cycle; when it's None, this runs on the full
    frame exactly as before that mode existed.

    A "detection" event is sent after every OCR cycle this loop actually runs, including empty
    results — same contract as before this loop existed, so Java's debounce logic still sees
    "nothing detected this cycle" as its own event. Detection cadence is now whatever OCR
    inference time on this machine allows, rather than a fixed target; ScanLockDebouncer's
    lock/release timing is wall-clock-based specifically so it doesn't depend on that cadence
    being regular (see its own javadoc on the Java side). Each cycle's OCR wall-clock time is
    logged so the actual achievable detection rate on this machine is visible instead of assumed.
    """
    last_processed_frame_id = 0

    while not shutdown_event.is_set():
        with latest_frame_lock:
            frame_to_process = latest_frame
            frame_to_process_id = latest_frame_id

        if frame_to_process is None or frame_to_process_id == last_processed_frame_id:
            time.sleep(DETECTION_POLL_INTERVAL_SECONDS)
            continue

        last_processed_frame_id = frame_to_process_id
        current_roi = detection_roi
        if current_roi is not None:
            frame_to_process = crop_frame_to_roi(frame_to_process, current_roi)

        detection_start_time = time.time()
        scored_candidates = run_detection(frame_to_process)
        detection_elapsed_ms = (time.time() - detection_start_time) * 1000
        log(f"OCR cycle took {detection_elapsed_ms:.0f}ms "
            f"({len(scored_candidates)} candidate(s) above threshold).")
        send_response({
            "type": "detection",
            "candidates": [
                {"text": text, "confidence": score} for text, score in scored_candidates
            ],
        })


def parse_camera_index_arg():
    """Reads a `--camera-index N` argument from sys.argv, defaulting to DEFAULT_CAMERA_INDEX if
    it's absent or its value isn't a plain integer. A malformed value is logged and treated the
    same as an absent one rather than crashing the sidecar over a bad argument.
    """
    for argument_index, argument in enumerate(sys.argv):
        if argument == "--camera-index" and argument_index + 1 < len(sys.argv):
            raw_value = sys.argv[argument_index + 1]
            try:
                return int(raw_value)
            except ValueError:
                log(f"Ignoring malformed --camera-index value {raw_value!r}; using "
                    f"{DEFAULT_CAMERA_INDEX}.")
                return DEFAULT_CAMERA_INDEX
    return DEFAULT_CAMERA_INDEX


def list_available_cameras():
    """Probes camera indices 0 through MAX_CAMERAS_TO_PROBE - 1 by attempting to open, then
    immediately releasing, each one, and returns whichever indices actually opened. Runs to
    completion and returns rather than streaming anything — called once from main()'s
    `--list-cameras` branch, not from the ordinary frame-streaming path.

    Deliberately synchronous and blocking: this only ever runs from the short-lived
    `--list-cameras` invocation (see this script's module docstring), which has nothing else to
    do while probing, unlike the main streaming loop where a slow blocking call would stall live
    preview frames.
    """
    available_camera_indices = []
    for camera_index in range(MAX_CAMERAS_TO_PROBE):
        probe_capture = cv2.VideoCapture(camera_index)
        if probe_capture.isOpened():
            available_camera_indices.append(camera_index)
        probe_capture.release()
    return available_camera_indices


def parse_detection_roi_request(request):
    """Validates a "set_detection_roi" command's fields and returns either None (run OCR on the
    full frame) or an (x, y, width, height) tuple of fractions in [0, 1] of the frame's own
    dimensions for run_detection_loop() to crop to. Returns _ROI_PARSE_FAILED on any malformed
    input, logging why, so the caller can leave detection_roi exactly as it was rather than
    guessing a fallback rectangle — a bad command here is a bug on the Java side worth surfacing,
    not something to paper over silently.
    """
    if not request.get("enabled", False):
        return None

    try:
        roi_x = float(request["x"])
        roi_y = float(request["y"])
        roi_width = float(request["width"])
        roi_height = float(request["height"])
    except (KeyError, TypeError, ValueError) as parse_error:
        log(f"Malformed set_detection_roi command, ignoring: {parse_error}")
        return _ROI_PARSE_FAILED

    roi_is_in_bounds = (
            0.0 <= roi_x < 1.0 and 0.0 <= roi_y < 1.0
            and 0.0 < roi_width <= 1.0 - roi_x and 0.0 < roi_height <= 1.0 - roi_y
    )
    if not roi_is_in_bounds:
        log(f"set_detection_roi fields out of [0, 1] bounds, ignoring: "
            f"x={roi_x}, y={roi_y}, width={roi_width}, height={roi_height}")
        return _ROI_PARSE_FAILED

    return (roi_x, roi_y, roi_width, roi_height)


def listen_for_commands():
    """Runs on its own thread for this process's whole life, reading one-way commands from
    stdin. Has to be a separate thread rather than a periodic non-blocking check on the main
    thread, because the main thread spends nearly all of its time blocked inside
    VideoCapture.read() — a blocking stdin readline() there would stall frame capture, and a
    non-blocking poll would need to interrupt that read on every loop iteration for no benefit.
    Understands "shutdown" and "set_detection_roi" (see parse_detection_roi_request);
    unrecognized actions are logged and ignored rather than treated as fatal, so a future command
    type can be added on the Java side first without breaking an older running instance of this
    script.
    """
    global detection_roi
    for line in sys.stdin:
        line = line.strip()
        if not line:
            continue
        try:
            request = json.loads(line)
        except json.JSONDecodeError as decode_error:
            log(f"Bad JSON command, ignoring: {decode_error}")
            continue

        action = request.get("action")
        if action == "shutdown":
            log("Shutdown requested.")
            shutdown_event.set()
            return

        if action == "set_detection_roi":
            parsed_roi = parse_detection_roi_request(request)
            if parsed_roi is not _ROI_PARSE_FAILED:
                detection_roi = parsed_roi
                if detection_roi is None:
                    log("Detection ROI cleared; running OCR on the full frame.")
                else:
                    log(f"Detection ROI set to {detection_roi!r}.")
            continue

        log(f"Unknown action, ignoring: {action!r}")

    # stdin closed without an explicit shutdown command — the parent Java process most likely
    # exited or killed its end of the pipe. Treat that the same as an explicit shutdown rather
    # than leaving the camera loop running forever with no one left to send frames to.
    log("stdin closed without an explicit shutdown request; stopping.")
    shutdown_event.set()


def run_capture_loop(capture):
    """Runs for the sidecar's whole life on its own thread: repeatedly calls
    VideoCapture.read() on the already-opened capture as fast as the camera and its backend
    will allow, with no throttling and no other work (no encoding, no sending, no OCR)
    interleaved, and publishes each successfully read frame to the shared latest_frame slot
    (under latest_frame_lock) for stream_preview_frames() and run_detection_loop() to pick up,
    each on its own thread.

    This exists as its own thread, separate from stream_preview_frames(), because a single loop
    that reads a frame, then encodes/sends/sleeps to hit TARGET_PREVIEW_FPS, then reads again,
    calls read() slower than the camera actually produces frames whenever the encode/send/sleep
    side takes any real time at all — and not every VideoCapture backend discards frames it
    couldn't hand out yet in the meantime (see the CAP_PROP_BUFFERSIZE hint set in main(), which
    is best-effort and not honored by every backend). When a backend doesn't discard them, read()
    starts handing back whatever it already had buffered rather than the actual newest frame, and
    that backlog compounds every cycle this loop doesn't call read() again fast enough — observed
    in practice as preview latency present from the very first frame, then the effective preview
    frame rate collapsing well below TARGET_PREVIEW_FPS within seconds. Calling read() in its own
    thread that does nothing else keeps the gap between two read() calls as small as the hardware
    allows regardless of how slow encoding, sending, or OCR are running, so nothing downstream of
    this thread can ever cause that backlog to build.

    A per-frame failed read is reported as a non-fatal "error" event and this thread sleeps
    briefly (see FAILED_READ_RETRY_INTERVAL_SECONDS) before retrying, rather than treated as a
    reason to stop — a single dropped frame (camera momentarily busy, a driver hiccup) shouldn't
    end the session, the same tolerance this loop's logic had before it was its own thread.

    Note that main()'s capture.release() runs on a different thread than this one (after joining
    it — see main()) once shutdown_event is set; if this thread is still blocked inside a
    single read() call when that join times out, release() could run concurrently with it. That
    risk is accepted rather than solved here, the same "best-effort, not a startup blocker" spirit
    as the CAP_PROP_BUFFERSIZE hint above — there is no cross-platform way to forcibly interrupt
    a blocked VideoCapture.read() call, and the process is exiting either way.
    """
    global latest_frame, latest_frame_id

    while not shutdown_event.is_set():
        frame_read_ok, frame = capture.read()
        if not frame_read_ok:
            send_response({"type": "error", "message": "Failed to read a frame from the webcam."})
            time.sleep(FAILED_READ_RETRY_INTERVAL_SECONDS)
            continue

        with latest_frame_lock:
            latest_frame = frame
            latest_frame_id += 1


def stream_preview_frames():
    """Sends each genuinely new frame published to the shared latest_frame slot (by
    run_capture_loop(), on its own thread — see that function's own docstring) as a throttled
    JSON "frame" event, until shutdown_event is set.

    This loop never calls VideoCapture.read() itself and never blocks on the camera in any way.
    A slow encode/send cycle here can only ever delay when the *next* preview frame goes out,
    never which frame gets sent — the shared slot always holds whatever run_capture_loop() most
    recently read, so this loop can never fall behind onto a backlog of stale frames the way a
    single combined read+encode+send loop could.
    """
    frame_interval_seconds = 1.0 / TARGET_PREVIEW_FPS
    last_sent_frame_id = 0

    while not shutdown_event.is_set():
        cycle_start_time = time.time()

        with latest_frame_lock:
            frame_to_send = latest_frame
            frame_to_send_id = latest_frame_id

        if frame_to_send is None or frame_to_send_id == last_sent_frame_id:
            time.sleep(PREVIEW_POLL_INTERVAL_SECONDS)
            continue
        last_sent_frame_id = frame_to_send_id

        encode_ok, jpeg_bytes = cv2.imencode(
            ".jpg", frame_to_send, [cv2.IMWRITE_JPEG_QUALITY, JPEG_QUALITY])
        if not encode_ok:
            log("Failed to JPEG-encode a captured frame; skipping it.")
            continue

        jpeg_base64 = base64.b64encode(jpeg_bytes).decode("ascii")
        send_response({"type": "frame", "jpeg_base64": jpeg_base64})

        elapsed_seconds = time.time() - cycle_start_time
        remaining_seconds = frame_interval_seconds - elapsed_seconds
        if remaining_seconds > 0:
            time.sleep(remaining_seconds)


def main():
    if "--list-cameras" in sys.argv:
        log("Probing for available cameras...")
        available_camera_indices = list_available_cameras()
        send_response({"type": "camera_list", "cameras": available_camera_indices})
        log(f"Camera probe found {len(available_camera_indices)} camera(s): "
            f"{available_camera_indices}")
        return

    camera_index = parse_camera_index_arg()
    log("Card scanner bridge starting...")

    command_thread = threading.Thread(
        target=listen_for_commands, name="stdin-command-listener", daemon=True)
    command_thread.start()

    capture = cv2.VideoCapture(camera_index)
    if not capture.isOpened():
        send_response({
            "type": "error",
            "message": f"Could not open the webcam at index {camera_index}.",
        })
        log("Failed to open the webcam; exiting.")
        return

    # Best-effort — see CAPTURE_FRAME_WIDTH/HEIGHT's own comment for why this is requested at
    # all rather than accepting the camera's own default. Set before CAP_PROP_BUFFERSIZE below
    # simply to keep the two capture.set() calls that configure the camera itself together.
    capture.set(cv2.CAP_PROP_FRAME_WIDTH, CAPTURE_FRAME_WIDTH)
    capture.set(cv2.CAP_PROP_FRAME_HEIGHT, CAPTURE_FRAME_HEIGHT)

    # Best-effort secondary defense against backend-side frame buffering, alongside
    # run_capture_loop() (started below) actually keeping read() calls as fast as the hardware
    # allows in the first place — see that function's own docstring for why it's the real fix.
    # Not every backend honors this property; silently having no effect is fine here, not a
    # reason to fail startup over it.
    capture.set(cv2.CAP_PROP_BUFFERSIZE, 1)

    send_response({"type": "status", "status": "camera_opened"})
    log("Webcam opened. Streaming preview frames...")

    capture_thread = threading.Thread(
        target=run_capture_loop, args=(capture,), name="card-scanner-capture", daemon=True)
    capture_thread.start()

    detection_thread = threading.Thread(
        target=run_detection_loop, name="card-scanner-detection", daemon=True)
    detection_thread.start()

    try:
        stream_preview_frames()
    finally:
        # Give run_capture_loop() a chance to notice shutdown_event and exit on its own before
        # releasing the camera out from under it — see that function's own docstring for the
        # accepted, bounded risk if it's still blocked inside a single read() call once this
        # times out.
        capture_thread.join(timeout=CAPTURE_THREAD_JOIN_TIMEOUT_SECONDS)
        capture.release()
        log("Webcam released. Card scanner bridge exiting.")


if __name__ == "__main__":
    main()