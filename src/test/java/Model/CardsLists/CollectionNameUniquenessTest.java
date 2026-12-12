package Model.CardsLists;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Name uniqueness of Collections and Decks ({@code decks-and-collections.md}, {@code [S4-76]}): the name is
 * the file name, so two Collections (or two Decks) cannot share one. A Deck and a Collection may, as their
 * files differ by extension ({@code .ydk} and {@code .ytc}). The check compares model names only: the
 * "* " dirty prefix is a display matter and never part of a name.
 *
 * <p>Partitions. Object: Collection / Deck / other. Name: free / used by another of the same kind /
 * used only by the other kind / own name / other case / spaces / blank / null.</p>
 */
class CollectionNameUniquenessTest {

    private DecksAndCollectionsList list;
    private ThemeCollection collectionA;
    private ThemeCollection collectionB;
    private Deck standaloneDeck;
    private Deck linkedDeck;

    @BeforeEach
    void setUp() {
        list = new DecksAndCollectionsList();
        collectionA = new ThemeCollection();
        collectionA.setName("Hero");
        collectionB = new ThemeCollection();
        collectionB.setName("Dino");
        linkedDeck = new Deck();
        linkedDeck.setName("Gaia");
        collectionB.addDeck(linkedDeck);
        standaloneDeck = new Deck();
        standaloneDeck.setName("Toon");
        list.addCollection(collectionA);
        list.addCollection(collectionB);
        list.addDeck(standaloneDeck);
    }

    @Test
    @DisplayName("Collection: a name used by another Collection is taken, in any case and with spaces")
    void collection_nameOfAnotherCollection_isTaken() {
        assertTrue(list.isNameTakenByAnother(collectionA, "Dino"));
        assertTrue(list.isNameTakenByAnother(collectionA, "  dino "));
    }

    @Test
    @DisplayName("Collection: a free name, its own name and the name of a Deck are accepted")
    void collection_acceptedNames() {
        assertFalse(list.isNameTakenByAnother(collectionA, "Free"));
        assertFalse(list.isNameTakenByAnother(collectionA, "Hero"));
        assertFalse(list.isNameTakenByAnother(collectionA, "Toon"));
        assertFalse(list.isNameTakenByAnother(collectionA, "Gaia"));
    }

    @Test
    @DisplayName("Deck: a name used by a standalone or linked Deck is taken, the name of a Collection is not")
    void deck_names() {
        assertTrue(list.isNameTakenByAnother(standaloneDeck, "Gaia"));
        assertTrue(list.isNameTakenByAnother(linkedDeck, "toon"));
        assertFalse(list.isNameTakenByAnother(linkedDeck, "Gaia"));
        assertFalse(list.isNameTakenByAnother(linkedDeck, "Hero"));
    }

    @Test
    @DisplayName("Blank or null names are rejected for both kinds")
    void blankNames() {
        assertTrue(list.isNameTakenByAnother(collectionA, " "));
        assertTrue(list.isNameTakenByAnother(standaloneDeck, null));
    }

    @Test
    @DisplayName("Another kind of object is never rejected")
    void otherObject() {
        assertFalse(list.isNameTakenByAnother("a Box", "Hero"));
        assertFalse(list.isNameTakenByAnother(null, "Hero"));
    }

    @Test
    @DisplayName("Collection: two Collections with the same name already loaded are reported as taken for each")
    void existingDuplicate_isStillReported() {
        ThemeCollection twin = new ThemeCollection();
        twin.setName("Hero");
        list.addCollection(twin);

        assertTrue(list.isNameTakenByAnother(twin, "Hero"));
        assertTrue(list.isNameTakenByAnother(collectionA, "Hero"));
    }
}
