package Model.Database;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@code card-database.md}, section 3, "Independent steps" ({@code [S4-93]}), and
 * {@code desktop_database_changes.md} A2. Scenarios follow the phone's {@code CardDataUpdaterTest}
 * (F: an unreadable revision does not cancel the cardinfo update; G: an interrupted download does not advance the revision).
 *
 * <p>Partitions. Local revision: 0 (first run) / behind / current. Remote revision: readable / not. Manifests: all read /
 * one unreadable. Named files: all fetched / one fails. Other steps: daily rule fails or not; the card file refresh
 * fails or not. Checks: which files were fetched, the order (card file last), whether the revision advanced, the report.</p>
 */
class DatabaseUpdateRunTest {

    private static final String CARD_FILE = "/db/ygoprodeck/cardinfo.json";

    private static DatabaseUpdateRun.Report run(FakeEnvironment environment) {
        return new DatabaseUpdateRun(environment, text -> {
        }).run();
    }

    @Test
    @DisplayName("Everything works: the manifest of the held revision is read once, the named files and the card file are fetched, the revision advances to 8")
    void everythingWorks_advancesTheRevision() {
        FakeEnvironment environment = new FakeEnvironment();
        environment.manifests.put(5, Set.of("fr", "LOB-EN"));

        DatabaseUpdateRun.Report report = run(environment);

        assertEquals(List.of(5), environment.manifestRequests, "a manifest holds every change since its revision: one request");
        assertEquals(8, environment.writtenRevision);
        assertTrue(report.revisionAdvanced());
        assertTrue(report.problems().isEmpty());
        assertEquals(3, environment.fetched.size());
        assertEquals(CARD_FILE, environment.fetched.get(2), "the card file is refreshed last, after the name files it depends on");
    }

    @Test
    @DisplayName("F: the remote revision cannot be read: the daily rule and the refetch still run, the revision stays")
    void unreadableRevision_doesNotCancelTheRest() {
        FakeEnvironment environment = new FakeEnvironment();
        environment.remote = null;

        DatabaseUpdateRun.Report report = run(environment);

        assertEquals(List.of(CARD_FILE), environment.fetched);
        assertNull(environment.writtenRevision);
        assertFalse(report.revisionAdvanced());
        assertFalse(report.problems().isEmpty());
    }

    @Test
    @DisplayName("An unreadable manifest: the daily rule and the card file are still handled, the revision does not advance")
    void unreadableManifest_revisionStays() {
        FakeEnvironment environment = new FakeEnvironment();
        environment.unreadableManifests.add(5);

        DatabaseUpdateRun.Report report = run(environment);

        assertTrue(environment.fetched.contains(CARD_FILE));
        assertNull(environment.writtenRevision);
        assertFalse(report.revisionAdvanced());
    }

    @Test
    @DisplayName("G: a named file that cannot be fetched stays in the saved stale list, which is the work queue: the revision advances, the other files are still fetched")
    void failedNamedFile_staysQueued() {
        FakeEnvironment environment = new FakeEnvironment();
        environment.manifests.put(5, Set.of("fr", "ja"));
        environment.failingFetches.add("/db/ygoresources/fr.json");

        DatabaseUpdateRun.Report report = run(environment);

        assertTrue(environment.fetched.contains("/db/ygoresources/ja.json"));
        assertTrue(environment.fetched.contains(CARD_FILE));
        assertTrue(environment.isStale("/db/ygoresources/fr.json"));
        assertEquals(8, environment.writtenRevision);
        assertTrue(report.revisionAdvanced());
        assertFalse(report.problems().isEmpty());
    }

    @Test
    @DisplayName("Interrupted run: the revision was already recorded before the first file was fetched, so the next run does not replay the manifests")
    void interruptedRun_revisionAlreadyRecorded() {
        FakeEnvironment environment = new FakeEnvironment() {
            @Override
            public boolean refetch(String localPath) {
                if (!fetched.isEmpty()) {
                    throw new Error("process killed");
                }
                return super.refetch(localPath);
            }
        };
        environment.manifests.put(5, Set.of("fr", "ja"));

        assertThrows(Error.class, () -> run(environment));

        assertEquals(8, environment.writtenRevision);
    }

    @Test
    @DisplayName("The stale list could not be saved: the revision stays, so the manifests are read again next time")
    void staleListNotSaved_revisionStays() {
        FakeEnvironment environment = new FakeEnvironment();
        environment.manifests.put(5, Set.of("fr"));
        environment.staleSetSaved = false;

        DatabaseUpdateRun.Report report = run(environment);

        assertNull(environment.writtenRevision);
        assertFalse(report.revisionAdvanced());
        assertFalse(report.problems().isEmpty());
    }

    @Test
    @DisplayName("Manifest names that are not files of the database (site scripts, indexes) are ignored: no problem, nothing fetched for them")
    void unknownManifestNames_areIgnored() {
        FakeEnvironment environment = new FakeEnvironment() {
            @Override
            public String markStale(String manifestName) {
                if (manifestName.equals("fr")) {
                    return super.markStale(manifestName);
                }
                return null;
            }
        };
        environment.manifests.put(5, Set.of("fr", "list_tl.js", "faq.js", "printcode", "card"));

        DatabaseUpdateRun.Report report = run(environment);

        assertEquals(List.of("/db/ygoresources/fr.json", CARD_FILE), environment.fetched);
        assertTrue(report.problems().isEmpty());
        assertTrue(report.revisionAdvanced());
    }

    @Test
    @DisplayName("Entries left in the saved stale list by earlier versions (not held, Konami ID files) are dropped before fetching, not downloaded")
    void oldStaleEntries_arePrunedBeforeTheFetch() {
        FakeEnvironment environment = new FakeEnvironment();
        environment.stale.add("/db/ygoprodeck/konamiId/12345.json");
        environment.stale.add("/db/ygoresources/printcode/LOB-EN.json");
        environment.notWanted.add("/db/ygoprodeck/konamiId/12345.json");

        run(environment);

        assertFalse(environment.fetched.contains("/db/ygoprodeck/konamiId/12345.json"));
        assertTrue(environment.fetched.contains("/db/ygoresources/printcode/LOB-EN.json"));
    }

    @Test
    @DisplayName("A5: five failures in a row stop the loop; the files not tried stay stale for the next launch")
    void fiveFailuresInARow_stopTheLoop() {
        FakeEnvironment environment = new FakeEnvironment();
        Set<String> names = new LinkedHashSet<>();
        for (int i = 0; i < 10; i++) {
            names.add("S" + i);
            environment.failingFetches.add("/db/ygoresources/S" + i + ".json");
        }
        environment.manifests.put(5, names);

        DatabaseUpdateRun.Report report = run(environment);

        assertEquals(5, environment.fetched.size());
        assertEquals(8, environment.writtenRevision, "the stale list is the work queue");
        assertTrue(report.problems().stream().anyMatch(problem -> problem.contains("5 failures in a row")), report.problems().toString());
        assertTrue(environment.isStale(CARD_FILE), "the card file was not reached and stays stale");
    }

    @Test
    @DisplayName("A5: a success resets the count: four failures, a success, four failures do not stop the loop")
    void successResetsTheCount() {
        FakeEnvironment environment = new FakeEnvironment();
        Set<String> names = new LinkedHashSet<>();
        for (int i = 0; i < 9; i++) {
            names.add("S" + i);
            if (i != 4) {
                environment.failingFetches.add("/db/ygoresources/S" + i + ".json");
            }
        }
        environment.manifests.put(5, names);

        run(environment);

        assertEquals(10, environment.fetched.size(), "9 sets and the card file");
    }

    @Test
    @DisplayName("A6: the Konami IDs a manifest names have their not-found answer cleared")
    void manifestKonamiIds_clearNotFound() {
        FakeEnvironment environment = new FakeEnvironment();
        environment.manifestKonamiIds.put(5, Set.of(9248, 9249));

        run(environment);

        assertEquals(Set.of(9248, 9249), environment.clearedNotFound);
    }

    @Test
    @DisplayName("Progress: the notice counts the files fetched, from 1 to the total")
    void progressNotice_countsFiles() {
        FakeEnvironment environment = new FakeEnvironment();
        environment.manifests.put(5, Set.of("fr", "ja"));
        List<String> notices = new ArrayList<>();

        new DatabaseUpdateRun(environment, notices::add).run();

        assertEquals("Checking for card database updates...", notices.get(0));
        assertTrue(notices.contains("Updating the card database (1/3)..."), notices.toString());
        assertTrue(notices.contains("Updating the card database (3/3)..."), notices.toString());
    }

    @Test
    @DisplayName("A failing daily rule does not stop the manifests or the refetch")
    void failingDailyRule_isIndependent() {
        FakeEnvironment environment = new FakeEnvironment();
        environment.manifests.put(5, Set.of("fr"));
        environment.versionRuleFails = true;

        DatabaseUpdateRun.Report report = run(environment);

        assertEquals(List.of("/db/ygoresources/fr.json"), environment.fetched);
        assertEquals(8, environment.writtenRevision);
        assertFalse(report.problems().isEmpty());
    }

    @Test
    @DisplayName("A failing card file refresh does not keep the revision from advancing (it is not named by a manifest)")
    void failingCardFile_doesNotBlockTheRevision() {
        FakeEnvironment environment = new FakeEnvironment();
        environment.failingFetches.add(CARD_FILE);

        DatabaseUpdateRun.Report report = run(environment);

        assertEquals(8, environment.writtenRevision);
        assertTrue(environment.isStale(CARD_FILE), "it stays stale for the next run");
        assertFalse(report.problems().isEmpty());
    }

    @Test
    @DisplayName("First run (local revision 0): no manifest is read, the revision is recorded")
    void firstRun_recordsTheRevision() {
        FakeEnvironment environment = new FakeEnvironment();
        environment.local = 0;
        environment.unreadableManifests.addAll(List.of(0, 1, 2, 3));

        run(environment);

        assertTrue(environment.manifestRequests.isEmpty());
        assertEquals(8, environment.writtenRevision);
        assertTrue(environment.markedStale.isEmpty());
    }

    @Test
    @DisplayName("Nothing new (local equals remote): no manifest is requested, the revision is rewritten as it is, nothing but the daily rule is fetched")
    void nothingNew_fetchesOnlyWhatIsStale() {
        FakeEnvironment environment = new FakeEnvironment();
        environment.local = 8;

        run(environment);

        assertTrue(environment.manifestRequests.isEmpty());
        assertEquals(List.of(CARD_FILE), environment.fetched);
        assertEquals(8, environment.writtenRevision);
    }

    @Test
    @DisplayName("A throwing refetch is a problem in the report, never an exception")
    void throwingRefetch_isReported() {
        FakeEnvironment environment = new FakeEnvironment() {
            @Override
            public boolean refetch(String localPath) {
                throw new IllegalStateException("boom");
            }
        };
        environment.manifests.put(5, Set.of("fr"));

        DatabaseUpdateRun.Report report = run(environment);

        assertTrue(report.revisionAdvanced(), "the stale list is the work queue, the revision was recorded before the fetches");
        assertFalse(report.problems().isEmpty());
    }

    private static class FakeEnvironment implements DatabaseUpdateRun.Environment {
        final Map<Integer, Set<String>> manifests = new HashMap<>();
        final Set<Integer> unreadableManifests = new HashSet<>();
        final Set<String> stale = new LinkedHashSet<>();
        final Set<String> failingFetches = new HashSet<>();
        final List<String> fetched = new ArrayList<>();
        final List<String> markedStale = new ArrayList<>();
        final List<Integer> manifestRequests = new ArrayList<>();
        final Map<Integer, Set<Integer>> manifestKonamiIds = new HashMap<>();
        final Set<Integer> clearedNotFound = new HashSet<>();
        final Set<String> notWanted = new HashSet<>();
        int local = 5;
        Integer remote = 8;
        boolean versionRuleFails;
        boolean staleSetSaved = true;
        Integer writtenRevision;

        @Override
        public int localRevision() {
            return local;
        }

        @Override
        public int remoteRevision() throws Exception {
            if (remote == null) {
                throw new java.io.IOException("offline");
            }
            return remote;
        }

        @Override
        public DatabaseUpdateRun.ManifestChanges manifestChanges(int revision) throws Exception {
            manifestRequests.add(revision);
            if (unreadableManifests.contains(revision)) {
                throw new java.io.IOException("manifest " + revision);
            }
            return new DatabaseUpdateRun.ManifestChanges(manifests.getOrDefault(revision, Set.of()),
                    manifestKonamiIds.getOrDefault(revision, Set.of()));
        }

        @Override
        public void clearNotFound(Set<Integer> konamiIds) {
            clearedNotFound.addAll(konamiIds);
        }

        @Override
        public String markStale(String manifestName) {
            String path = "/db/ygoresources/" + manifestName + ".json";
            stale.add(path);
            markedStale.add(manifestName);
            return path;
        }

        @Override
        public void markVersionedFilesStale() throws Exception {
            if (versionRuleFails) {
                throw new IllegalStateException("daily rule");
            }
            stale.add(CARD_FILE);
        }

        @Override
        public List<String> staleLocalPaths() {
            return new ArrayList<>(stale);
        }

        @Override
        public boolean isStale(String localPath) {
            return stale.contains(localPath);
        }

        @Override
        public boolean refetch(String localPath) {
            fetched.add(localPath);
            if (failingFetches.contains(localPath)) {
                return false;
            }
            stale.remove(localPath);
            return true;
        }

        @Override
        public void pruneStale() {
            stale.removeAll(notWanted);
        }

        @Override
        public boolean staleSetSaved() {
            return staleSetSaved;
        }

        @Override
        public void writeLocalRevision(int revision) {
            writtenRevision = revision;
        }
    }
}
