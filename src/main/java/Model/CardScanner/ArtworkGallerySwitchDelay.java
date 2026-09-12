package Model.CardScanner;

import java.util.Optional;
import java.util.function.LongSupplier;

/**
 * Holds back a single pending value for a fixed window once {@link #start()} is called, so a
 * caller showing a multi-artwork gallery can give the user a last chance to act on it before a
 * newly detected card is allowed to replace it.
 *
 * <p>{@code Controller.CardScannerCoordinator} starts the window the moment a multi-artwork
 * gallery is shown, then {@link #hold} whatever a later, genuinely different detection resolved
 * to instead of acting on it right away, and {@link #takeIfDue} on every following detection
 * cycle to find out once the window has elapsed and it's time to actually apply that resolution.
 * {@link #endEarly()} lets the window close ahead of schedule — the coordinator calls this once an
 * artwork from the currently-showing gallery is actually added, since a deliberate pick means the
 * next differing detection no longer needs to wait.
 *
 * <p>Deliberately holds no notion of "genuinely different" itself — like {@link
 * ScanLockDebouncer}, that comparison (matching OCR candidates against what's currently shown)
 * stays with the caller; this class only tracks the window and the one pending value.
 *
 * @param <T> the type of value held while the window is open — {@code CardScannerCoordinator}
 *            uses this for a small record bundling a {@code CardTextMatcher.Resolution} with the
 *            tab index and tree view it was detected against.
 */
public class ArtworkGallerySwitchDelay<T> {

    private final long delayMillis;
    private final LongSupplier clockMillis;

    private long delayUntilMillis = 0;
    private T pendingValue;

    /**
     * @param delayMillis how long {@link #isActive()} reports {@code true} after each
     *                     {@link #start()} call.
     */
    public ArtworkGallerySwitchDelay(long delayMillis) {
        this(delayMillis, System::currentTimeMillis);
    }

    /**
     * Package-private constructor taking an injectable clock, mirroring {@link ScanLockDebouncer}'s
     * own overload, so this class's tests don't depend on real wall-clock delays.
     */
    ArtworkGallerySwitchDelay(long delayMillis, LongSupplier clockMillis) {
        this.delayMillis = delayMillis;
        this.clockMillis = clockMillis;
    }

    /**
     * Opens (or re-opens) the delay window, running {@link #delayMillis} from now. Does not touch
     * any value already held by {@link #hold} — starting a fresh window is what the coordinator
     * does every time a new multi-artwork gallery is shown, independent of whether an earlier
     * gallery's pending value is still waiting to be taken.
     */
    public void start() {
        delayUntilMillis = clockMillis.getAsLong() + delayMillis;
    }

    /**
     * @return whether the delay window is currently open. {@code false} both before the first
     * {@link #start()} call and once the window has elapsed or been ended early.
     */
    public boolean isActive() {
        return clockMillis.getAsLong() < delayUntilMillis;
    }

    /**
     * Records {@code value} as the pending value to hand back once the window elapses, replacing
     * whatever value was previously held. Overwriting rather than queueing is deliberate: only the
     * most recently detected card matters once the window closes, and doing this does not extend
     * or restart the window itself (only {@link #start()} does that).
     */
    public void hold(T value) {
        pendingValue = value;
    }

    /**
     * Closes the delay window immediately, regardless of how much of it was left — called once an
     * artwork from the currently-showing gallery is actually added, so the very next genuinely
     * different detection is no longer held back. Does not affect any value already held by
     * {@link #hold}; a still-pending value becomes immediately due, since {@link #isActive()} now
     * reports {@code false}.
     */
    public void endEarly() {
        delayUntilMillis = 0;
    }

    /**
     * @return the pending value, clearing it, if one is currently held and the delay window has
     * elapsed (or been ended early); {@link Optional#empty()} otherwise, including while a value is
     * held but the window is still active.
     */
    public Optional<T> takeIfDue() {
        if (pendingValue == null || isActive()) {
            return Optional.empty();
        }
        T dueValue = pendingValue;
        pendingValue = null;
        return Optional.of(dueValue);
    }

    /**
     * Resets to a fresh, inactive state with no pending value — call at the start of a new scanner
     * session so a leftover window or value from a previous session can't affect it.
     */
    public void reset() {
        delayUntilMillis = 0;
        pendingValue = null;
    }
}