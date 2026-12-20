package Model.Database;

import Model.Database.Store.CardStore;
import org.json.JSONObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static Model.FilePaths.databaseDir;

/**
 * Keeps the {@code print_code} table of the card store in step with the ygoresources set files
 * ({@code <databaseDir>/ygoresources/printcode/<set code>.json}, a suffix to Konami ID object): one set file replaces
 * its own rows ({@code card-database.md} section 5). The set files stay on disk as the unit that is downloaded; the
 * table is what the program reads.
 */
final class PrintCodeImporter {

    private static final Logger logger = LoggerFactory.getLogger(PrintCodeImporter.class);
    private static final String DIRECTORY_NAME = "printcode";

    private PrintCodeImporter() {
    }

    static Path directory() {
        return databaseDir.resolve(Paths.get("ygoresources", DIRECTORY_NAME));
    }

    /**
     * Called after a file was downloaded: a set file replaces its rows in the store; any other file is ignored. Never
     * throws, so that a store problem cannot break a download.
     */
    static void afterFileWritten(Path file) {
        if (!isSetFile(file)) {
            return;
        }
        try {
            importFile(CardStores.shared(), file);
        } catch (RuntimeException exception) {
            logger.warn("The print codes of {} were not stored: {}", file, exception.getMessage());
        }
    }

    static boolean isSetFile(Path file) {
        Path parent = file.getParent();
        return parent != null && parent.getFileName() != null && parent.getFileName().toString().equals(DIRECTORY_NAME)
                && file.getFileName().toString().endsWith(".json");
    }

    /**
     * Reads one set file and replaces the rows of its set.
     *
     * @return {@code false} when the file is not a readable suffix to Konami ID object (nothing is stored)
     */
    static boolean importFile(CardStore store, Path file) {
        String name = file.getFileName().toString();
        String setCode = name.substring(0, name.length() - ".json".length());
        try {
            store.putPrintCodes(setCode, parse(Files.readString(file, StandardCharsets.UTF_8)));
            return true;
        } catch (IOException | RuntimeException exception) {
            logger.warn("The set file {} cannot be read: {}", file, exception.getMessage());
            return false;
        }
    }

    static Map<String, Integer> parse(String text) {
        JSONObject object = new JSONObject(text);
        Map<String, Integer> suffixes = new HashMap<>();
        for (String suffix : object.keySet()) {
            suffixes.put(suffix, object.getInt(suffix));
        }
        return suffixes;
    }

    /**
     * Stores the sets the store does not hold yet: the sets that {@code _sets.txt} lists (each file is downloaded first
     * when it is not held, as {@link Database#openJson} does) and any other set file found in the folder.
     *
     * @param listedSetCodes the set codes of {@code _sets.txt}, or {@code null} when the list is not available
     */
    static void importMissing(CardStore store, List<String> listedSetCodes) {
        Set<String> held = store.heldSetCodes();
        if (listedSetCodes != null) {
            for (String setCode : listedSetCodes) {
                if (!held.contains(setCode)) {
                    importDownloaded(store, setCode + ".json");
                }
            }
        }
        File[] files = directory().toFile().listFiles((folder, name) -> name.endsWith(".json"));
        if (files == null) {
            return;
        }
        Set<String> heldAfter = store.heldSetCodes();
        for (File file : files) {
            String name = file.getName();
            if (!heldAfter.contains(name.substring(0, name.length() - ".json".length()))) {
                importFile(store, file.toPath());
            }
        }
    }

    private static void importDownloaded(CardStore store, String fileName) {
        JSONObject content = Database.openJson(fileName);
        if (content == null) {
            return;
        }
        String setCode = fileName.substring(0, fileName.length() - ".json".length());
        Map<String, Integer> suffixes = new HashMap<>();
        for (String suffix : content.keySet()) {
            suffixes.put(suffix, content.getInt(suffix));
        }
        store.putPrintCodes(setCode, suffixes);
    }
}
