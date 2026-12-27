package Model.CardsLists;

import Controller.CollectionStateTracker;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * ouichelist.md, "Synchronisation" ([S4-D153]): several cards at once, chained modifications, what is not
 * followed, and the duration.
 */
class OuicheListSynchronizerTest {

    private final Random random = new Random(20261227L);
    private OwnedCardsCollection owned;
    private DecksAndCollectionsList wanted;
    private CardsGroup binder;

    private static String describe(CardElement slot) {
        CardElement matched = slot.getMatchedOwnedCopy();
        return slot.getCard().getImagePath() + ":" + slot.getOwnershipStatus() + "/" + slot.getCondition()
                + (matched == null ? "" : "<" + matched.getCondition()) + " ";
    }

    private static String snapshot() {
        StringBuilder text = new StringBuilder();
        DecksAndCollectionsList list = OuicheList.getDetailedOuicheList();
        for (boolean global : new boolean[]{false, true}) {
            for (ThemeCollection collection : list.getCollections()) {
                if (collection.isGlobal() != global) {
                    continue;
                }
                text.append('[').append(collection.getName()).append(' ');
                collection.getLinkedDecks().forEach(unit -> {
                    text.append('(');
                    unit.forEach(deck -> appendDeck(text, deck));
                    text.append(')');
                });
                collection.getCardsList().forEach(slot -> text.append(describe(slot)));
                text.append(']');
            }
        }
        list.getDecks().forEach(deck -> appendDeck(text, deck));
        List<String> available = new ArrayList<>();
        for (CardElement card : OuicheList.getUnusedCards()) {
            available.add(card.getCard().getImagePath() + '/' + card.getCondition());
        }
        Collections.sort(available);
        return text + " available=" + available
                + " missing=" + new TreeMap<>(OuicheList.getMaOuicheListCounts())
                + " upgrade=" + new TreeMap<>(OuicheList.getMaOuicheListSubstandardCounts());
    }

    private static void appendDeck(StringBuilder text, Deck deck) {
        text.append('{').append(deck.getName()).append(' ');
        for (List<CardElement> cards : List.of(deck.getMainDeck(), deck.getExtraDeck(), deck.getSideDeck())) {
            cards.forEach(slot -> text.append(describe(slot)));
            text.append('|');
        }
        text.append('}');
    }

    @BeforeEach
    void runSynchronisationsAtOnce() {
        OuicheList.setSynchronisationScheduler(null);
    }

    @AfterEach
    void resetStaticState() {
        OuicheList.stopTracking();
        OuicheList.setDetailedOuicheList(null);
        OuicheList.setUnusedCards(null);
        OuicheList.setMyCardsCollection(null);
    }

    private CardElement element(int cardNumber) {
        Card card = new Card();
        card.setKonamiId(Integer.toString(cardNumber));
        card.setPassCode(Integer.toString(cardNumber));
        card.setName_EN("Card " + cardNumber);
        card.setImagePath("art" + cardNumber + "-" + random.nextInt(2));
        if (random.nextInt(4) == 0) {
            card.setPrintCode("SET-" + cardNumber + "-" + random.nextInt(2));
        }
        CardElement result = new CardElement(card);
        if (random.nextInt(3) == 0) {
            result.setCondition(random.nextBoolean() ? CardCondition.NEAR_MINT : CardCondition.PLAYED);
        }
        if (random.nextInt(5) == 0) {
            result.setSpecificArtwork(true);
            result.setArtwork(1);
        }
        result.setDontRemove(random.nextInt(8) == 0);
        return result;
    }

    private Deck deck(String name, int size, int cards) {
        Deck result = new Deck();
        result.setName(name);
        for (int i = 0; i < size; i++) {
            List<List<CardElement>> parts = List.of(result.getMainDeck(), result.getExtraDeck(), result.getSideDeck());
            parts.get(random.nextInt(3)).add(element(random.nextInt(cards)));
        }
        return result;
    }

    private void build(int collections, int deckSize, int ownedCount, int cards) {
        owned = new OwnedCardsCollection();
        Box box = new Box("Box");
        binder = new CardsGroup("Binder");
        box.getContent().add(binder);
        owned.getOwnedCollection().add(box);
        for (int i = 0; i < ownedCount; i++) {
            binder.getCardList().add(element(random.nextInt(cards)));
        }
        wanted = new DecksAndCollectionsList();
        for (int i = 0; i < collections; i++) {
            ThemeCollection collection = new ThemeCollection();
            collection.setName("Collection " + i);
            collection.setGlobal(i % 3 == 2);
            collection.addDeck(deck("Linked " + i, deckSize, cards));
            collection.addDeckToExistingUnit(deck("Sibling " + i, deckSize, cards), 0);
            collection.addDeck(deck("Alone " + i, deckSize, cards));
            for (int j = 0; j < deckSize; j++) {
                collection.getCardsList().add(element(random.nextInt(cards)));
            }
            wanted.addCollection(collection);
            wanted.addDeck(deck("Deck " + i, deckSize, cards));
        }
    }

    private void generateAndTrack() throws Exception {
        OuicheList.setDetailedOuicheList(null);
        OuicheList.setMyCardsCollection(owned);
        OuicheList.createOuicheList(owned, wanted);
    }

    private void modify(int cards) {
        List<List<CardElement>> lists = new ArrayList<>();
        wanted.getDecks().forEach(deck -> lists.add(deck.getMainDeck()));
        for (ThemeCollection collection : wanted.getCollections()) {
            lists.add(collection.getCardsList());
            collection.getLinkedDecks().forEach(unit -> unit.forEach(deck -> lists.add(deck.getSideDeck())));
        }
        List<CardElement> target = lists.get(random.nextInt(lists.size()));
        List<CardElement> ownedCards = binder.getCardList();
        switch (random.nextInt(9)) {
            case 0 -> ownedCards.add(random.nextInt(ownedCards.size() + 1), element(random.nextInt(cards)));
            case 1 -> {
                if (!ownedCards.isEmpty()) {
                    ownedCards.remove(random.nextInt(ownedCards.size()));
                }
            }
            case 2 -> target.add(random.nextInt(target.size() + 1), element(random.nextInt(cards)));
            case 3 -> {
                if (!target.isEmpty()) {
                    target.remove(random.nextInt(target.size()));
                }
            }
            case 4 -> Collections.shuffle(target, random);
            case 5 -> Collections.shuffle(wanted.getDecks(), random);
            case 6 -> Collections.shuffle(wanted.getCollections(), random);
            case 7 -> {
                ThemeCollection collection = wanted.getCollections()
                        .get(random.nextInt(wanted.getCollections().size()));
                collection.setGlobal(!collection.isGlobal());
            }
            default -> {
                if (wanted.getDecks().size() > 1) {
                    wanted.getDecks().remove(random.nextInt(wanted.getDecks().size()));
                } else {
                    wanted.addDeck(deck("New " + random.nextInt(1000), 5, cards));
                }
            }
        }
    }

    @Test
    @DisplayName("Chained modifications on many cards give the same list as a generation")
    void chainedModificationsEqualGeneration() throws Exception {
        int cards = 12;
        for (int world = 0; world < 60; world++) {
            build(3, 8, 40, cards);
            generateAndTrack();
            for (int step = 0; step < 40; step++) {
                modify(cards);
                OuicheList.requestSynchronisation();
                String synchronised = snapshot();
                DecksAndCollectionsList kept = OuicheList.getDetailedOuicheList();
                List<CardElement> keptAvailable = OuicheList.getUnusedCards();
                generateAndTrack();
                assertEquals(snapshot(), synchronised, "world " + world + " step " + step);
                OuicheList.setDetailedOuicheList(kept);
                OuicheList.setUnusedCards(keptAvailable);
                OuicheList.startTracking(owned, wanted);
            }
        }
    }

    @Test
    @DisplayName("The Collection, Deck and section objects the views hold are kept")
    void listObjectsAreKept() throws Exception {
        build(2, 8, 20, 10);
        generateAndTrack();
        DecksAndCollectionsList list = OuicheList.getDetailedOuicheList();
        ThemeCollection collection = list.getCollections().get(0);
        Deck deck = list.getDecks().get(0);
        List<CardElement> main = deck.getMainDeck();

        wanted.getDecks().get(0).getMainDeck().add(element(1));
        OuicheList.requestSynchronisation();

        assertSame(list, OuicheList.getDetailedOuicheList());
        assertSame(collection, list.getCollections().get(0));
        assertSame(deck, list.getDecks().get(0));
        assertSame(main, list.getDecks().get(0).getMainDeck());
    }

    @Test
    @DisplayName("A list put there by another way, such as the Friend's Load, is not generated again")
    void listFromElsewhereIsNotFollowed() throws Exception {
        build(1, 8, 20, 10);
        generateAndTrack();
        DecksAndCollectionsList imported = new DecksAndCollectionsList();
        OuicheList.setDetailedOuicheList(imported);

        wanted.getDecks().get(0).getMainDeck().add(element(1));
        OuicheList.requestSynchronisation();

        assertFalse(OuicheList.synchronise());
        assertTrue(imported.getDecks().isEmpty());
    }

    @Test
    @DisplayName("Nothing modified: nothing changes and the list is not marked")
    void unchangedSourcesChangeNothing() throws Exception {
        build(2, 8, 20, 10);
        generateAndTrack();
        assertFalse(OuicheList.synchronise());
    }

    @Test
    @DisplayName("A loaded list that lacks a slot of the sources is completed by the next update")
    void listNotMirroringTheSourcesIsRepaired() throws Exception {
        build(2, 8, 20, 10);
        wanted.getDecks().get(0).getMainDeck().add(element(1));
        generateAndTrack();
        String generated = snapshot();
        OuicheList.getDetailedOuicheList().getDecks().get(0).getMainDeck().clear();
        OuicheList.startTracking(owned, wanted);

        assertTrue(OuicheList.synchronise());
        assertEquals(generated, snapshot());
    }

    @Test
    @DisplayName("Marking My Collection or a Deck as modified is enough to update the list")
    void markingAsModifiedUpdatesTheList() throws Exception {
        build(1, 8, 0, 10);
        generateAndTrack();
        CardElement wantedCard = wanted.getDecks().get(0).getMainDeck().isEmpty()
                ? null : wanted.getDecks().get(0).getMainDeck().get(0);
        if (wantedCard == null) {
            wantedCard = element(1);
            wanted.getDecks().get(0).getMainDeck().add(wantedCard);
            CollectionStateTracker.markDirty(wanted.getDecks().get(0));
        }
        binder.getCardList().add(new CardElement(wantedCard));
        CollectionStateTracker.markMyCollectionDirty();
        String synchronised = snapshot();
        CollectionStateTracker.clearMyCollectionDirty();
        CollectionStateTracker.clearAllDirtyDecksAndCollections();
        generateAndTrack();

        assertEquals(snapshot(), synchronised);
    }

    @Test
    @DisplayName("Only the sections whose display changes are reported; the others keep their elements")
    void onlyChangedSectionsAreReported() throws Exception {
        build(2, 8, 0, 10);
        wanted.getDecks().get(0).getMainDeck().add(element(99));
        generateAndTrack();

        binder.getCardList().add(element(500));
        assertFalse(OuicheList.synchronise(), "nobody wants this card");

        Deck deck = OuicheList.getDetailedOuicheList().getDecks().get(0);
        Deck other = OuicheList.getDetailedOuicheList().getDecks().get(1);
        List<CardElement> otherElements = new ArrayList<>(other.getMainDeck());
        binder.getCardList().add(new CardElement(wanted.getDecks().get(0).getMainDeck()
                .get(wanted.getDecks().get(0).getMainDeck().size() - 1)));

        assertTrue(OuicheList.synchronise());
        assertFalse(OuicheList.isStructureChangedByLastSynchronisation());
        assertEquals(List.of(new OuicheList.ChangedSection(deck, "main")),
                OuicheList.getSectionsChangedByLastSynchronisation());
        assertEquals(otherElements, other.getMainDeck());
    }

    @Test
    @DisplayName("Duration of one update on a large collection")
    void durationOnALargeCollection() throws Exception {
        build(40, 40, 8000, 3000);
        generateAndTrack();
        long generation = System.nanoTime();
        generateAndTrack();
        generation = System.nanoTime() - generation;
        long total = 0;
        for (int step = 0; step < 30; step++) {
            binder.getCardList().add(element(random.nextInt(3000)));
            long start = System.nanoTime();
            OuicheList.synchronise();
            if (step >= 10) {
                total += System.nanoTime() - start;
            }
        }
        System.out.println("MEASURE generation " + generation / 1_000_000 + " ms, update "
                + total / 20 / 1_000_000 + " ms");
    }
}
