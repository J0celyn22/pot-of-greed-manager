package Model.Database;

import Model.Database.Source.JsonPullReader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;


public class FileFetcher {

    private static final Logger logger = LoggerFactory.getLogger(FileFetcher.class);

    // -------------------------------------------------------------------------
    // Invalidated-paths set: persisted to disk so it survives restarts.
    // Files in this set are known to be stale; they are re-fetched on next use
    // (and by the update that runs at startup). The old local copy is kept
    // intact until the new version has been successfully downloaded, so the
    // application continues to work when offline.
    // -------------------------------------------------------------------------
    private static final Set<String> invalidatedPaths = Collections.synchronizedSet(new HashSet<>());

    static {
        loadInvalidatedPaths();
    }

    /**
     * Marks a local path as stale and persists the updated set to disk.
     */
    public static void addInvalidatedPath(String path) {
        invalidatedPaths.add(path);
        persistStalePaths();
    }
    private static final int MAX_REQUESTS_PER_SECOND = 10;
    private static final RequestPacer pacer = new RequestPacer(MAX_REQUESTS_PER_SECOND);

    /**
     * Removes a local path from the stale set (called after a successful
     * re-fetch) and persists the updated set to disk.
     */
    public static void removeInvalidatedPath(String path) {
        invalidatedPaths.remove(path);
        persistStalePaths();
    }

    /** Read-only view of the current stale-path set (used by DataBaseUpdate). */
    public static Set<String> getInvalidatedPaths() {
        return Collections.unmodifiableSet(invalidatedPaths);
    }

    // -------------------------------------------------------------------------
    private static final int CONNECT_TIMEOUT_MILLISECONDS = 15_000;
    private static final int READ_TIMEOUT_MILLISECONDS = 60_000;

    /**
     * Marks a local path as stale without writing the set to disk; the caller saves it once with
     * {@link #persistStalePaths()} (saving after each of thousands of marks rewrites the whole file every time).
     */
    public static void addInvalidatedPathWithoutSaving(String path) {
        invalidatedPaths.add(path);
    }

    /**
     * Removes from the stale set every path the predicate does not keep. The caller saves the set afterwards.
     *
     * @return the number of paths removed
     */
    public static int retainInvalidatedPaths(java.util.function.Predicate<String> keep) {
        int before = invalidatedPaths.size();
        synchronized (invalidatedPaths) {
            invalidatedPaths.removeIf(path -> !keep.test(path));
        }
        return before - invalidatedPaths.size();
    }

    /**
     * Waits until a network request may start: 10 per second, shared by every thread and every host.
     */
    public static void awaitRequestSlot() {
        pacer.acquire();
    }

    // ------------------------------------------------------------------
    // Persistence helpers
    // ------------------------------------------------------------------

    /**
     * Loads the persisted stale-path set from the card store into memory. Called once in the static initialiser. No
     * entry simply means there are no previously-known stale files.
     */
    private static void loadInvalidatedPaths() {
        try {
            String text = CardStores.shared().meta(StateKeys.STALE_PATHS);
            if (text == null) {
                return;
            }
            for (String line : text.split("\\R")) {
                if (!line.trim().isEmpty()) {
                    invalidatedPaths.add(line.trim());
                }
            }
            if (!invalidatedPaths.isEmpty()) {
                logger.debug("Restored {} stale file(s) from previous session.", invalidatedPaths.size());
            }
        } catch (RuntimeException e) {
            logger.warn("Could not load invalidated paths: {}", e.getMessage());
        }
    }

    /**
     * Writes the stale-path set to the card store and tells whether it worked.
     */
    public static boolean persistStalePaths() {
        try {
            String text;
            synchronized (invalidatedPaths) {
                text = String.join("\n", invalidatedPaths);
            }
            CardStores.shared().setMeta(StateKeys.STALE_PATHS, text);
            return true;
        } catch (RuntimeException e) {
            logger.warn("Could not persist invalidated paths: {}", e.getMessage());
            return false;
        }
    }

    // ------------------------------------------------------------------
    // Core fetch methods
    // ------------------------------------------------------------------

    /**
     * Fetches a file specified by the given element from the remote location.
     * If the local file exists and is not stale, nothing is done.
     * If it is stale or absent, a download is attempted. On failure the old file
     * (if any) is left untouched so the application can keep working offline;
     * the path stays in {@code invalidatedPaths} for the next retry.
     */
    public static void fetchFile(String element) {
        String[] addresses = DataBaseUpdate.getAddresses(element);
        if (addresses.length == 0) {
            logger.warn("Element not found in addresses.json: {}", element);
            return;
        }
        String localPath  = addresses[0];
        String remotePath = addresses[1];
        Path localFilePath = Paths.get(localPath);

        if (Files.exists(localFilePath) && !invalidatedPaths.contains(localPath)) {
            // File exists and is not stale — nothing to do.
            return;
        }

        try {
            download(element, localPath, remotePath);
        } catch (java.io.FileNotFoundException e) {
            if (Files.exists(localFilePath)) {
                // The server says the resource no longer exists (a block or a rate limit is a
                // retry-later case, see HttpStatusPolicy): keep the local copy and stop asking for it.
                logger.info("The server no longer has {}, keeping the local copy: {}", element, e.getMessage());
                removeInvalidatedPath(localPath);
            } else {
                // No local copy exists yet — this is a genuinely missing
                // resource upstream. Re-throw so callers (e.g.
                // completeKonamiIdToPassCode) can record this in
                // NotFoundCache.
                throw new RuntimeException(e);
            }
        } catch (Exception e) {
            // Network or I/O error — keep the old file as-is and leave the path
            // in invalidatedPaths so the next call retries.
            logger.error("Error fetching file ({}): {}", element, e.getMessage());
        }
    }

    /**
     * Downloads {@code remotePath} over the local file and clears its stale mark. A response that does not look like
     * the file asked for (a rate limit or maintenance page, a truncated transfer) leaves the local file and the mark
     * as they are, so that the next call asks again.
     */
    private static void download(String element, String localPath, String remotePath) throws IOException {
        Path localFilePath = Paths.get(localPath);
        Files.createDirectories(localFilePath.getParent());
        byte[] fileBytes = fetchRemoteFile(remotePath);
        if (!isPlausibleContent(element, fileBytes)) {
            logger.warn("Fetched content for {} doesn't look valid, keeping existing local file", element);
            return;
        }
        writeFileAtomically(localFilePath, fileBytes);
        logger.debug("File fetched and saved locally: {}", localFilePath);
        PrintCodeImporter.afterFileWritten(localFilePath);
        removeInvalidatedPath(localPath);
    }

    /**
     * Writes {@code bytes} to a temporary file next to {@code target} and moves it over the target in one step, so a
     * reader never sees a half-written file.
     */
    static void writeFileAtomically(Path target, byte[] bytes) throws IOException {
        Files.createDirectories(target.getParent());
        Path temporary = Files.createTempFile(target.getParent(), target.getFileName().toString(), ".download");
        try {
            Files.write(temporary, bytes);
            try {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (java.nio.file.AtomicMoveNotSupportedException exception) {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    /**
     * Fetches a file from the remote location, using a caller-supplied remote
     * URL instead of the one stored in addresses.json.
     *
     * @param element    the element name (used to resolve the local path)
     * @param remotePath the remote URL to download from
     */
    public static void fetchFile(String element, String remotePath) {
        String[] addresses = DataBaseUpdate.getAddresses(element);
        if (addresses.length == 0) {
            logger.warn("Element not found in addresses.json");
            return;
        }

        String localPath   = addresses[0];
        Path localFilePath = Paths.get(localPath);

        if (Files.exists(localFilePath) && !invalidatedPaths.contains(localPath)) {
            return;
        }

        try {
            download(element, localPath, remotePath);
        } catch (Exception e) {
            logger.warn("Error fetching '{}' from '{}'", element, remotePath, e);
        }
    }

    /**
     * Fetches a file from the remote location using its URL.
     *
     * @param remotePath the remote URL of the file
     * @return the file's contents as a byte array
     * @throws java.io.FileNotFoundException if the server returns a 4xx status
     *         code (card/resource genuinely absent from the database) — callers
     *         should catch this specifically and record the ID in
     *         {@link NotFoundCache} so the request is not retried too soon
     * @throws IOException for any other network or I/O error
     */
    private static byte[] fetchRemoteFile(String remotePath) throws IOException {
        pacer.acquire();
        URL url = new URL(remotePath);
        HttpURLConnection connection = (HttpURLConnection) url.openConnection();
        connection.setRequestMethod("GET");
        connection.setConnectTimeout(CONNECT_TIMEOUT_MILLISECONDS);
        connection.setReadTimeout(READ_TIMEOUT_MILLISECONDS);

        int responseCode = connection.getResponseCode();
        HttpStatusPolicy.Kind kind = HttpStatusPolicy.classify(responseCode);
        if (kind == HttpStatusPolicy.Kind.NOT_FOUND) {
            // The resource does not exist on the server. FileNotFoundException lets the caller tell it from a
            // transient failure.
            throw new java.io.FileNotFoundException(
                    "Server returned HTTP " + responseCode + " for URL: " + remotePath);
        }
        if (kind == HttpStatusPolicy.Kind.RETRY_LATER) {
            throw new IOException("Server returned HTTP " + responseCode + " for URL: " + remotePath + ", retry later");
        }

        try (InputStream inputStream = connection.getInputStream();
             ByteArrayOutputStream outputStream = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[1024];
            int bytesRead;
            while ((bytesRead = inputStream.read(buffer)) != -1) {
                outputStream.write(buffer, 0, bytesRead);
            }
            return outputStream.toByteArray();
        }
    }

    /**
     * Light validation of freshly-fetched bytes before they are allowed to overwrite the
     * local cache file for {@code element}.
     *
     * <p>{@link #fetchRemoteFile} only throws when the connection itself fails or the
     * server returns a 4xx — a "successful" (2xx/3xx) response can still carry a body
     * that isn't actually the requested file (a rate-limit or maintenance page, a
     * redirect target's HTML, or a connection cut short mid-transfer). Since a write here
     * replaces whatever local copy already exists, and {@link Database#openJson} parses
     * every cached {@code .json} file at application startup, letting an implausible
     * response through would silently corrupt a previously-good file and crash the whole
     * application on every future launch.
     *
     * @param element   the filename being fetched (its extension decides which check applies)
     * @param fileBytes the bytes returned by {@link #fetchRemoteFile}
     * @return {@code false} if the content is empty or, for {@code .json} elements,
     * fails to parse as JSON — {@code true} otherwise
     */
    private static boolean isPlausibleContent(String element, byte[] fileBytes) {
        if (fileBytes == null || fileBytes.length == 0) {
            return false;
        }
        if (element != null && element.endsWith(".json")) {
            String text = new String(fileBytes, StandardCharsets.UTF_8).trim();
            if (text.isEmpty()) {
                return false;
            }
            try {
                JsonPullReader reader = new JsonPullReader(new java.io.StringReader(text));
                reader.skipValue();
                reader.requireEndOfDocument();
            } catch (IOException e) {
                return false;
            }
        }
        // Non-JSON files (images, .txt set lists, etc.): a non-empty response is the
        // best validation available without hardcoding per-format magic bytes.
        return true;
    }
}
