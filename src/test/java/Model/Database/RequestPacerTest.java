package Model.Database;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@code desktop_database_changes.md} A5 ({@code [S4-93]}): a real pacer, 10 requests per second shared by all threads;
 * the old {@code Semaphore} limited how many requests ran at once, not how many started per second.
 *
 * <p>Partitions. First request: immediate; many requests: spaced by at least one interval; idle time: no credit is
 * saved (no burst after a pause); several threads: the spacing holds for all of them together.</p>
 */
class RequestPacerTest {

    private static final long MILLISECOND = 1_000_000L;

    private final AtomicLong clock = new AtomicLong();
    private final List<Long> sleeps = new ArrayList<>();

    private RequestPacer pacer(int perSecond) {
        return new RequestPacer(perSecond, clock::get, nanoseconds -> {
            sleeps.add(nanoseconds);
            clock.addAndGet(nanoseconds);
        });
    }

    @Test
    @DisplayName("The first request does not wait")
    void firstRequest_isImmediate() {
        pacer(10).acquire();

        assertTrue(sleeps.isEmpty());
    }

    @Test
    @DisplayName("25 requests at 10 per second take at least 2.4 seconds, one interval apart")
    void manyRequests_areSpaced() {
        RequestPacer pacer = pacer(10);
        List<Long> startTimes = new ArrayList<>();

        for (int i = 0; i < 25; i++) {
            pacer.acquire();
            startTimes.add(clock.get());
        }

        for (int i = 1; i < startTimes.size(); i++) {
            assertEquals(100 * MILLISECOND, startTimes.get(i) - startTimes.get(i - 1));
        }
        assertEquals(2400 * MILLISECOND, clock.get());
    }

    @Test
    @DisplayName("After a pause there is no saved credit: the next requests are still spaced, not a burst")
    void afterPause_noBurst() {
        RequestPacer pacer = pacer(10);
        pacer.acquire();
        clock.addAndGet(5_000 * MILLISECOND);
        sleeps.clear();

        pacer.acquire();
        pacer.acquire();
        pacer.acquire();

        assertEquals(List.of(100 * MILLISECOND, 100 * MILLISECOND), sleeps, "the first is immediate, the next two wait one interval each");
    }

    @Test
    @DisplayName("Four threads together stay under the rate (real clock, 40 per second, 40 requests: at least 0.9 s)")
    void severalThreads_shareTheRate() throws Exception {
        RequestPacer pacer = new RequestPacer(40);
        CountDownLatch done = new CountDownLatch(4);
        long begin = System.nanoTime();
        for (int thread = 0; thread < 4; thread++) {
            new Thread(() -> {
                for (int i = 0; i < 10; i++) {
                    pacer.acquire();
                }
                done.countDown();
            }).start();
        }
        done.await();

        long elapsedMilliseconds = (System.nanoTime() - begin) / MILLISECOND;
        assertTrue(elapsedMilliseconds >= 900, "took " + elapsedMilliseconds + " ms");
    }

    @Test
    @DisplayName("A rate of 0 or less is refused")
    void invalidRate_isRefused() {
        assertThrows(IllegalArgumentException.class, () -> new RequestPacer(0));
    }
}
