package Model.Database;

import Model.Database.Source.CardInfoReader;
import Model.Database.Source.CardInfoResult;
import org.json.JSONObject;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Where the opt-in tests find the owner's real card files, and how they read them without touching anything: the files are
 * only read, never downloaded ({@link Database#openJson} would fetch), and the card store is used through a copy. The
 * folder is the application's own database folder, or the one given with {@code -Dpogm.realDatabaseDir=<folder>} (for
 * example a frozen copy of the files of 12/12/2026), laid out as the application lays it out:
 * {@code ygoprodeck/cardinfo.json}, {@code ygoresources/name/<language>.json} and {@code cards.sqlite}.
 */
final class RealDatabaseFiles {

    static final String ENABLED_PROPERTY = "pogm.realDatabaseTests";
    static final String DIRECTORY_PROPERTY = "pogm.realDatabaseDir";

    private final Path root;

    private RealDatabaseFiles(Path root) {
        this.root = root;
    }

    static boolean enabled() {
        return Boolean.getBoolean(ENABLED_PROPERTY);
    }

    /**
     * @return {@code true} when the folder is given explicitly, so that the figures of a known date can be imposed
     */
    static boolean explicitFolder() {
        String given = System.getProperty(DIRECTORY_PROPERTY);
        return given != null && !given.isBlank();
    }

    static RealDatabaseFiles locate() {
        String given = System.getProperty(DIRECTORY_PROPERTY);
        Path folder = given != null && !given.isBlank() ? Paths.get(given) : Model.FilePaths.databaseDir;
        return new RealDatabaseFiles(folder.toAbsolutePath().normalize());
    }

    Path root() {
        return root;
    }

    Path cardFile() {
        return root.resolve("ygoprodeck").resolve(StreamedCardFiles.CARD_FILE);
    }

    Path nameIndex(String language) {
        return root.resolve("ygoresources").resolve("name").resolve(language + ".json");
    }

    Path store() {
        return root.resolve("cards.sqlite");
    }

    boolean hasCardFile() {
        return Files.isRegularFile(cardFile());
    }

    CardInfoResult readCardInfo() throws IOException {
        try (Reader reader = Files.newBufferedReader(cardFile(), StandardCharsets.UTF_8)) {
            return CardInfoReader.read(reader, true);
        }
    }

    /**
     * The name indexes that are held, by language code, each as English name (or name of its language) to Konami IDs.
     */
    Map<String, Map<String, List<Integer>>> readNameIndexes() throws IOException {
        Map<String, Map<String, List<Integer>>> indexes = new HashMap<>();
        for (String language : CardIndexSync.LANGUAGES) {
            Path file = nameIndex(language);
            if (Files.isRegularFile(file)) {
                String content = Files.readString(file, StandardCharsets.UTF_8);
                indexes.put(language, CardDatabaseManager.englishNamesOf(new JSONObject(content)));
            }
        }
        return indexes;
    }

    /**
     * Copies the card store (and its journal files, when present) into {@code directory}, so that a test can open it
     * without writing to the real one.
     *
     * @return the copy, or {@code null} when there is no card store
     */
    Path copyStoreInto(Path directory) throws IOException {
        Path source = store();
        if (!Files.isRegularFile(source)) {
            return null;
        }
        Path copy = directory.resolve("cards.sqlite");
        Files.copy(source, copy, StandardCopyOption.REPLACE_EXISTING);
        for (String suffix : List.of("-wal", "-shm", "-journal")) {
            Path extra = source.resolveSibling(source.getFileName() + suffix);
            if (Files.isRegularFile(extra)) {
                Files.copy(extra, directory.resolve("cards.sqlite" + suffix), StandardCopyOption.REPLACE_EXISTING);
            }
        }
        return copy;
    }
}
