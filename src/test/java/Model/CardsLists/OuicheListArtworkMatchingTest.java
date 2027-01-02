package Model.CardsLists;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Specific artwork matching of the OuicheList generation: docs/spec/ouichelist.md,
 * "Computation", {@code [S4-44]} and {@code [S4-D159]}.
 */
public class OuicheListArtworkMatchingTest {

    private static final OwnershipStatus OWNED = OwnershipStatus.OWNED;
    private static final OwnershipStatus MISSING = OwnershipStatus.MISSING;
    private final DecksAndCollectionsList wanted = new DecksAndCollectionsList();
    private final List<CardElement> owned = new ArrayList<>();

    private static Card artwork(int number) {
        Card card = new Card();
        card.setKonamiId("KID-001");
        card.setPassCode("0000000" + number);
        card.setImagePath("img/" + number + ".jpg");
        card.setArtNumber(String.valueOf(number));
        return card;
    }

    private static CardElement anyArtwork() {
        CardElement element = new CardElement(artwork(1));
        element.setSpecificArtwork(false);
        element.setOwnershipStatus(OwnershipStatus.MISSING);
        return element;
    }

    private static CardElement specific(int number) {
        CardElement element = new CardElement(artwork(number));
        element.setSpecificArtwork(true);
        element.setArtwork(number);
        element.setOwnershipStatus(OwnershipStatus.MISSING);
        return element;
    }

    private static Deck deck(String name, CardElement... slots) {
        Deck deck = new Deck();
        deck.setName(name);
        deck.setMainDeck(new ArrayList<>(List.of(slots)));
        return deck;
    }

    private static List<OwnershipStatus> statuses(List<CardElement> slots) {
        return slots.stream().map(CardElement::getOwnershipStatus).toList();
    }

    private static List<OwnershipStatus> deckStatuses(OuicheListComputer.Computation result, int index) {
        return statuses(result.detailedList().getDecks().get(index).getMainDeck());
    }

    private static List<OwnershipStatus> linkedStatuses(OuicheListComputer.Computation result, int index) {
        return statuses(result.detailedList().getCollections().get(0).getLinkedDecks().get(0)
                .get(index).getMainDeck());
    }

    private static List<OwnershipStatus> listStatuses(OuicheListComputer.Computation result) {
        return statuses(result.detailedList().getCollections().get(0).getCardsList());
    }

    @BeforeEach
    void setUp() {
        OuicheListTestSupport.resetAll();
    }

    @AfterEach
    void tearDown() {
        OuicheListTestSupport.resetAll();
    }

    private ThemeCollection collection(List<CardElement> cards, Deck... linkedGroup) {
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
        return collection;
    }

    private void own(int number) {
        CardElement copy = new CardElement(artwork(number));
        owned.add(copy);
    }

    private OuicheListComputer.Computation generate() {
        return OuicheListComputer.compute(owned, wanted);
    }

    @Test
    @DisplayName("[S4-44] another artwork does not validate a specific artwork slot")
    void otherArtworkDoesNotValidate() {
        wanted.addDeck(deck("Deck", specific(2)));
        own(1);

        assertEquals(List.of(MISSING), deckStatuses(generate(), 0));
    }

    @Test
    @DisplayName("[S4-D159] specific artwork slots are served first within a deck")
    void specificFirstWithinDeck() {
        wanted.addDeck(deck("Deck", anyArtwork(), specific(2)));
        own(2);
        own(1);

        assertEquals(List.of(OWNED, OWNED), deckStatuses(generate(), 0));
    }

    @Test
    @DisplayName("[S4-D159] specific artwork slots are served first across the whole list")
    void specificFirstAcrossList() {
        collection(List.of(anyArtwork()));
        wanted.addDeck(deck("Deck", specific(2)));
        own(2);

        OuicheListComputer.Computation result = generate();

        assertEquals(List.of(OWNED), deckStatuses(result, 0));
        assertEquals(List.of(MISSING), listStatuses(result));
    }

    @Test
    @DisplayName("[S4-44] a linked deck does not share another artwork")
    void linkedDeckDoesNotShareOtherArtwork() {
        collection(List.of(), deck("A", anyArtwork()), deck("B", specific(2)));
        own(1);

        assertEquals(List.of(MISSING), linkedStatuses(generate(), 1));
    }

    @Test
    @DisplayName("linked decks still share one copy of the right artwork")
    void linkedDeckSharesSpecificArtwork() {
        collection(List.of(), deck("A", anyArtwork()), deck("B", specific(2)));
        own(2);
        own(1);

        OuicheListComputer.Computation result = generate();

        assertEquals(List.of(OWNED), linkedStatuses(result, 0));
        assertEquals(List.of(OWNED), linkedStatuses(result, 1));
        assertEquals(1, result.unusedCards().size());
    }

    @Test
    @DisplayName("linked decks count the maximum of one deck, not the sum")
    void linkedDeckSharingDoesNotAccumulate() {
        collection(List.of(), deck("A", anyArtwork()), deck("B", anyArtwork(), anyArtwork()));
        own(1);

        assertEquals(List.of(OWNED, MISSING), linkedStatuses(generate(), 1));
    }

    @Test
    @DisplayName("one deck copy validates only one entry of the collection's own list")
    void listSharingDoesNotAccumulate() {
        collection(List.of(anyArtwork(), anyArtwork()), deck("A", anyArtwork()));
        own(1);

        assertEquals(List.of(OWNED, MISSING), listStatuses(generate()));
    }

    @Test
    @DisplayName("[S4-44] the collection's own list does not share another artwork")
    void listDoesNotShareOtherArtwork() {
        collection(List.of(specific(2)), deck("A", anyArtwork()));
        own(1);

        assertEquals(List.of(MISSING), listStatuses(generate()));
    }

    @Test
    @DisplayName("a deck shares the specific artwork already validating the collection's list")
    void deckSharesSpecificArtworkOfList() {
        collection(List.of(specific(2)), deck("A", anyArtwork()));
        own(2);
        own(1);

        OuicheListComputer.Computation result = generate();

        assertEquals(List.of(OWNED), listStatuses(result));
        assertEquals(List.of(OWNED), linkedStatuses(result, 0));
        assertEquals(1, result.unusedCards().size());
    }

    @Test
    @DisplayName("a specific artwork below the required condition is owned substandard")
    void substandardSpecificArtwork() {
        CardElement slot = specific(2);
        slot.setCondition(CardCondition.MINT);
        wanted.addDeck(deck("Deck", slot));
        own(2);

        assertEquals(List.of(OwnershipStatus.OWNED_SUBSTANDARD), deckStatuses(generate(), 0));
    }

    @Test
    @DisplayName("the copy in the required condition is preferred")
    void rightConditionPreferred() {
        CardElement slot = specific(2);
        slot.setCondition(CardCondition.MINT);
        wanted.addDeck(deck("Deck", slot));
        own(2);
        own(2);
        owned.get(1).setCondition(CardCondition.MINT);

        assertEquals(List.of(OWNED), deckStatuses(generate(), 0));
    }

    private void trackDetailedList(CardElement... slots) {
        DecksAndCollectionsList detailed = new DecksAndCollectionsList();
        detailed.addDeck(deck("Deck", slots));
        OuicheList.setDetailedOuicheList(detailed);
        OuicheList.setMyCardsCollection(new OwnedCardsCollection());
    }

    @Test
    @DisplayName("[S4-44] incremental update: an added copy does not fill another artwork slot")
    void addedCopyDoesNotFillOtherArtwork() {
        CardElement slot = specific(2);
        trackDetailedList(slot);

        OuicheList.onOwnedCardAdded(new CardElement(artwork(1)));

        assertEquals(MISSING, slot.getOwnershipStatus());
    }

    @Test
    @DisplayName("[S4-44] incremental update: a freed copy does not move to another artwork slot")
    void freedCopyDoesNotMoveToOtherArtwork() {
        CardElement removed = anyArtwork();
        removed.setOwnershipStatus(OWNED);
        CardElement slot = specific(2);
        trackDetailedList(removed, slot);

        OuicheList.onDeckCardRemoved(removed, "Deck", "main", null, 0);

        assertEquals(MISSING, slot.getOwnershipStatus());
    }

    @Test
    @DisplayName("[S4-D162] a generic slot leaves the asked artwork to its slot when another copy fits")
    void specificFirstBeforeQuality() {
        CardElement strict = specific(2);
        strict.setCondition(CardCondition.MINT);
        wanted.addDeck(deck("Deck", anyArtwork(), strict));
        own(2);
        own(1);

        assertEquals(List.of(OWNED, OwnershipStatus.OWNED_SUBSTANDARD), deckStatuses(generate(), 0));
    }

    @Test
    @DisplayName("[S4-D162] a full fit comes before a specific artwork the copy does not fit")
    void fullFitBeforeSpecificArtwork() {
        CardElement strict = specific(2);
        strict.setCondition(CardCondition.MINT);
        wanted.addDeck(deck("Deck", anyArtwork(), strict));
        own(2);

        assertEquals(List.of(OWNED, MISSING), deckStatuses(generate(), 0));
    }

    @Test
    @DisplayName("linked decks take from My Collection only the maximum one of them asks for")
    void linkedDecksTakeOnlyTheMaximum() {
        collection(List.of(), deck("A", anyArtwork(), anyArtwork(), anyArtwork()),
                deck("B", anyArtwork(), anyArtwork()));
        for (int i = 0; i < 5; i++) {
            own(1);
        }

        OuicheListComputer.Computation result = generate();

        assertEquals(List.of(OWNED, OWNED, OWNED), linkedStatuses(result, 0));
        assertEquals(List.of(OWNED, OWNED), linkedStatuses(result, 1));
        assertEquals(2, result.unusedCards().size());
    }

    @Test
    @DisplayName("linked decks ask only for the copies the largest one still misses")
    void linkedDecksShareAPartialOwnership() {
        collection(List.of(), deck("A", anyArtwork(), anyArtwork(), anyArtwork()),
                deck("B", anyArtwork(), anyArtwork()));
        own(1);

        OuicheListComputer.Computation result = generate();

        assertEquals(List.of(OWNED, MISSING, MISSING), linkedStatuses(result, 0));
        assertEquals(List.of(OWNED, MISSING), linkedStatuses(result, 1));
    }
}
