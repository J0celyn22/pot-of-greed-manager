package Model.Database;

import Model.Database.Store.CardStore;
import org.json.JSONObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * Imports once, into a new store, the small state files that the store replaces: {@code ygoprodeck/versions.json},
 * {@code ygoresources/revision.txt}, {@code ygoresources/invalidated_paths.txt} and
 * {@code ygoprodeck/konamiId/not_found_cache.json}. The files are left on disk and never read again.
 */
final class LegacyStateImport {

    private static final Logger logger = LoggerFactory.getLogger(LegacyStateImport.class);

    private LegacyStateImport() {
    }

    static void run(CardStore store, Path databaseDirectory) {
        if (store.meta(StateKeys.LEGACY_IMPORTED) != null) {
            return;
        }
        store.inTransaction(() -> {
            importVersions(store, databaseDirectory.resolve(Paths.get("ygoprodeck", "versions.json")));
            importRevision(store, databaseDirectory.resolve(Paths.get("ygoresources", "revision.txt")));
            importStalePaths(store, databaseDirectory.resolve(Paths.get("ygoresources", "invalidated_paths.txt")));
            importNotFound(store, databaseDirectory.resolve(Paths.get("ygoprodeck", "konamiId", "not_found_cache.json")));
            store.setMeta(StateKeys.LEGACY_IMPORTED, "1");
            return null;
        });
    }

    private static void importVersions(CardStore store, Path file) {
        String text = read(file);
        if (text == null) {
            return;
        }
        try {
            JSONObject content = new JSONObject(text);
            for (String key : content.keySet()) {
                JSONObject entry = content.optJSONObject(key);
                if (entry != null && entry.has("database_version") && entry.has("last_update")) {
                    store.setMeta(StateKeys.VERSION_PREFIX + key,
                            StateKeys.pair(entry.getString("database_version"), entry.getString("last_update")));
                }
            }
        } catch (RuntimeException exception) {
            logger.warn("The earlier versions file {} is not imported: {}", file, exception.getMessage());
        }
    }

    private static void importRevision(CardStore store, Path file) {
        String text = read(file);
        if (text != null && text.trim().matches("\\d+")) {
            store.setMeta(StateKeys.REVISION, text.trim());
        }
    }

    private static void importStalePaths(CardStore store, Path file) {
        String text = read(file);
        if (text == null) {
            return;
        }
        Set<String> paths = new LinkedHashSet<>();
        for (String line : text.split("\\R")) {
            if (!line.trim().isEmpty()) {
                paths.add(line.trim());
            }
        }
        store.setMeta(StateKeys.STALE_PATHS, String.join("\n", paths));
    }

    private static void importNotFound(CardStore store, Path file) {
        String text = read(file);
        if (text == null) {
            return;
        }
        try {
            JSONObject content = new JSONObject(text);
            Map<String, String> answers = new HashMap<>();
            for (String key : content.keySet()) {
                Object recorded = content.get(key);
                if (recorded instanceof String version && key.matches("\\d+")) {
                    answers.put(key, version);
                }
            }
            store.saveNegatives(answers);
        } catch (RuntimeException exception) {
            logger.warn("The earlier not-found file {} is not imported: {}", file, exception.getMessage());
        }
    }

    private static String read(Path file) {
        if (!Files.isRegularFile(file)) {
            return null;
        }
        try {
            return Files.readString(file, StandardCharsets.UTF_8);
        } catch (IOException exception) {
            logger.warn("Could not read {}: {}", file, exception.getMessage());
            return null;
        }
    }
}
