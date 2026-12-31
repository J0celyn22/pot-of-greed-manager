package Utils;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Temporary diagnostic for the slow startup: logs where a thread is every half second during the
 * first moments of the application. To be removed once the slow parts are known.
 */
public final class StartupSampler {

    private static final Logger logger = LoggerFactory.getLogger(StartupSampler.class);

    private static final long PERIOD_MILLISECONDS = 500;
    private static final long DURATION_MILLISECONDS = 45_000;
    private static final int TOP_FRAMES = 3;
    private static final int APPLICATION_FRAMES = 6;
    private static final List<String> APPLICATION_PACKAGES =
            List.of("Controller.", "Model.", "View.", "Utils.", "Main.");

    private static final AtomicLong markings = new AtomicLong();
    private static final AtomicLong repeatedMarkings = new AtomicLong();

    private StartupSampler() {
    }

    public static void countMarking(boolean repeated) {
        markings.incrementAndGet();
        if (repeated) {
            repeatedMarkings.incrementAndGet();
        }
    }

    /**
     * Samples {@code target} from a background thread until the sampling duration has elapsed.
     */
    public static void start(Thread target) {
        Thread sampler = new Thread(() -> sample(target), "startup-sampler");
        sampler.setDaemon(true);
        sampler.start();
    }

    private static void sample(Thread target) {
        long start = System.currentTimeMillis();
        long elapsed = 0;
        while (elapsed < DURATION_MILLISECONDS) {
            try {
                Thread.sleep(PERIOD_MILLISECONDS);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                return;
            }
            elapsed = System.currentTimeMillis() - start;
            logger.info("SAMPLE {} ms, gc {} ms, markings {} ({} repeated), {} | {}", elapsed,
                    garbageCollectionMilliseconds(), markings.get(), repeatedMarkings.get(),
                    target.getState(), describe(target.getStackTrace()));
        }
    }

    private static long garbageCollectionMilliseconds() {
        long total = 0;
        for (GarbageCollectorMXBean collector : ManagementFactory.getGarbageCollectorMXBeans()) {
            total += Math.max(0, collector.getCollectionTime());
        }
        return total;
    }

    /**
     * @return the innermost frames, then the innermost application frames below them, on one line
     */
    static String describe(StackTraceElement[] stack) {
        List<String> frames = new ArrayList<>();
        int applicationFrames = 0;
        for (int i = 0; i < stack.length && applicationFrames < APPLICATION_FRAMES; i++) {
            boolean application = APPLICATION_PACKAGES.stream().anyMatch(stack[i].getClassName()::startsWith);
            if (application) {
                applicationFrames++;
            }
            if (application || i < TOP_FRAMES) {
                String className = stack[i].getClassName();
                frames.add(className.substring(className.lastIndexOf('.') + 1) + "."
                        + stack[i].getMethodName() + ":" + stack[i].getLineNumber());
            }
        }
        return String.join(" < ", frames);
    }
}
