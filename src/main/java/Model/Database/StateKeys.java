package Model.Database;

/**
 * The {@code meta} keys of the card store that hold the update state (they replace {@code versions.json},
 * {@code revision.txt} and {@code invalidated_paths.txt}).
 */
final class StateKeys {

    /**
     * {@code ygoprodeck.version.<file>}: the {@code database_version} and {@code last_update} seen when the file was
     * downloaded, {@code _lastSeen} for the last check.
     */
    static final String VERSION_PREFIX = "ygoprodeck.version.";

    /**
     * The ygoresources revision of the last run that read every manifest.
     */
    static final String REVISION = "ygoresources.revision";

    /**
     * The files still to fetch, one local path per line.
     */
    static final String STALE_PATHS = "ygoresources.stale_paths";

    static final String LEGACY_IMPORTED = "legacy_state_imported";

    private static final char SEPARATOR = '\t';

    private StateKeys() {
    }

    static String pair(String databaseVersion, String lastUpdate) {
        return databaseVersion + SEPARATOR + lastUpdate;
    }

    /**
     * @return the two parts of a stored pair, or {@code null} when the text is not a pair
     */
    static String[] splitPair(String text) {
        if (text == null) {
            return null;
        }
        int separatorIndex = text.indexOf(SEPARATOR);
        if (separatorIndex < 0) {
            return null;
        }
        return new String[]{text.substring(0, separatorIndex), text.substring(separatorIndex + 1)};
    }
}
