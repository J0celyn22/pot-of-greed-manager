package Model.CardsLists;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Changing a Collection between regular and Global from the interface
 * ({@code decks-and-collections.md}, "Global Collections", {@code [S4-83]}): a Collection with linked Decks cannot
 * become Global (a Global Collection has none), the other changes are always allowed, and nothing else about the
 * Collection (name, own cards) changes.
 *
 * <p>Partitions. Direction: to Global / to regular. Current state: already in the requested state / not.
 * Linked Decks: none / an empty list / empty groups only / at least one Deck. Kept data: name, own cards.
 * Saved file: first line after a change, no linked-Deck section for a Global Collection.</p>
 */
class GlobalCollectionSwitchTest {

    @TempDir
    Path folder;

    private static ThemeCollection collection(String name) {
        ThemeCollection collection = new ThemeCollection();
        collection.setName(name);
        return collection;
    }

    private static ThemeCollection collectionWithLinkedDeck(String name) {
        ThemeCollection collection = collection(name);
        Deck deck = new Deck();
        deck.setName("Linked");
        collection.addDeck(deck);
        return collection;
    }

    @Test
    @DisplayName("To Global: a regular Collection with no linked Deck becomes Global")
    void toGlobal_noLinkedDeck_changes() {
        ThemeCollection collection = collection("Hero");

        GlobalCollectionSwitch.Outcome outcome = GlobalCollectionSwitch.makeGlobal(collection);

        assertEquals(GlobalCollectionSwitch.Outcome.CHANGED, outcome);
        assertTrue(collection.isGlobal());
    }

    @Test
    @DisplayName("To Global: an already Global Collection is left unchanged")
    void toGlobal_alreadyGlobal_isUnchanged() {
        ThemeCollection collection = collection("Hero");
        collection.setGlobal(true);

        assertEquals(GlobalCollectionSwitch.Outcome.UNCHANGED, GlobalCollectionSwitch.makeGlobal(collection));
        assertTrue(collection.isGlobal());
    }

    @Test
    @DisplayName("To Global: refused while a Deck is linked, the flag stays false")
    void toGlobal_withLinkedDeck_isRefused() {
        ThemeCollection collection = collectionWithLinkedDeck("Hero");

        GlobalCollectionSwitch.Outcome outcome = GlobalCollectionSwitch.makeGlobal(collection);

        assertEquals(GlobalCollectionSwitch.Outcome.REFUSED_HAS_LINKED_DECKS, outcome);
        assertFalse(collection.isGlobal());
    }

    @Test
    @DisplayName("To Global: a null or empty list of linked Decks, or only empty groups, does not block")
    void toGlobal_emptyLinkedStructures_doNotBlock() {
        ThemeCollection nullList = collection("A");
        nullList.setLinkedDecks(null);
        ThemeCollection emptyList = collection("B");
        emptyList.setLinkedDecks(new ArrayList<>());
        ThemeCollection emptyGroups = collection("C");
        emptyGroups.setLinkedDecks(new ArrayList<>(List.of(new ArrayList<>(), new ArrayList<>())));

        assertEquals(GlobalCollectionSwitch.Outcome.CHANGED, GlobalCollectionSwitch.makeGlobal(nullList));
        assertEquals(GlobalCollectionSwitch.Outcome.CHANGED, GlobalCollectionSwitch.makeGlobal(emptyList));
        assertEquals(GlobalCollectionSwitch.Outcome.CHANGED, GlobalCollectionSwitch.makeGlobal(emptyGroups));
    }

    @Test
    @DisplayName("To regular: a Global Collection becomes regular")
    void toRegular_global_changes() {
        ThemeCollection collection = collection("Hero");
        collection.setGlobal(true);

        assertEquals(GlobalCollectionSwitch.Outcome.CHANGED, GlobalCollectionSwitch.makeRegular(collection));
        assertFalse(collection.isGlobal());
    }

    @Test
    @DisplayName("To regular: an already regular Collection is left unchanged")
    void toRegular_alreadyRegular_isUnchanged() {
        ThemeCollection collection = collection("Hero");

        assertEquals(GlobalCollectionSwitch.Outcome.UNCHANGED, GlobalCollectionSwitch.makeRegular(collection));
        assertFalse(collection.isGlobal());
    }

    @Test
    @DisplayName("Kept data: the name and the own cards survive both changes")
    void change_keepsNameAndOwnCards() throws Exception {
        ThemeCollection collection = collection("Hero");
        collection.getCardsList().add(new CardElement("TESTCARD1"));

        GlobalCollectionSwitch.makeGlobal(collection);
        GlobalCollectionSwitch.makeRegular(collection);

        assertEquals("Hero", collection.getName());
        assertEquals(1, collection.getCardsList().size());
    }

    @Test
    @DisplayName("Saved file: a Collection made Global is written with #Global first and no linked-Deck section")
    void madeGlobal_savesWithGlobalMarker() throws Exception {
        ThemeCollection collection = collection("Hero");
        collection.getCardsList().add(new CardElement("TESTCARD1"));
        GlobalCollectionSwitch.makeGlobal(collection);
        Path file = folder.resolve("Hero.ytc");

        collection.saveToFile(folder.toString());

        List<String> lines = Files.readAllLines(file);
        assertEquals("#Global", lines.get(0));
        assertFalse(lines.contains("#Linked decks"));
    }

    @Test
    @DisplayName("Saved file: a Global Collection made regular is written without the marker and reloads as regular")
    void madeRegular_savesWithoutMarker() throws Exception {
        ThemeCollection collection = collection("Hero");
        collection.setGlobal(true);
        GlobalCollectionSwitch.makeRegular(collection);
        Path file = folder.resolve("Hero.ytc");

        collection.saveToFile(folder.toString());

        assertFalse(Files.readAllLines(file).contains("#Global"));
        assertFalse(new ThemeCollection(file.toString()).isGlobal());
    }
}
