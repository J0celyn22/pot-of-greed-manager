package Model.Database;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Consumer;

/**
 * One run of the database update ({@code card-database.md}, section 3, "Independent steps", {@code [S4-93]}).
 *
 * <p>The steps are separate and a failure in one never cancels another: (1) read the ygoresources revision and the
 * manifests between the held one and the current one, and mark the files they name as stale; (2) apply the daily rule
 * to the ygoprodeck files; (3) fetch every stale file, the card file last; (4) record the new revision. The revision
 * advances only when the remote revision and every manifest could be read and every file those manifests named is no
 * longer stale; otherwise the next run reads the same manifests again, which is harmless. A run never throws: what
 * went wrong is in the {@link Report}.</p>
 *
 * <p>The network and the files are behind {@link Environment} so that the rules are tested without them.</p>
 */
public final class DatabaseUpdateRun {

    private static final Logger logger = LoggerFactory.getLogger(DatabaseUpdateRun.class);
    private static final String CARD_FILE_NAME = "cardinfo.json";
    private static final int MAX_FAILURES_IN_A_ROW = 5;
    private final Environment environment;
    private final Consumer<String> notice;

    public DatabaseUpdateRun(Environment environment, Consumer<String> notice) {
        this.environment = environment;
        this.notice = notice != null ? notice : text -> {
        };
    }

    private static boolean isCardFile(String localPath) {
        return Paths.get(localPath).getFileName().toString().equals(CARD_FILE_NAME);
    }

    /**
     * Runs all the steps.
     */
    public Report run() {
        List<String> problems = new ArrayList<>();
        notice.accept("Checking for card database updates...");

        Set<String> ignoredNames = new TreeSet<>();
        Integer newRevision = null;
        boolean manifestsComplete = false;
        try {
            int remote = environment.remoteRevision();
            int local = environment.localRevision();
            manifestsComplete = true;
            if (local != 0 && local < remote) {
                try {
                    ManifestChanges changes = environment.manifestChanges(local);
                    environment.clearNotFound(changes.konamiIds());
                    for (String name : changes.names()) {
                        if (environment.markStale(name) == null) {
                            ignoredNames.add(name);
                        }
                    }
                } catch (Exception exception) {
                    manifestsComplete = false;
                    problems.add("manifest " + local + ": " + exception);
                }
            }
            newRevision = remote;
        } catch (Exception exception) {
            problems.add("revision: " + exception);
        }

        try {
            environment.markVersionedFilesStale();
        } catch (Exception exception) {
            problems.add("daily rule: " + exception);
        }

        environment.pruneStale();

        boolean revisionAdvanced = false;
        if (newRevision != null && manifestsComplete) {
            if (environment.staleSetSaved()) {
                try {
                    environment.writeLocalRevision(newRevision);
                    revisionAdvanced = true;
                } catch (Exception exception) {
                    problems.add("revision not recorded: " + exception);
                }
            } else {
                problems.add("the list of stale files could not be saved, the revision stays");
            }
        }

        List<String> stalePaths = new ArrayList<>(environment.staleLocalPaths());
        stalePaths.sort((first, second) -> Boolean.compare(isCardFile(first), isCardFile(second)));
        int position = 0;
        int failuresInARow = 0;
        for (String path : stalePaths) {
            position++;
            notice.accept("Updating the card database (" + position + "/" + stalePaths.size() + ")...");
            boolean fetched;
            try {
                fetched = environment.refetch(path);
                if (!fetched) {
                    problems.add("not fetched: " + path);
                }
            } catch (Exception exception) {
                fetched = false;
                problems.add("fetch " + path + ": " + exception);
            }
            failuresInARow = fetched ? 0 : failuresInARow + 1;
            if (failuresInARow >= MAX_FAILURES_IN_A_ROW) {
                problems.add("stopped after " + MAX_FAILURES_IN_A_ROW + " failures in a row, "
                        + (stalePaths.size() - position) + " file(s) left for the next launch");
                break;
            }
        }

        if (!ignoredNames.isEmpty()) {
            logger.info("Database update: {} manifest name(s) are not held or not files of the card database, ignored: {}",
                    ignoredNames.size(), ignoredNames);
        }
        for (String problem : problems) {
            logger.warn("Database update: {}", problem);
        }
        return new Report(revisionAdvanced, problems);
    }

    /**
     * What a run needs from the outside world.
     */
    public interface Environment {
        int localRevision() throws Exception;

        int remoteRevision() throws Exception;

        /**
         * What the manifest of a revision says changed since that revision.
         */
        ManifestChanges manifestChanges(int revision) throws Exception;

        /**
         * Forgets the "not found" answers of the given Konami IDs (the source has news about them).
         */
        void clearNotFound(Set<Integer> konamiIds);

        /**
         * Marks the file behind a manifest name as stale.
         *
         * @return its local path, or {@code null} when the name is not a known file
         */
        String markStale(String manifestName);

        /**
         * Marks the ygoprodeck files stale when their version differs from the one stored at the last download.
         */
        void markVersionedFilesStale() throws Exception;

        List<String> staleLocalPaths();

        boolean isStale(String localPath);

        /**
         * Drops from the stale list the entries that are not worth a download (not held, or files no longer read).
         */
        void pruneStale();

        /**
         * Tells whether the list of stale files is saved on disk, so that a run cut short is continued by the next one.
         */
        boolean staleSetSaved();

        /**
         * Fetches one stale file.
         *
         * @return {@code true} when the file is now current
         */
        boolean refetch(String localPath) throws Exception;

        void writeLocalRevision(int revision) throws Exception;
    }

    /**
     * The files of the Desktop's database (names with extension, e.g. {@code en.json}, {@code LOB-EN.json}) and the Konami
     * IDs a manifest lists.
     */
    public record ManifestChanges(Set<String> names, Set<Integer> konamiIds) {
    }

    /**
     * What a run did.
     *
     * @param revisionAdvanced whether the new revision was recorded
     * @param problems         one line per step that failed, empty when everything worked
     */
    public record Report(boolean revisionAdvanced, List<String> problems) {
    }
}
