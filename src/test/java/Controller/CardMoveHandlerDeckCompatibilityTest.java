package Controller;

import Model.CardsLists.*;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Deck-compatibility redirection of {@link CardMoveHandler#doMove}: a Main or Extra Deck destination takes only
 * the cards that belong in it. The single-mutation-before-Platform-calls ordering of the other test classes
 * applies.
 */
class CardMoveHandlerDeckCompatibilityTest {

    private DecksAndCollectionsList originalDecksList;
    private OwnedCardsCollection originalOwnedCollection;

    private static Card cardWithProperties(String name, String... properties) {
        Card card = new Card();
        card.setName_EN(name);
        card.setCardProperties(new ArrayList<>(List.of(properties)));
        return card;
    }

    private static Card mainDeckMonster(String name) {
        return cardWithProperties(name, "Effect");
    }

    private static Card extraDeckMonster(String name) {
        return cardWithProperties(name, "Effect", "Fusion");
    }

    /**
     * Builds a standalone Deck, the Box named after it with its three section categories, and a source category.
     */
    private static Deck deckWithMirroredOwnedCollectionBox(String deckName) {
        Deck deck = new Deck();
        deck.setName(deckName);
        DecksAndCollectionsList dac = new DecksAndCollectionsList();
        dac.setDecks(new ArrayList<>(List.of(deck)));
        UserInterfaceFunctions.setDecksList(dac);

        CardsGroup mainGroup = new CardsGroup("Main Deck", new ArrayList<>());
        CardsGroup extraGroup = new CardsGroup("Extra Deck", new ArrayList<>());
        CardsGroup sideGroup = new CardsGroup("Side Deck", new ArrayList<>());
        Box deckBox = new Box(deckName);
        deckBox.setContent(new ArrayList<>(List.of(mainGroup, extraGroup, sideGroup)));

        OwnedCardsCollection owned = new OwnedCardsCollection();
        Box sourceBox = new Box("Source");
        sourceBox.setContent(new ArrayList<>(List.of(new CardsGroup("Loose cards", new ArrayList<>()))));
        owned.setOwnedCollection(new ArrayList<>(List.of(deckBox, sourceBox)));
        OuicheList.setMyCardsCollection(owned);

        return deck;
    }

    private static CardsGroup sectionGroup(String deckName, String sectionDisplayName) {
        OwnedCardsCollection owned = OuicheList.getMyCardsCollection();
        for (Box box : owned.getOwnedCollection()) {
            if (box.getName().equals(deckName)) {
                for (CardsGroup group : box.getContent()) {
                    if (group.getName().equals(sectionDisplayName)) {
                        return group;
                    }
                }
            }
        }
        throw new IllegalStateException("fixture section group not found: " + sectionDisplayName);
    }

    /**
     * Puts the card in the source category and moves it to "Deck / Section".
     */
    private static void move(Card card, String target) {
        CardElement element = new CardElement(card);
        sectionGroup("Source", "Loose cards").getCardList().add(element);
        String[] names = target.split(" / ");
        OwnedDestination destination =
                OwnedDestination.deckSection(OuicheList.getMyCardsCollection(), names[0], names[1]);
        try {
            CardMoveHandler.doMove(element, destination);
        } catch (Throwable ignored) {
            // Expected in this headless test JVM; the list mutation already happened.
        }
    }

    @BeforeEach
    void saveGlobalState() {
        originalDecksList = UserInterfaceFunctions.getDecksList();
        originalOwnedCollection = OuicheList.getMyCardsCollection();
    }

    @AfterEach
    void restoreGlobalState() {
        UserInterfaceFunctions.setDecksList(originalDecksList);
        OuicheList.setMyCardsCollection(originalOwnedCollection);
    }

    // ── Correctly targeted single card ──────────────────────────────────────────

    @Test
    void mainDeckCard_movedToMainDeck_landsInMainDeck() {
        deckWithMirroredOwnedCollectionBox("TestDeck");
        move(mainDeckMonster("Main Card"), "TestDeck / Main Deck");

        assertEquals(1, sectionGroup("TestDeck", "Main Deck").getCardList().size());
        assertEquals(0, sectionGroup("TestDeck", "Extra Deck").getCardList().size());
    }

    @Test
    void extraDeckCard_movedToExtraDeck_landsInExtraDeck() {
        deckWithMirroredOwnedCollectionBox("TestDeck");
        move(extraDeckMonster("Extra Card"), "TestDeck / Extra Deck");

        assertEquals(1, sectionGroup("TestDeck", "Extra Deck").getCardList().size());
        assertEquals(0, sectionGroup("TestDeck", "Main Deck").getCardList().size());
    }

    @Test
    void anyCard_movedToSideDeck_landsInSideDeckRegardlessOfType() {
        deckWithMirroredOwnedCollectionBox("TestDeck");
        move(extraDeckMonster("Extra Card"), "TestDeck / Side Deck");
        move(mainDeckMonster("Main Card"), "TestDeck / Side Deck");

        assertEquals(2, sectionGroup("TestDeck", "Side Deck").getCardList().size());
    }

    // ── Mismatched target — documents the missing redirect ──────────────────────
    // Models what happens to every non-primary card of a mixed "Move to..." bulk
    // selection, for the exact same reason as CardAddToListHandler: the destination
    // is resolved purely from the path string, with no DeckCompatibility check at all.

    @Test
    void extraDeckCard_movedToMainDeckTarget_shouldRedirectToExtraDeck() {
        deckWithMirroredOwnedCollectionBox("TestDeck");
        move(extraDeckMonster("Extra Card"), "TestDeck / Main Deck");

        assertEquals(0, sectionGroup("TestDeck", "Main Deck").getCardList().size(),
                "Extra-deck card must not stay in the Main Deck");
        assertEquals(1, sectionGroup("TestDeck", "Extra Deck").getCardList().size(),
                "Extra-deck card should have been redirected to the Extra Deck");
    }

    @Test
    void mainDeckCard_movedToExtraDeckTarget_shouldRedirectToMainDeck() {
        deckWithMirroredOwnedCollectionBox("TestDeck");
        move(mainDeckMonster("Main Card"), "TestDeck / Extra Deck");

        assertEquals(0, sectionGroup("TestDeck", "Extra Deck").getCardList().size(),
                "Main-deck card must not stay in the Extra Deck");
        assertEquals(1, sectionGroup("TestDeck", "Main Deck").getCardList().size(),
                "Main-deck card should have been redirected to the Main Deck");
    }
}