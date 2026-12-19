package Model.Database;

import org.json.JSONObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * The ygoprodeck version pair stored at the last download of each file, and the last version seen, in one small JSON file.
 */
final class YgoprodeckVersionStore {

    private static final Logger logger = LoggerFactory.getLogger(YgoprodeckVersionStore.class);
    private static final String LAST_SEEN_KEY = "_lastSeen";

    private final Path file;
    private JSONObject content;

    YgoprodeckVersionStore(Path file) {
        this.file = file;
    }

    synchronized YgoprodeckVersion recorded(String fileName) {
        return read(fileName);
    }

    synchronized YgoprodeckVersion lastSeen() {
        return read(LAST_SEEN_KEY);
    }

    synchronized void record(String fileName, YgoprodeckVersion version) {
        write(fileName, version);
    }

    synchronized void recordLastSeen(YgoprodeckVersion version) {
        write(LAST_SEEN_KEY, version);
    }

    private YgoprodeckVersion read(String key) {
        JSONObject entry = load().optJSONObject(key);
        if (entry == null || !entry.has("database_version") || !entry.has("last_update")) {
            return null;
        }
        return new YgoprodeckVersion(entry.getString("database_version"), entry.getString("last_update"));
    }

    private void write(String key, YgoprodeckVersion version) {
        load().put(key, new JSONObject()
                .put("database_version", version.databaseVersion())
                .put("last_update", version.lastUpdate()));
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, content.toString(2), StandardCharsets.UTF_8);
        } catch (IOException exception) {
            logger.warn("Could not save the ygoprodeck versions: {}", exception.getMessage());
        }
    }

    private JSONObject load() {
        if (content == null) {
            content = new JSONObject();
            if (Files.exists(file)) {
                try {
                    content = new JSONObject(Files.readString(file, StandardCharsets.UTF_8));
                } catch (Exception exception) {
                    logger.warn("Could not read the ygoprodeck versions, starting again: {}", exception.getMessage());
                }
            }
        }
        return content;
    }
}
