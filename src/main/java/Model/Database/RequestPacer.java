package Model.Database;

import java.util.function.LongSupplier;

/**
 * Spaces the start of network requests: at most {@code requestsPerSecond} per second, shared by every thread that uses
 * the same pacer. Unlike a semaphore, which only limits how many requests run at once, it limits how fast they start.
 * No credit is saved while idle, so a pause is never followed by a burst.
 */
public final class RequestPacer {

    private final long intervalNanoseconds;
    private final LongSupplier nanoClock;
    private final Sleeper sleeper;
    private long nextSlot;
    private boolean started;
    public RequestPacer(int requestsPerSecond) {
        this(requestsPerSecond, System::nanoTime, RequestPacer::sleepThread);
    }

    RequestPacer(int requestsPerSecond, LongSupplier nanoClock, Sleeper sleeper) {
        if (requestsPerSecond <= 0) {
            throw new IllegalArgumentException("requestsPerSecond must be positive: " + requestsPerSecond);
        }
        this.intervalNanoseconds = 1_000_000_000L / requestsPerSecond;
        this.nanoClock = nanoClock;
        this.sleeper = sleeper;
    }

    private static void sleepThread(long nanoseconds) {
        try {
            Thread.sleep(nanoseconds / 1_000_000L, (int) (nanoseconds % 1_000_000L));
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * Blocks until a request may start.
     */
    public void acquire() {
        long waitNanoseconds;
        synchronized (this) {
            long now = nanoClock.getAsLong();
            long slot = started ? Math.max(now, nextSlot) : now;
            started = true;
            nextSlot = slot + intervalNanoseconds;
            waitNanoseconds = slot - now;
        }
        if (waitNanoseconds > 0) {
            sleeper.sleep(waitNanoseconds);
        }
    }

    /**
     * Waits for a number of nanoseconds; replaced in tests.
     */
    interface Sleeper {
        void sleep(long nanoseconds);
    }
}
