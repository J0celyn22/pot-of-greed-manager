package Model.CardsLists;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * An {@link OwnershipStatus#OWNED_SUBSTANDARD} slot must keep the condition and rarity the
 * deck or collection WANTS and must remember the owned copy that was matched to it, so that
 * the saved detailed OuicheList can write both sets of values (the {@code S} flag and the
 * owned condition and rarity, {@code ouichelist.md}, "Saved files: grammar").
 *
 * <p>Spec basis: {@code ouichelist.md}, "Statuses (per wanted slot)" and "Computation" (status OWNED_SUBSTANDARD).
 * The loss that was fixed: a non-Global slot kept only the wanted values and forgot the owned
 * copy; a Global Collection slot was replaced by the owned copy and forgot the wanted values.
 */
public class OuicheListSubstandardMatchTest {

    private Card cardA;

    private static Card card(String konamiId, String passCode) {
        Card created = new Card();
        created.setKonamiId(konamiId);
        created.setPassCode(passCode);
        created.setImagePath("img/" + konamiId + ".jpg");
        return created;
    }

    private static CardElement wanted(Card card, CardCondition condition, CardRarity rarity) {
        CardElement slot = new CardElement(card);
        slot.setCondition(condition);
        slot.setRarity(rarity);
        return slot;
    }

    private static OwnedCardsCollection owning(CardElement... copies) {
        OwnedCardsCollection owned = new OwnedCardsCollection();
        owned.addBox("Box");
        owned.addCategoryToLastBox("Category");
        for (CardElement copy : copies) {
            owned.addCardToLastBox(copy);
        }
        return owned;
    }

    @BeforeEach
    void setUp() {
        OuicheListTestSupport.resetAll();
        cardA = card("KID-A", "1001");
    }

    @AfterEach
    void tearDown() {
        OuicheListTestSupport.resetAll();
    }

    // =========================================================================
    // Full computation: non-Global standalone deck
    // =========================================================================

    @Test
    void standaloneDeck_substandardSlot_keepsWantedValuesAndRemembersOwnedCopy() throws Exception {
        CardElement ownedCopy = wanted(cardA, CardCondition.PLAYED, CardRarity.COMMON);
        Deck deck = new Deck();
        deck.setName("Zombie Deck");
        deck.getMainDeck().add(wanted(cardA, CardCondition.NEAR_MINT, null));
        DecksAndCollectionsList decks = new DecksAndCollectionsList();
        decks.addDeck(deck);

        OuicheList.createOuicheList(owning(ownedCopy), decks);

        CardElement slot = OuicheList.getDetailedOuicheList().getDecks().get(0).getMainDeck().get(0);
        assertEquals(OwnershipStatus.OWNED_SUBSTANDARD, slot.getOwnershipStatus());
        assertEquals(CardCondition.NEAR_MINT, slot.getCondition());
        assertNull(slot.getRarity());
        CardElement remembered = slot.getMatchedOwnedCopy();
        assertNotNull(remembered);
        assertEquals(CardCondition.PLAYED, remembered.getCondition());
        assertEquals(CardRarity.COMMON, remembered.getRarity());
    }

    @Test
    void standaloneDeck_ownedSlot_hasNoRememberedCopy() throws Exception {
        Deck deck = new Deck();
        deck.setName("Zombie Deck");
        deck.getMainDeck().add(wanted(cardA, null, null));
        DecksAndCollectionsList decks = new DecksAndCollectionsList();
        decks.addDeck(deck);

        OuicheList.createOuicheList(owning(wanted(cardA, CardCondition.MINT, null)), decks);

        CardElement slot = OuicheList.getDetailedOuicheList().getDecks().get(0).getMainDeck().get(0);
        assertEquals(OwnershipStatus.OWNED, slot.getOwnershipStatus());
        assertNull(slot.getMatchedOwnedCopy());
    }

    // =========================================================================
    // Full computation: Global Collection (slot used to be replaced by the owned copy)
    // =========================================================================

    @Test
    void globalCollection_substandardSlot_keepsWantedConditionRarityAndRemembersOwnedCopy() throws Exception {
        CardElement ownedCopy = wanted(cardA, CardCondition.EXCELLENT, null);
        ThemeCollection globalCollection = new ThemeCollection();
        globalCollection.setName("Fiends");
        globalCollection.setGlobal(true);
        globalCollection.setCardsList(new ArrayList<>(List.of(wanted(cardA, CardCondition.NEAR_MINT, CardRarity.ULTRA_RARE))));
        DecksAndCollectionsList decks = new DecksAndCollectionsList();
        decks.addCollection(globalCollection);

        OuicheList.createOuicheList(owning(ownedCopy), decks);

        CardElement slot = OuicheList.getDetailedOuicheList().getCollections().get(0).getCardsList().get(0);
        assertEquals(OwnershipStatus.OWNED_SUBSTANDARD, slot.getOwnershipStatus());
        assertEquals(CardCondition.NEAR_MINT, slot.getCondition(),
                "the slot must keep the condition the collection WANTS");
        assertEquals(CardRarity.ULTRA_RARE, slot.getRarity(),
                "the slot must keep the rarity the collection WANTS");
        CardElement remembered = slot.getMatchedOwnedCopy();
        assertNotNull(remembered);
        assertEquals(CardCondition.EXCELLENT, remembered.getCondition());
        assertNull(remembered.getRarity());
    }

    @Test
    void globalCollection_substandardCompactKey_isBuiltFromWantedValues() throws Exception {
        ThemeCollection globalCollection = new ThemeCollection();
        globalCollection.setName("Fiends");
        globalCollection.setGlobal(true);
        globalCollection.setCardsList(new ArrayList<>(List.of(wanted(cardA, CardCondition.NEAR_MINT, null))));
        DecksAndCollectionsList decks = new DecksAndCollectionsList();
        decks.addCollection(globalCollection);

        OuicheList.createOuicheList(owning(wanted(cardA, CardCondition.PLAYED, null)), decks);

        assertEquals(1, OuicheList.getMaOuicheListSubstandard().size());
        String key = OuicheList.getMaOuicheListSubstandard().keySet().iterator().next();
        assertEquals("img/KID-A.jpg||NM|", key);
        assertEquals(1, OuicheList.getMaOuicheListSubstandardCounts().get(key));
    }

    // =========================================================================
    // Incremental updates
    // =========================================================================

    private Deck installDeckWithSlot(CardElement slot) {
        Deck deck = new Deck();
        deck.setName("D1");
        deck.getMainDeck().add(slot);
        DecksAndCollectionsList detailed = new DecksAndCollectionsList();
        detailed.addDeck(deck);
        OuicheList.setDetailedOuicheList(detailed);
        OuicheList.setMyCardsCollection(new OwnedCardsCollection());
        OuicheList.buildCompactMapForStatus(OwnershipStatus.MISSING,
                OuicheList.getMaOuicheList(), OuicheList.getMaOuicheListCounts());
        return deck;
    }

    @Test
    void ownedCardAdded_substandardRound_slotRemembersTheAddedCopy() {
        CardElement slot = wanted(cardA, CardCondition.NEAR_MINT, null);
        installDeckWithSlot(slot);
        CardElement added = wanted(cardA, CardCondition.PLAYED, CardRarity.COMMON);

        OuicheList.onOwnedCardAdded(added);

        assertEquals(OwnershipStatus.OWNED_SUBSTANDARD, slot.getOwnershipStatus());
        assertSame(added, slot.getMatchedOwnedCopy());
        assertEquals(CardCondition.NEAR_MINT, slot.getCondition());
    }

    @Test
    void deckCardAdded_substandardMatch_slotRemembersTheUnusedCopy() {
        installDeckWithSlot(wanted(card("KID-B", "1002"), null, null));
        CardElement unused = wanted(cardA, CardCondition.PLAYED, null);
        OuicheList.getUnusedCards().add(unused);
        CardElement added = wanted(cardA, CardCondition.NEAR_MINT, null);

        OuicheList.onDeckCardAdded(added, "D1", "main", null);

        assertEquals(OwnershipStatus.OWNED_SUBSTANDARD, added.getOwnershipStatus());
        assertSame(unused, added.getMatchedOwnedCopy());
    }

    @Test
    void ownedCardRemoved_substandardSlotBecomingMissing_forgetsTheCopy() {
        CardElement slot = wanted(cardA, CardCondition.NEAR_MINT, null);
        installDeckWithSlot(slot);
        CardElement added = wanted(cardA, CardCondition.PLAYED, null);
        OuicheList.onOwnedCardAdded(added);
        assertEquals(OwnershipStatus.OWNED_SUBSTANDARD, slot.getOwnershipStatus());

        OuicheList.onOwnedCardRemoved(added);

        assertEquals(OwnershipStatus.MISSING, slot.getOwnershipStatus());
        assertNull(slot.getMatchedOwnedCopy());
    }

    @Test
    void reorder_missingDisplacingSubstandard_transfersTheRememberedCopy() {
        CardElement substandard = wanted(cardA, CardCondition.NEAR_MINT, null);
        substandard.setOwnershipStatus(OwnershipStatus.OWNED_SUBSTANDARD);
        CardElement remembered = wanted(cardA, CardCondition.PLAYED, null);
        substandard.setMatchedOwnedCopy(remembered);
        CardElement missing = wanted(cardA, CardCondition.NEAR_MINT, null);
        Deck deck = installDeckWithSlot(substandard);
        deck.getMainDeck().add(missing);

        OuicheList.onDeckCardMoved(new CardElement(cardA), "D1", "main", null, 0, 1);

        assertEquals(OwnershipStatus.OWNED_SUBSTANDARD, missing.getOwnershipStatus());
        assertSame(remembered, missing.getMatchedOwnedCopy());
        assertEquals(OwnershipStatus.MISSING, substandard.getOwnershipStatus());
        assertNull(substandard.getMatchedOwnedCopy());
    }

    @Test
    void changingStatusAwayFromSubstandard_clearsTheRememberedCopy() {
        CardElement slot = wanted(cardA, null, null);
        slot.setOwnershipStatus(OwnershipStatus.OWNED_SUBSTANDARD);
        slot.setMatchedOwnedCopy(wanted(cardA, CardCondition.PLAYED, null));

        slot.setOwnershipStatus(OwnershipStatus.OWNED);

        assertNull(slot.getMatchedOwnedCopy());
    }

    @Test
    void copyConstructor_doesNotCopyTheRememberedCopy() {
        CardElement slot = wanted(cardA, null, null);
        slot.setOwnershipStatus(OwnershipStatus.OWNED_SUBSTANDARD);
        slot.setMatchedOwnedCopy(wanted(cardA, CardCondition.PLAYED, null));

        CardElement copy = new CardElement(slot);

        assertEquals(OwnershipStatus.MISSING, copy.getOwnershipStatus());
        assertNull(copy.getMatchedOwnedCopy());
        assertTrue(slot.getMatchedOwnedCopy() != null);
    }
}
