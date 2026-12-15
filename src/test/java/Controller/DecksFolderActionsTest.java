package Controller;

import Model.CardsLists.Deck;
import Model.CardsLists.DecksAndCollectionsList;
import Model.CardsLists.ThemeCollection;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Renaming and removing Decks and Collections follows on disk, so that a removed item does not come back at the next
 * launch and a renamed one does not leave a duplicate ({@code decks-and-collections.md}, "Points to validate", 1,
 * {@code [S4-88]}). Each test acts on a folder reloaded the way the application loads it.
 *
 * <p>Partitions. Item: standalone Deck / linked Deck / Collection without Decks / Collection with linked Decks.
 * State: saved (has a file) / never saved. Operation: rename / remove. Target of a rename: free / file already
 * present. Folder: given / null.</p>
 */
class DecksFolderActionsTest {

    @TempDir
    Path folder;

    private static Deck deckNamed(DecksAndCollectionsList list, String name) {
        for (Deck deck : list.getDecks()) {
            if (name.equals(deck.getName())) {
                return deck;
            }
        }
        return null;
    }

    private static ThemeCollection collectionNamed(DecksAndCollectionsList list, String name) {
        for (ThemeCollection collection : list.getCollections()) {
            if (name.equals(collection.getName())) {
                return collection;
            }
        }
        return null;
    }

    private static List<String> names(List<Deck> decks) {
        List<String> result = new ArrayList<>();
        for (Deck deck : decks) {
            result.add(deck.getName());
        }
        return result;
    }

    private static List<String> linkedNames(ThemeCollection collection) {
        List<String> result = new ArrayList<>();
        for (List<Deck> group : collection.getLinkedDecks()) {
            result.addAll(names(group));
        }
        return result;
    }

    private Path create(String fileName, String... lines) throws IOException {
        Path file = folder.resolve(fileName);
        Files.write(file, List.of(lines));
        return file;
    }

    private DecksAndCollectionsList load() throws Exception {
        return new DecksAndCollectionsList(folder.toString());
    }

    // ── Rename a Deck ────────────────────────────────────────────────────────

    @Test
    @DisplayName("Rename a saved standalone Deck: the file is renamed, no duplicate after reload")
    void renameDeck_standaloneSaved() throws Exception {
        create("Solo.ydk", "#main", "111");
        DecksAndCollectionsList list = load();

        assertTrue(DecksFolderActions.renameDeck(deckNamed(list, "Solo"), "Alone", folder));

        assertFalse(Files.exists(folder.resolve("Solo.ydk")));
        assertEquals(List.of("Alone"), names(load().getDecks()));
    }

    @Test
    @DisplayName("Rename a never-saved Deck: only the model changes")
    void renameDeck_neverSaved() throws Exception {
        Deck deck = new Deck();
        deck.setName("New Deck");

        assertTrue(DecksFolderActions.renameDeck(deck, "Mine", folder));

        assertEquals("Mine", deck.getName());
        try (var entries = Files.list(folder)) {
            assertEquals(0, entries.count());
        }
    }

    @Test
    @DisplayName("Rename a linked Deck: the Collection file follows, the reload finds the Deck in its Collection")
    void renameDeck_linkedSaved_updatesTheCollectionFile() throws Exception {
        create("Hero.ytc", "111", "#Linked decks", "Side", "##", "Main");
        create("Side.ydk", "#main", "222");
        create("Main.ydk", "#main", "333");
        DecksAndCollectionsList list = load();
        Deck side = collectionNamed(list, "Hero").getLinkedDecks().get(0).get(0);

        assertTrue(DecksFolderActions.renameDeck(side, "Side Box", folder));

        DecksAndCollectionsList reloaded = load();
        assertEquals(List.of("Side Box", "Main"), linkedNames(collectionNamed(reloaded, "Hero")));
        assertTrue(reloaded.getDecks().isEmpty());
    }

    @Test
    @DisplayName("Rename a Deck onto an existing file: refused, name and both files unchanged")
    void renameDeck_targetFilePresent_isRefused() throws Exception {
        create("Solo.ydk", "#main", "111");
        create("Other.ydk", "#main", "222");
        Deck deck = deckNamed(load(), "Solo");

        assertFalse(DecksFolderActions.renameDeck(deck, "Other", folder));

        assertEquals("Solo", deck.getName());
        assertEquals(List.of("#main", "111"), Files.readAllLines(folder.resolve("Solo.ydk")));
        assertEquals(List.of("#main", "222"), Files.readAllLines(folder.resolve("Other.ydk")));
    }

    @Test
    @DisplayName("Rename a Deck with a name that cannot be a file name: refused")
    void renameDeck_unusableName_isRefused() throws Exception {
        create("Solo.ydk", "#main");
        Deck deck = deckNamed(load(), "Solo");

        assertFalse(DecksFolderActions.renameDeck(deck, "a/b", folder));

        assertEquals("Solo", deck.getName());
        assertTrue(Files.exists(folder.resolve("Solo.ydk")));
    }

    @Test
    @DisplayName("Rename with no folder configured: only the model changes")
    void rename_noFolder_changesTheModel() {
        Deck deck = new Deck();
        deck.setName("A");
        ThemeCollection collection = new ThemeCollection();
        collection.setName("B");

        assertTrue(DecksFolderActions.renameDeck(deck, "A2", null));
        assertTrue(DecksFolderActions.renameCollection(collection, "B2", null));

        assertEquals("A2", deck.getName());
        assertEquals("B2", collection.getName());
    }

    // ── Rename a Collection ──────────────────────────────────────────────────

    @Test
    @DisplayName("Rename a saved Collection with linked Decks: its file is renamed and the Decks are still linked")
    void renameCollection_saved_keepsLinks() throws Exception {
        create("Hero.ytc", "111", "#Linked decks", "Main");
        create("Main.ydk", "#main");
        ThemeCollection collection = collectionNamed(load(), "Hero");

        assertTrue(DecksFolderActions.renameCollection(collection, "Heroes", folder));

        assertFalse(Files.exists(folder.resolve("Hero.ytc")));
        DecksAndCollectionsList reloaded = load();
        assertEquals(1, reloaded.getCollections().size());
        assertEquals(List.of("Main"), linkedNames(collectionNamed(reloaded, "Heroes")));
    }

    @Test
    @DisplayName("Rename a Collection onto an existing file: refused")
    void renameCollection_targetFilePresent_isRefused() throws Exception {
        create("Hero.ytc", "111");
        create("Villain.ytc", "222");
        ThemeCollection collection = collectionNamed(load(), "Hero");

        assertFalse(DecksFolderActions.renameCollection(collection, "Villain", folder));

        assertEquals("Hero", collection.getName());
        assertTrue(Files.exists(folder.resolve("Hero.ytc")));
    }

    @Test
    @DisplayName("Rename a Collection leaves a Deck of the same name alone")
    void renameCollection_sameNamedDeck_isUntouched() throws Exception {
        create("Hero.ytc", "111");
        create("Hero.ydk", "#main");
        ThemeCollection collection = collectionNamed(load(), "Hero");

        DecksFolderActions.renameCollection(collection, "Heroes", folder);

        assertTrue(Files.exists(folder.resolve("Hero.ydk")));
    }

    // ── Remove a Deck ────────────────────────────────────────────────────────

    @Test
    @DisplayName("Remove a saved standalone Deck: the file is deleted, it does not come back after reload")
    void removeDeck_standaloneSaved() throws Exception {
        create("Solo.ydk", "#main");
        create("Keep.ydk", "#main");
        DecksAndCollectionsList list = load();

        assertTrue(DecksFolderActions.removeDeck(deckNamed(list, "Solo"), list, folder));

        assertEquals(List.of("Keep"), names(load().getDecks()));
        assertEquals(List.of("Keep"), names(list.getDecks()));
    }

    @Test
    @DisplayName("Remove a linked Deck: file deleted, reference removed, no empty Deck after reload")
    void removeDeck_linked_leavesNoGhostDeck() throws Exception {
        create("Hero.ytc", "111", "#Linked decks", "Side", "##", "Main");
        create("Side.ydk", "#main");
        create("Main.ydk", "#main");
        DecksAndCollectionsList list = load();
        Deck side = collectionNamed(list, "Hero").getLinkedDecks().get(0).get(0);

        assertTrue(DecksFolderActions.removeDeck(side, list, folder));

        assertFalse(Files.exists(folder.resolve("Side.ydk")));
        DecksAndCollectionsList reloaded = load();
        assertEquals(List.of("Main"), linkedNames(collectionNamed(reloaded, "Hero")));
        assertTrue(reloaded.getDecks().isEmpty());
        assertEquals(List.of("Main"), linkedNames(collectionNamed(list, "Hero")));
    }

    @Test
    @DisplayName("Remove a never-saved Deck: only the model changes")
    void removeDeck_neverSaved() throws Exception {
        create("Keep.ydk", "#main");
        DecksAndCollectionsList list = load();
        Deck deck = new Deck();
        deck.setName("Unsaved");
        list.getDecks().add(deck);

        assertTrue(DecksFolderActions.removeDeck(deck, list, folder));

        assertEquals(List.of("Keep"), names(list.getDecks()));
        assertTrue(Files.exists(folder.resolve("Keep.ydk")));
    }

    @Test
    @DisplayName("Remove a Deck: a Collection with the same name keeps its file")
    void removeDeck_sameNamedCollection_isKept() throws Exception {
        create("Hero.ytc", "111");
        create("Hero.ydk", "#main");
        DecksAndCollectionsList list = load();

        DecksFolderActions.removeDeck(deckNamed(list, "Hero"), list, folder);

        assertTrue(Files.exists(folder.resolve("Hero.ytc")));
        assertFalse(Files.exists(folder.resolve("Hero.ydk")));
    }

    // ── Remove a Collection ──────────────────────────────────────────────────

    @Test
    @DisplayName("Remove a saved Collection without Decks: the file is deleted, it does not come back")
    void removeCollection_saved() throws Exception {
        create("Hero.ytc", "111");
        create("Villain.ytc", "222");
        DecksAndCollectionsList list = load();

        assertTrue(DecksFolderActions.removeCollection(collectionNamed(list, "Hero"), list, folder));

        assertFalse(Files.exists(folder.resolve("Hero.ytc")));
        assertEquals(1, load().getCollections().size());
        assertEquals(1, list.getCollections().size());
    }

    @Test
    @DisplayName("Remove a Collection with linked Decks: its Decks become standalone, after the existing ones, files kept")
    void removeCollection_withLinkedDecks_decksBecomeStandalone() throws Exception {
        create("Hero.ytc", "111", "#Linked decks", "A", "B", "##", "C");
        create("A.ydk", "#main");
        create("B.ydk", "#main");
        create("C.ydk", "#main");
        create("Solo.ydk", "#main");
        DecksAndCollectionsList list = load();

        assertTrue(DecksFolderActions.removeCollection(collectionNamed(list, "Hero"), list, folder));

        assertEquals(List.of("Solo", "A", "B", "C"), names(list.getDecks()));
        assertTrue(list.getCollections().isEmpty());
        assertTrue(Files.exists(folder.resolve("A.ydk")));
        assertTrue(Files.exists(folder.resolve("B.ydk")));
        assertTrue(Files.exists(folder.resolve("C.ydk")));
        DecksAndCollectionsList reloaded = load();
        List<String> reloadedNames = names(reloaded.getDecks());
        reloadedNames.sort(String::compareTo);
        assertEquals(List.of("A", "B", "C", "Solo"), reloadedNames);
    }

    @Test
    @DisplayName("Remove a never-saved Collection: only the model changes")
    void removeCollection_neverSaved() throws Exception {
        create("Keep.ytc", "111");
        DecksAndCollectionsList list = load();
        ThemeCollection unsaved = new ThemeCollection();
        unsaved.setName("Unsaved");
        list.getCollections().add(unsaved);

        assertTrue(DecksFolderActions.removeCollection(unsaved, list, folder));

        assertEquals(1, list.getCollections().size());
        assertTrue(Files.exists(folder.resolve("Keep.ytc")));
    }

    @Test
    @DisplayName("Remove with no folder configured: only the model changes")
    void remove_noFolder_changesTheModel() {
        DecksAndCollectionsList list = new DecksAndCollectionsList();
        Deck deck = new Deck();
        deck.setName("A");
        list.getDecks().add(deck);
        ThemeCollection collection = new ThemeCollection();
        collection.setName("B");
        list.getCollections().add(collection);

        assertTrue(DecksFolderActions.removeDeck(deck, list, null));
        assertTrue(DecksFolderActions.removeCollection(collection, list, null));

        assertTrue(list.getDecks().isEmpty());
        assertTrue(list.getCollections().isEmpty());
    }

    // ── File presence, used to decide on the confirmation ────────────────────

    @Test
    @DisplayName("hasFile: true for a saved Deck or Collection, false for a never-saved one or without folder")
    void hasFile_followsTheDisk() throws Exception {
        create("Solo.ydk", "#main");
        create("Hero.ytc", "111");
        Deck saved = new Deck();
        saved.setName("Solo");
        Deck unsaved = new Deck();
        unsaved.setName("Unsaved");
        ThemeCollection savedCollection = new ThemeCollection();
        savedCollection.setName("Hero");

        assertTrue(DecksFolderActions.hasFile(saved, folder));
        assertFalse(DecksFolderActions.hasFile(unsaved, folder));
        assertTrue(DecksFolderActions.hasFile(savedCollection, folder));
        assertFalse(DecksFolderActions.hasFile(saved, null));
    }
}
