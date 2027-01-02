package Model.CardsLists;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Category priority ({@code [S4-D152]}) and "don't remove" cards of Global Collections: docs/spec/ouichelist.md,
 * "Computation".
 */
public class OuicheListCategoryAndGlobalTest {

    private static final OwnershipStatus OWNED = OwnershipStatus.OWNED;
    private static final OwnershipStatus MISSING = OwnershipStatus.MISSING;

    private final DecksAndCollectionsList wanted = new DecksAndCollectionsList();
    private final List<CardElement> owned = new ArrayList<>();
    private final Map<CardElement, String> categories = new IdentityHashMap<>();

    private static CardElement element(String printCode) {
        Card card = new Card();
        card.setKonamiId("KID-001");
        card.setPassCode("00000001");
        card.setImagePath("img/1.jpg");
        card.setArtNumber("1");
        card.setPrintCode(printCode);
        CardElement element = new CardElement(card);
        element.setSpecificArtwork(false);
        element.setOwnershipStatus(MISSING);
        return element;
    }

    private static CardElement dontRemove() {
        CardElement element = element(null);
        element.setDontRemove(true);
        return element;
    }

    private static Deck deck(String name, CardElement slot) {
        Deck deck = new Deck();
        deck.setName(name);
        deck.setMainDeck(new ArrayList<>(List.of(slot)));
        return deck;
    }

    private static OwnershipStatus deckStatus(OuicheListComputer.Computation result, int index) {
        return result.detailedList().getDecks().get(index).getMainDeck().get(0).getOwnershipStatus();
    }

    private static OwnershipStatus listStatus(OuicheListComputer.Computation result, int index) {
        return result.detailedList().getCollections().get(index).getCardsList().get(0).getOwnershipStatus();
    }

    @BeforeEach
    void setUp() {
        OuicheListTestSupport.resetAll();
    }

    @AfterEach
    void tearDown() {
        OuicheListTestSupport.resetAll();
    }

    private void own(String category) {
        CardElement copy = element(null);
        owned.add(copy);
        categories.put(copy, category);
    }

    private void collection(String name, boolean global, CardElement... cards) {
        ThemeCollection collection = new ThemeCollection();
        collection.setName(name);
        collection.setGlobal(global);
        collection.setCardsList(new ArrayList<>(List.of(cards)));
        wanted.addCollection(collection);
    }

    private OuicheListComputer.Computation generate() {
        return OuicheListComputer.compute(owned, wanted, categories);
    }

    @Test
    @DisplayName("[S4-D152] a copy goes to the deck its category is named after, even later in the list")
    void categoryDeckFirst() {
        wanted.addDeck(deck("Alpha", element(null)));
        wanted.addDeck(deck("Bravo", element(null)));
        own("bravo");

        OuicheListComputer.Computation result = generate();

        assertEquals(MISSING, deckStatus(result, 0));
        assertEquals(OWNED, deckStatus(result, 1));
    }

    @Test
    @DisplayName("[S4-D152] a Box name counts for its own cards only, not for its categories and sub-Boxes")
    void boxNameCountsForDirectCardsOnly() {
        Box box = new Box("Alpha");
        CardsGroup direct = new CardsGroup("");
        CardsGroup named = new CardsGroup("Bravo");
        Box subBox = new Box("Charlie");
        CardsGroup inSubBox = new CardsGroup("");
        CardElement first = element(null);
        CardElement second = element(null);
        CardElement third = element(null);
        direct.getCardList().add(first);
        named.getCardList().add(second);
        inSubBox.getCardList().add(third);
        box.getContent().add(direct);
        box.getContent().add(named);
        subBox.getContent().add(inSubBox);
        box.getSubBoxes().add(subBox);
        OwnedCardsCollection collection = new OwnedCardsCollection();
        collection.getOwnedCollection().add(box);

        Map<CardElement, String> names = collection.categoryByCard();

        assertEquals("Alpha", names.get(first));
        assertEquals("Bravo", names.get(second));
        assertEquals("Charlie", names.get(third));
    }

    @Test
    @DisplayName("the copy of a don't remove card also validates a normal card of a Global Collection")
    void dontRemoveCopyValidatesGlobalCard() {
        collection("Alpha", false, dontRemove());
        collection("Everything", true, element(null));
        own("Vrac");

        OuicheListComputer.Computation result = generate();

        assertEquals(OWNED, listStatus(result, 0));
        assertEquals(OWNED, listStatus(result, 1));
    }

    @Test
    @DisplayName("[S4-D152] the category comes before don't remove")
    void categoryBeforeDontRemove() {
        collection("Alpha", false, dontRemove());
        wanted.addDeck(deck("Bravo", element(null)));
        own("Bravo");

        OuicheListComputer.Computation result = generate();

        assertEquals(MISSING, listStatus(result, 0));
        assertEquals(OWNED, deckStatus(result, 0));
    }

    @Test
    @DisplayName("[S4-D161] card specificities come before the category")
    void specificityBeforeCategory() {
        wanted.addDeck(deck("Alpha", element("AAA-001")));
        wanted.addDeck(deck("Bravo", element(null)));
        CardElement copy = element("AAA-001");
        owned.add(copy);
        categories.put(copy, "Bravo");

        OuicheListComputer.Computation result = generate();

        assertEquals(OWNED, deckStatus(result, 0));
        assertEquals(MISSING, deckStatus(result, 1));
    }

    @Test
    @DisplayName("a don't remove card of a Global Collection is served before other slots, with its own copy")
    void globalDontRemoveHasItsOwnCopy() {
        wanted.addDeck(deck("Alpha", element(null)));
        collection("Everything", true, dontRemove(), element(null));
        own("Vrac");

        OuicheListComputer.Computation result = generate();

        List<CardElement> global = result.detailedList().getCollections().get(0).getCardsList();
        assertEquals(OWNED, global.get(0).getOwnershipStatus());
        assertEquals(MISSING, deckStatus(result, 0));
        assertEquals(MISSING, global.get(1).getOwnershipStatus());
    }

    @Test
    @DisplayName("a missing don't remove card of a Global Collection is counted besides the other missing copies")
    void compactListCountsGlobalDontRemove() {
        wanted.addDeck(deck("Alpha", element(null)));
        collection("Everything", true, dontRemove());
        OuicheList.setDetailedOuicheList(generate().detailedList());
        java.util.LinkedHashMap<String, CardElement> cards = new java.util.LinkedHashMap<>();
        java.util.LinkedHashMap<String, Integer> counts = new java.util.LinkedHashMap<>();

        OuicheListComputer.buildCompactMapForStatus(MISSING, cards, counts);

        assertEquals(List.of(2), List.copyOf(counts.values()));
    }
}
