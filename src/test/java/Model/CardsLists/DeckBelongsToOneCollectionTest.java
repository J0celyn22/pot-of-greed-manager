package Model.CardsLists;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * A Deck belongs to at most one Collection ({@code decks-and-collections.md}, {@code [S4-76]}, confirmed
 * by the owner 07/12/2026). The folder loader keeps both Collections unchanged when files break the rule
 * (nothing is dropped, so a later save cannot destroy a link) and reports the conflict; the interface must
 * not give two Decks the same name, because the name is the file name.
 *
 * <p>Partitions. Folder: no conflict / one Deck linked by two Collections / one Deck linked by three /
 * two conflicting Decks / name differing only by case / same Deck twice in a single Collection (not a
 * conflict). Name check: free name / name of a standalone Deck / name of a linked Deck / own name
 * ({@code except}) / other case / surrounding spaces / null or blank.</p>
 */
class DeckBelongsToOneCollectionTest {

    @TempDir
    Path folder;

    private void write(String fileName, String... lines) throws IOException {
        Files.writeString(folder.resolve(fileName), String.join("\n", lines) + "\n", StandardCharsets.UTF_8);
    }

    private void deck(String name) throws IOException {
        write(name + ".ydk", "#main", "46986414", "#extra", "!side");
    }

    @Test
    @DisplayName("Folder: no Deck linked twice, no conflict")
    void noConflict() throws Exception {
        deck("Hero");
        deck("Dino");
        write("A.ytc", "#Linked decks", "Hero");
        write("B.ytc", "#Linked decks", "Dino");

        assertTrue(new DecksAndCollectionsList(folder.toString()).findLinkedDeckConflicts().isEmpty());
    }

    @Test
    @DisplayName("Folder: a Deck linked by two Collections is reported with both names, sorted, and kept in both")
    void deckLinkedByTwoCollections_reportedAndKept() throws Exception {
        deck("Shared");
        write("B.ytc", "#Linked decks", "Shared");
        write("A.ytc", "#Linked decks", "Shared");

        DecksAndCollectionsList loaded = new DecksAndCollectionsList(folder.toString());

        assertEquals(Map.of("Shared", List.of("A", "B")), loaded.findLinkedDeckConflicts());
        for (ThemeCollection collection : loaded.getCollections()) {
            assertEquals(1, collection.getLinkedDecks().size(), collection.getName() + " keeps its link");
        }
        assertTrue(loaded.getDecks().isEmpty(), "a linked Deck is not also a standalone Deck");
    }

    @Test
    @DisplayName("Folder: three Collections and two conflicting Decks")
    void severalConflicts() throws Exception {
        deck("One");
        deck("Two");
        write("C.ytc", "#Linked decks", "One", "##", "Two");
        write("A.ytc", "#Linked decks", "One");
        write("B.ytc", "#Linked decks", "One", "Two");

        Map<String, List<String>> conflicts = new DecksAndCollectionsList(folder.toString()).findLinkedDeckConflicts();

        assertEquals(List.of("A", "B", "C"), conflicts.get("One"));
        assertEquals(List.of("B", "C"), conflicts.get("Two"));
        assertEquals(2, conflicts.size());
    }

    @Test
    @DisplayName("Folder: names differing only by case are the same file on Windows, so a conflict")
    void caseDifferenceIsAConflict() throws Exception {
        deck("Hero");
        write("A.ytc", "#Linked decks", "Hero");
        write("B.ytc", "#Linked decks", "hero");

        assertEquals(1, new DecksAndCollectionsList(folder.toString()).findLinkedDeckConflicts().size());
    }

    @Test
    @DisplayName("Folder: the same Deck twice in one Collection is not a conflict between Collections")
    void sameCollectionTwice_notReported() throws Exception {
        deck("Hero");
        write("A.ytc", "#Linked decks", "Hero", "##", "Hero");

        assertTrue(new DecksAndCollectionsList(folder.toString()).findLinkedDeckConflicts().isEmpty());
    }

    private DecksAndCollectionsList listWith(String standaloneName, String linkedName) {
        DecksAndCollectionsList list = new DecksAndCollectionsList();
        Deck standalone = new Deck();
        standalone.setName(standaloneName);
        list.addDeck(standalone);
        ThemeCollection collection = new ThemeCollection();
        collection.setName("Collection");
        Deck linked = new Deck();
        linked.setName(linkedName);
        collection.addDeck(linked);
        list.addCollection(collection);
        return list;
    }

    @Test
    @DisplayName("Name: a free name is free")
    void freeName() {
        assertFalse(listWith("Alpha", "Beta").isDeckNameTaken("Gamma", null));
    }

    @Test
    @DisplayName("Name: the name of a standalone Deck or of a linked Deck is taken")
    void takenNames() {
        DecksAndCollectionsList list = listWith("Alpha", "Beta");

        assertTrue(list.isDeckNameTaken("Alpha", null));
        assertTrue(list.isDeckNameTaken("Beta", null));
    }

    @Test
    @DisplayName("Name: case and surrounding spaces do not make a name different")
    void caseAndSpaces() {
        DecksAndCollectionsList list = listWith("Alpha", "Beta");

        assertTrue(list.isDeckNameTaken("ALPHA", null));
        assertTrue(list.isDeckNameTaken("  beta ", null));
    }

    @Test
    @DisplayName("Name: a Deck may keep (or re-type) its own name")
    void ownNameIsNotTaken() {
        DecksAndCollectionsList list = listWith("Alpha", "Beta");
        Deck own = list.getDecks().get(0);

        assertFalse(list.isDeckNameTaken("Alpha", own));
        assertTrue(list.isDeckNameTaken("Beta", own));
    }

    @Test
    @DisplayName("Name: null or blank is never a usable name")
    void blankNames() {
        DecksAndCollectionsList list = listWith("Alpha", "Beta");

        assertTrue(list.isDeckNameTaken(null, null));
        assertTrue(list.isDeckNameTaken("   ", null));
    }
}
