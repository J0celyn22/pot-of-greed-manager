package Controller;

import Model.CardsLists.Deck;
import Model.CardsLists.DecksAndCollectionsList;
import Model.CardsLists.ThemeCollection;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * A Global Collection never receives a linked Deck through drag and drop
 * ({@code decks-and-collections.md}, "Global Collections", {@code [S4-85]}).
 *
 * <p>Partitions. Source of the Deck: standalone / linked to a regular Collection. Destination: the Collection
 * itself, a new group inside it, before or after a Deck it already holds.</p>
 */
class GlobalCollectionDeckLinkTest {

    private final Deck deck = deck("Dragged");
    private final ThemeCollection global = globalCollection();
    private final ThemeCollection regular = collection("Regular");
    private final DecksAndCollectionsList lists = lists();

    private static Deck deck(String name) {
        Deck deck = new Deck();
        deck.setName(name);
        return deck;
    }

    private static ThemeCollection collection(String name) {
        ThemeCollection collection = new ThemeCollection();
        collection.setName(name);
        return collection;
    }

    private static ThemeCollection globalCollection() {
        ThemeCollection collection = collection("Global");
        collection.setGlobal(true);
        return collection;
    }

    private DecksAndCollectionsList lists() {
        DecksAndCollectionsList decksAndCollections = new DecksAndCollectionsList();
        decksAndCollections.setDecks(new ArrayList<>(List.of(deck)));
        decksAndCollections.setCollections(new ArrayList<>(List.of(global, regular)));
        return decksAndCollections;
    }

    @Test
    @DisplayName("Dropped on a Global Collection: refused, the standalone Deck stays where it is")
    void moveToCollection_global_isRefused() {
        assertFalse(NavigationDragDrop.moveDeckToCollection(deck, global, lists));
        assertTrue(global.getLinkedDecks().isEmpty());
        assertEquals(List.of(deck), lists.getDecks());
    }

    @Test
    @DisplayName("Dropped as a new group of a Global Collection: refused, the linked Deck stays linked")
    void moveToNewUnit_global_isRefused() {
        NavigationDragDrop.moveDeckToCollection(deck, regular, lists);

        assertFalse(NavigationDragDrop.moveDeckToNewUnit(deck, global, -1, lists));
        assertTrue(global.getLinkedDecks().isEmpty());
        assertSame(regular, NavigationDragDrop.findDeckLocation(deck, lists).collection);
    }

    @Test
    @DisplayName("Dropped next to a Deck of a Global Collection: refused before and after")
    void moveNextToDeckOfGlobal_isRefused() {
        Deck resident = deck("Resident");
        global.addDeck(resident);

        assertFalse(NavigationDragDrop.moveDeckBefore(deck, resident, lists));
        assertFalse(NavigationDragDrop.moveDeckAfter(deck, resident, lists));
        assertEquals(List.of(deck), lists.getDecks());
        assertEquals(List.of(List.of(resident)), global.getLinkedDecks());
    }

    @Test
    @DisplayName("Dropped on a regular Collection: still accepted")
    void moveToCollection_regular_isAccepted() {
        assertTrue(NavigationDragDrop.moveDeckToCollection(deck, regular, lists));
        assertEquals(List.of(List.of(deck)), regular.getLinkedDecks());
        assertTrue(lists.getDecks().isEmpty());
    }
}
