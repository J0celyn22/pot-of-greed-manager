package Model.Database;

import java.nio.file.Paths;

import static Model.FilePaths.databaseDir;

/**
 * The ygoprodeck version pairs kept on disk ({@code <databaseDir>/ygoprodeck/versions.json}).
 */
public final class YgoprodeckVersions {

    private static final YgoprodeckVersionStore STORE = new YgoprodeckVersionStore(
            databaseDir.resolve(Paths.get("ygoprodeck", "versions.json")));

    private YgoprodeckVersions() {
    }

    static YgoprodeckVersionStore store() {
        return STORE;
    }

    /**
     * The {@code database_version} seen at the last check, or {@code null} when none was made yet.
     */
    static String currentDatabaseVersion() {
        YgoprodeckVersion seen = STORE.lastSeen();
        return seen == null ? null : seen.databaseVersion();
    }

    /**
     * The ygoprodeck {@code last_update} of the card file in use (written in the compact OuicheList as
     * {@code #card data <date>}), or {@code null} when it is not known.
     */
    public static String cardDataDate() {
        YgoprodeckVersion recorded = STORE.recorded("cardinfo.json");
        return recorded == null ? null : recorded.lastUpdate();
    }
}
