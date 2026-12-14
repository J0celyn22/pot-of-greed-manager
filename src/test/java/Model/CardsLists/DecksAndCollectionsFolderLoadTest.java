package Model.CardsLists;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Coverage of the folder loader {@code DecksAndCollectionsList(String dirPath)} and of the save
 * of a whole folder (Collections with {@code saveToFile}, Decks with {@code saveDeck}).
 *
 * <p>Spec basis: {@code decks-and-collections.md} "Files and formats": one flat folder, no
 * sub-folders; each {@code .ytc} is a Collection, each {@code .ydk} a Deck, named after the file;
 * a Collection links Decks by name only; a {@code .ydk} named by any Collection is not shown as
 * standalone; a linked deck whose file is missing loads as an empty deck.</p>
 *
 * <p>Partitions. Files in the folder: Collection / standalone Deck / Deck linked by one
 * Collection / linked by two Collections / linked but missing / same base name as a Collection /
 * other extension / sub-folder holding a {@code .ydk} / upper-case extension. Names: plain /
 * accents. Operation: load only / save the loaded folder to another folder and compare.</p>
 */
class DecksAndCollectionsFolderLoadTest {

    @TempDir
    Path folder;

    private static List<String> names(List<ThemeCollection> collections) {
        List<String> result = new ArrayList<>();
        for (ThemeCollection collection : collections) {
            result.add(collection.getName());
        }
        result.sort(String::compareTo);
        return result;
    }

    private static List<String> deckNames(List<Deck> decks) {
        List<String> result = new ArrayList<>();
        for (Deck deck : decks) {
            result.add(deck.getName());
        }
        result.sort(String::compareTo);
        return result;
    }

    private void write(String fileName, List<String> lines) throws IOException {
        Files.write(folder.resolve(fileName), lines);
    }

    private void buildFolder() throws IOException {
        write("Hero.ytc", List.of("TESTCARD1", "#Linked decks", "Hero Deck", "##", "Hero Side"));
        write("Éclair.ytc", List.of("#Global", "TESTCARD2"));
        write("Shared.ytc", List.of("TESTCARD3", "#Linked decks", "Hero Deck"));
        write("Hero Deck.ydk", List.of("#main", "111"));
        write("Hero Side.ydk", List.of("#main", "222"));
        write("Solo.ydk", List.of("#main", "333"));
        write("Dragon Œil.ydk", List.of("#main", "444"));
        write("Hero.ydk", List.of("#main", "555"));
        write("notes.txt", List.of("not a deck"));
        write("Backup.ydk.bak", List.of("#main", "666"));
        Files.createDirectories(folder.resolve("old"));
        Files.write(folder.resolve("old").resolve("Old Deck.ydk"), List.of("#main", "777"));
    }

    @Test
    @DisplayName("Folder: Collections, standalone Decks and linked Decks are told apart; other files and sub-folders are ignored")
    void folderLoad_classifiesFiles() throws Exception {
        buildFolder();

        DecksAndCollectionsList loaded = new DecksAndCollectionsList(folder.toString());

        assertEquals(List.of("Hero", "Shared", "Éclair"), names(loaded.getCollections()));
        assertEquals(List.of("Dragon Œil", "Hero", "Solo"), deckNames(loaded.getDecks()),
                "standalone decks: linked ones, notes.txt, .bak and the sub-folder are not listed");
    }

    @Test
    @DisplayName("Folder: a deck linked by two Collections appears in both with its cards")
    void deckLinkedByTwoCollections_appearsInBoth() throws Exception {
        buildFolder();

        DecksAndCollectionsList loaded = new DecksAndCollectionsList(folder.toString());

        for (ThemeCollection collection : loaded.getCollections()) {
            if (collection.getName().equals("Hero") || collection.getName().equals("Shared")) {
                Deck linked = collection.getLinkedDecks().get(0).get(0);
                assertEquals("Hero Deck", linked.getName());
                assertEquals(1, linked.getMainDeck().size(), collection.getName());
            }
        }
    }

    @Test
    @DisplayName("Folder: a Collection and a Deck with the same base name are both loaded")
    void sameBaseName_collectionAndDeck_areBothLoaded() throws Exception {
        buildFolder();

        DecksAndCollectionsList loaded = new DecksAndCollectionsList(folder.toString());

        assertEquals(true, names(loaded.getCollections()).contains("Hero"));
        assertEquals(true, deckNames(loaded.getDecks()).contains("Hero"));
    }

    @Test
    @DisplayName("Folder: a linked deck whose file is missing loads as an empty deck and is not listed as standalone")
    void missingLinkedDeck_loadsEmpty() throws Exception {
        write("Orphan.ytc", List.of("TESTCARD1", "#Linked decks", "Ghost"));

        DecksAndCollectionsList loaded = new DecksAndCollectionsList(folder.toString());

        Deck ghost = loaded.getCollections().get(0).getLinkedDecks().get(0).get(0);
        assertEquals("Ghost", ghost.getName());
        assertEquals(0, ghost.toList().size());
        assertEquals(0, loaded.getDecks().size());
    }

    @Test
    @DisplayName("Folder save: loading a folder and saving every Collection and Deck elsewhere reproduces the same files")
    void folderRoundTrip_reproducesTheFiles() throws Exception {
        buildFolder();
        DecksAndCollectionsList loaded = new DecksAndCollectionsList(folder.toString());
        Path out = Files.createDirectories(folder.resolve("saved"));

        for (ThemeCollection collection : loaded.getCollections()) {
            collection.saveToFile(out.toString());
            for (List<Deck> group : collection.getLinkedDecks()) {
                for (Deck deck : group) {
                    deck.saveDeck(out.toString());
                }
            }
        }
        for (Deck deck : loaded.getDecks()) {
            deck.saveDeck(out.toString());
        }

        assertEquals(List.of("TESTCARD1", "#Linked decks", "Hero Deck", "##", "Hero Side"),
                Files.readAllLines(out.resolve("Hero.ytc")));
        assertEquals(List.of("#Global", "TESTCARD2"), Files.readAllLines(out.resolve("Éclair.ytc")));
        assertEquals(List.of("#created with PotOfGreedManager", "#main", "111"),
                Files.readAllLines(out.resolve("Hero Deck.ydk")));
        assertEquals(List.of("#created with PotOfGreedManager", "#main", "555"),
                Files.readAllLines(out.resolve("Hero.ydk")));
        assertEquals(List.of("#created with PotOfGreedManager", "#main", "444"),
                Files.readAllLines(out.resolve("Dragon Œil.ydk")));
    }
}
