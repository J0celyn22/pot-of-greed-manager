package Model.Database;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Optional;

/**
 * The pair {@code checkDBVer.php} returns, e.g. {@code {"database_version":"148.34","last_update":"2026-12-13 00:05:44"}},
 * compared as text (no time zone).
 */
record YgoprodeckVersion(String databaseVersion, String lastUpdate) {

    static Optional<YgoprodeckVersion> parse(String answer) {
        try {
            JSONArray array = new JSONArray(answer);
            if (array.isEmpty()) {
                return Optional.empty();
            }
            JSONObject entry = array.getJSONObject(0);
            if (!entry.has("database_version") || !entry.has("last_update")) {
                return Optional.empty();
            }
            return Optional.of(new YgoprodeckVersion(entry.getString("database_version"), entry.getString("last_update")));
        } catch (RuntimeException exception) {
            return Optional.empty();
        }
    }

    /**
     * Tells whether this (the remote pair) differs from the pair stored at the last download; nothing stored counts as
     * different.
     */
    boolean isNewerThan(YgoprodeckVersion stored) {
        return !this.equals(stored);
    }
}
