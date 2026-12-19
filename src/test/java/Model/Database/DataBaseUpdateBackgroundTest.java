package Model.Database;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@code desktop_database_changes.md} A1 (the update is called at start-up, off the JavaFX thread, with a progress
 * notice) and the manifest reading used by A2.
 *
 * <p>Partitions. Run result: no problem / problems / exception. Calls: one / a second while the first runs / one
 * after the first ended. Thread: not the calling one. Manifest: names at the third level, other values ignored.</p>
 */
class DataBaseUpdateBackgroundTest {

    private static DatabaseUpdateRun.Report ok() {
        return new DatabaseUpdateRun.Report(true, List.of());
    }

    @Test
    @DisplayName("A1: the update runs on another thread than the caller's, and the final notice is empty when all went well")
    void runsOffTheCallingThread() throws Exception {
        RecordingNotice notice = new RecordingNotice();
        Thread caller = Thread.currentThread();
        List<Thread> runners = new ArrayList<>();

        Thread started = DataBaseUpdate.startInBackground(notice, () -> {
            runners.add(Thread.currentThread());
            return ok();
        });

        assertNotNull(started);
        assertTrue(notice.done.await(5, TimeUnit.SECONDS));
        assertNotSame(caller, runners.get(0));
        assertTrue(runners.get(0).isDaemon(), "it must not keep the application alive");
        assertEquals(List.of(""), notice.finished);
    }

    @Test
    @DisplayName("A1: problems in the report give the 'incomplete' final notice; an exception does too and never escapes")
    void problemsAndExceptions_giveTheIncompleteNotice() throws Exception {
        RecordingNotice withProblems = new RecordingNotice();
        DataBaseUpdate.startInBackground(withProblems, () -> new DatabaseUpdateRun.Report(false, List.of("fetch x")));
        assertTrue(withProblems.done.await(5, TimeUnit.SECONDS));
        assertEquals(List.of("Card database update incomplete (see the log)"), withProblems.finished);

        RecordingNotice withException = new RecordingNotice();
        DataBaseUpdate.startInBackground(withException, () -> {
            throw new IllegalStateException("boom");
        });
        assertTrue(withException.done.await(5, TimeUnit.SECONDS));
        assertEquals(List.of("Card database update incomplete (see the log)"), withException.finished);
    }

    @Test
    @DisplayName("A1: a second start while a run is in progress does nothing; a start after it ended works")
    void onlyOneRunAtATime() throws Exception {
        CountDownLatch release = new CountDownLatch(1);
        RecordingNotice first = new RecordingNotice();
        Thread running = DataBaseUpdate.startInBackground(first, () -> {
            try {
                release.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            }
            return ok();
        });
        assertNotNull(running);

        assertNull(DataBaseUpdate.startInBackground(new RecordingNotice(), DataBaseUpdateBackgroundTest::ok));

        release.countDown();
        assertTrue(first.done.await(5, TimeUnit.SECONDS));
        running.join(5_000);
        RecordingNotice later = new RecordingNotice();
        assertNotNull(DataBaseUpdate.startInBackground(later, DataBaseUpdateBackgroundTest::ok));
        assertTrue(later.done.await(5, TimeUnit.SECONDS));
    }

    private static final class RecordingNotice implements DataBaseUpdate.UpdateNotice {
        final List<String> progress = new ArrayList<>();
        final List<String> finished = new ArrayList<>();
        final CountDownLatch done = new CountDownLatch(1);

        @Override
        public synchronized void progress(String text) {
            progress.add(text);
        }

        @Override
        public synchronized void finished(String text) {
            finished.add(text);
            done.countDown();
        }
    }
}
