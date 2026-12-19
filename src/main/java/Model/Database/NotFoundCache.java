package Model.Database;

import java.nio.file.Paths;

import static Model.FilePaths.databaseDir;

/**
 * Persistent record of Konami IDs that the remote database does not recognise (HTTP 400 / 404), so the same failing
 * request is not repeated. An answer is kept until the ygoprodeck {@code database_version} changes (no timer); see
 * {@link NotFoundAnswers}. File: {@code <databaseDir>/ygoprodeck/konamiId/not_found_cache.json}.
 *
 * <p>Call {@link #clearAll()} to force an immediate retry of every ID (hook this to the "force reload" button when it
 * is added).
 */
public class NotFoundCache {

    private static final NotFoundAnswers ANSWERS = new NotFoundAnswers(
            databaseDir.resolve(Paths.get("ygoprodeck", "konamiId", "not_found_cache.json")),
            YgoprodeckVersions::currentDatabaseVersion);

    /**
     * Returns {@code true} when {@code konamiId} was answered "not found" under the current database version.
     */
    public static boolean isKnownNotFound(int konamiId) {
        return ANSWERS.isKnownNotFound(konamiId);
    }

    /**
     * Records {@code konamiId} as not found under the current database version.
     */
    public static void markAsNotFound(int konamiId) {
        ANSWERS.markAsNotFound(konamiId);
    }

    /**
     * Forgets the answers of the given Konami IDs (a manifest named them).
     */
    public static void clear(java.util.Set<Integer> konamiIds) {
        ANSWERS.clear(konamiIds);
    }

    /**
     * Forgets every answer.
     */
    public static void clearAll() {
        ANSWERS.clearAll();
    }

    /**
     * Returns the number of answers kept (valid or not). Useful for diagnostics.
     */
    public static int size() {
        return ANSWERS.size();
    }
}
