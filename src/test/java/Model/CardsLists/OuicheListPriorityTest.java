package Model.CardsLists;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Matching priorities of the OuicheList generation: docs/spec/ouichelist.md, "Computation",
 * {@code [S4-D150]} and {@code [S4-D161]}.
 */
public class OuicheListPriorityTest {

    private static final OwnershipStatus OWNED = OwnershipStatus.OWNED;
    private static final OwnershipStatus SUBSTANDARD = OwnershipStatus.OWNED_SUBSTANDARD;
    private static final OwnershipStatus MISSING = OwnershipStatus.MISSING;

    private final DecksAndCollectionsList wanted = new DecksAndCollectionsList();
    private final List<CardElement> owned = new ArrayList<>();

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

    private static CardElement generic() {
        return element(null);
    }

    private static CardElement condition(CardCondition condition) {
        CardElement element = generic();
        element.setCondition(condition);
        return element;
    }

    private static CardElement rarity(String code) {
        CardElement element = generic();
        element.setRarity(CardRarity.fromCode(code));
        return element;
    }

    private static CardElement dontRemove(CardElement element) {
        element.setDontRemove(true);
        return element;
    }

    private static Deck deck(String name, CardElement... slots) {
        Deck deck = new Deck();
        deck.setName(name);
        deck.setMainDeck(new ArrayList<>(List.of(slots)));
        return deck;
    }

    private static OwnershipStatus deckStatus(OuicheListComputer.Computation result, int index) {
        return result.detailedList().getDecks().get(index).getMainDeck().get(0).getOwnershipStatus();
    }

    private static OwnershipStatus linkedStatus(OuicheListComputer.Computation result, int index) {
        return result.detailedList().getCollections().get(0).getLinkedDecks().get(0).get(index)
                .getMainDeck().get(0).getOwnershipStatus();
    }

    private static List<OwnershipStatus> listStatuses(OuicheListComputer.Computation result) {
        return result.detailedList().getCollections().get(0).getCardsList().stream()
                .map(CardElement::getOwnershipStatus).toList();
    }

    @BeforeEach
    void setUp() {
        OuicheListTestSupport.resetAll();
    }

    @AfterEach
    void tearDown() {
        OuicheListTestSupport.resetAll();
    }

    private void collection(List<CardElement> cards, Deck... linkedGroup) {
        ThemeCollection collection = new ThemeCollection();
        collection.setName("Collection");
        collection.setGlobal(false);
        for (int i = 0; i < linkedGroup.length; i++) {
            if (i == 0) {
                collection.addDeck(linkedGroup[i]);
            } else {
                collection.addDeckToExistingUnit(linkedGroup[i], collection.getLinkedDecks().size() - 1);
            }
        }
        collection.setCardsList(new ArrayList<>(cards));
        wanted.addCollection(collection);
    }

    private void standalone(CardElement... slots) {
        wanted.addDeck(deck("Deck " + slots.hashCode(), slots));
    }

    private OuicheListComputer.Computation generate() {
        return OuicheListComputer.compute(owned, wanted);
    }

    @Test
    @DisplayName("[S4-D150] another print code does not validate a print code slot")
    void printCodeIsStrict() {
        standalone(element("AAA-001"));
        owned.add(element("BBB-001"));

        assertEquals(MISSING, deckStatus(generate(), 0));
    }

    @Test
    @DisplayName("[S4-D150] a print code slot is served before a generic one across the list")
    void printCodeBeforeGeneric() {
        collection(List.of(generic()));
        standalone(element("AAA-001"));
        owned.add(element("AAA-001"));

        OuicheListComputer.Computation result = generate();

        assertEquals(OWNED, deckStatus(result, 0));
        assertEquals(List.of(MISSING), listStatuses(result));
    }

    @Test
    @DisplayName("[S4-D161] an exact fit comes before a more demanding slot the copy does not fit")
    void exactFitFirst() {
        CardElement strict = element("AAA-001");
        strict.setCondition(CardCondition.NEAR_MINT);
        standalone(strict);
        standalone(generic());
        owned.add(element("AAA-001"));

        OuicheListComputer.Computation result = generate();

        assertEquals(MISSING, deckStatus(result, 0));
        assertEquals(OWNED, deckStatus(result, 1));
    }

    @Test
    @DisplayName("[S4-D161] rarity before generic, print code before rarity")
    void rarityRanksBetweenPrintCodeAndGeneric() {
        CardElement printed = element("AAA-001");
        standalone(generic());
        standalone(rarity("SR"));
        standalone(printed);
        CardElement first = element("AAA-001");
        first.setRarity(CardRarity.fromCode("SR"));
        owned.add(first);

        OuicheListComputer.Computation result = generate();

        assertEquals(List.of(MISSING, MISSING, OWNED),
                List.of(deckStatus(result, 0), deckStatus(result, 1), deckStatus(result, 2)));
    }

    @Test
    @DisplayName("[S4-D161] the stricter condition is served first")
    void stricterConditionFirst() {
        standalone(generic());
        standalone(condition(CardCondition.NEAR_MINT));
        CardElement copy = generic();
        copy.setCondition(CardCondition.NEAR_MINT);
        owned.add(copy);

        OuicheListComputer.Computation result = generate();

        assertEquals(MISSING, deckStatus(result, 0));
        assertEquals(OWNED, deckStatus(result, 1));
    }

    @Test
    @DisplayName("[S4-D150] don't remove comes first between equally demanding slots, across the list")
    void dontRemoveFirst() {
        standalone(generic());
        standalone(dontRemove(generic()));
        owned.add(generic());

        OuicheListComputer.Computation result = generate();

        assertEquals(MISSING, deckStatus(result, 0));
        assertEquals(OWNED, deckStatus(result, 1));
    }

    @Test
    @DisplayName("[S4-D161] card specificities come before don't remove")
    void specificityBeforeDontRemove() {
        standalone(dontRemove(generic()));
        standalone(element("AAA-001"));
        owned.add(element("AAA-001"));

        OuicheListComputer.Computation result = generate();

        assertEquals(MISSING, deckStatus(result, 0));
        assertEquals(OWNED, deckStatus(result, 1));
    }

    @Test
    @DisplayName("[S4-D159] a specific artwork comes before don't remove")
    void artworkBeforeDontRemove() {
        CardElement specific = generic();
        specific.setSpecificArtwork(true);
        standalone(dontRemove(generic()));
        standalone(specific);
        owned.add(generic());

        assertEquals(OWNED, deckStatus(generate(), 1));
    }

    @Test
    @DisplayName("[S4-D150] linked decks share the copy of a print code slot")
    void linkedDecksShareAPrintCodeCopy() {
        collection(List.of(), deck("A", generic()), deck("B", element("AAA-001")));
        owned.add(element("AAA-001"));
        owned.add(element("BBB-001"));

        OuicheListComputer.Computation result = generate();

        assertEquals(OWNED, linkedStatus(result, 0));
        assertEquals(OWNED, linkedStatus(result, 1));
        assertEquals(1, result.unusedCards().size());
    }

    @Test
    @DisplayName("[S4-D161] a demanding card of the list shares its copy with a generic deck slot")
    void listSharesDemandingCopyWithDecks() {
        collection(List.of(element("AAA-001")), deck("A", generic()));
        owned.add(element("AAA-001"));
        owned.add(generic());

        OuicheListComputer.Computation result = generate();

        assertEquals(List.of(OWNED), listStatuses(result));
        assertEquals(OWNED, linkedStatus(result, 0));
        assertEquals(1, result.unusedCards().size());
    }

    @Test
    @DisplayName("one copy shared by linked decks validates a single card of the list")
    void sharedCopyValidatesOneListCard() {
        collection(List.of(generic(), generic()), deck("A", generic()), deck("B", generic()));
        owned.add(generic());

        assertEquals(List.of(OWNED, MISSING), listStatuses(generate()));
    }

    @Test
    @DisplayName("sharing a copy below the required condition gives owned substandard")
    void sharingKeepsSubstandard() {
        collection(List.of(), deck("A", generic()), deck("B", condition(CardCondition.MINT)));
        owned.add(generic());

        OuicheListComputer.Computation result = generate();

        assertEquals(OWNED, linkedStatus(result, 0));
        assertEquals(SUBSTANDARD, linkedStatus(result, 1));
    }

    @Test
    @DisplayName("[S4-D161] a slot takes the least good copy that fits, leaving better ones")
    void leastGoodSufficientCopyFirst() {
        standalone(element("AAA-001"));
        standalone(condition(CardCondition.NEAR_MINT));
        CardElement nearMint = element("AAA-001");
        nearMint.setCondition(CardCondition.NEAR_MINT);
        owned.add(nearMint);
        owned.add(element("AAA-001"));

        OuicheListComputer.Computation result = generate();

        assertEquals(OWNED, deckStatus(result, 0));
        assertEquals(OWNED, deckStatus(result, 1));
    }
}
