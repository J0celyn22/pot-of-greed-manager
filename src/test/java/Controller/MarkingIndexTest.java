package Controller;

import Model.CardsLists.*;
import javafx.application.Platform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The index is a speed-up only: every marking must be the same with and without it.
 */
class MarkingIndexTest {

    private final List<Card> pool = new ArrayList<>();
    private DecksAndCollectionsList originalDecks;
    private OwnedCardsCollection originalOwned;
    private Random random;

    @BeforeEach
    void remember() {
        originalDecks = UserInterfaceFunctions.getDecksList();
        originalOwned = OuicheList.getMyCardsCollection();
    }

    @AfterEach
    void restore() {
        MarkingIndex.discard();
        UserInterfaceFunctions.setDecksList(originalDecks);
        OuicheList.setMyCardsCollection(originalOwned);
    }

    private String code(String prefix, int range) {
        return random.nextInt(5) == 0 ? null : prefix + random.nextInt(range);
    }

    private CardElement element() {
        CardElement element = new CardElement(pool.get(random.nextInt(pool.size())));
        if (random.nextBoolean()) {
            element.setCondition(CardCondition.values()[random.nextInt(CardCondition.values().length)]);
        }
        if (random.nextBoolean()) {
            element.setRarity(CardRarity.values()[random.nextInt(3)]);
        }
        return element;
    }

    private List<CardElement> elements(int bound) {
        List<CardElement> list = new ArrayList<>();
        int count = random.nextInt(bound);
        for (int i = 0; i < count; i++) {
            list.add(element());
        }
        return list;
    }

    private Deck deck(String name) {
        Deck deck = new Deck();
        deck.setName(name);
        deck.setMainDeck(elements(8));
        deck.setExtraDeck(elements(4));
        deck.setSideDeck(elements(3));
        return deck;
    }

    private OwnedCardsCollection randomModel(int seed) {
        random = new Random(seed);
        pool.clear();
        for (int i = 0; i < 25; i++) {
            Card card = new Card();
            card.setPassCode(code("pass", 20));
            card.setPrintCode(code("print", 30));
            card.setKonamiId(code("konami", 15));
            pool.add(card);
        }
        DecksAndCollectionsList decks = new DecksAndCollectionsList();
        decks.setDecks(new ArrayList<>(List.of(deck("Alpha"), deck("Béta"))));
        ThemeCollection collection = new ThemeCollection();
        collection.setName("Gamma");
        collection.setCardsList(elements(10));
        collection.setLinkedDecks(new ArrayList<>(List.of(new ArrayList<>(List.of(deck("Delta"))))));
        decks.setCollections(new ArrayList<>(List.of(collection)));
        OwnedCardsCollection owned = new OwnedCardsCollection();
        List<Box> boxes = new ArrayList<>();
        for (String boxName : List.of("Box one", "Box two")) {
            Box box = new Box(boxName);
            List<CardsGroup> groups = new ArrayList<>();
            for (String name : List.of("-Alpha-", "beta", "Gamma", "Delta", "Unsorted")) {
                groups.add(new CardsGroup(name, elements(9)));
            }
            box.setContent(groups);
            boxes.add(box);
        }
        owned.setOwnedCollection(boxes);
        UserInterfaceFunctions.setDecksList(decks);
        OuicheList.setMyCardsCollection(owned);
        return owned;
    }

    private List<Object> markings(OwnedCardsCollection owned) {
        List<Object> results = new ArrayList<>();
        for (Box box : owned.getOwnedCollection()) {
            for (CardsGroup group : box.getContent()) {
                for (CardElement element : group.getCardList()) {
                    for (String name : List.of("Alpha", "Béta", "Gamma", "Delta", "Unsorted")) {
                        results.add(CardSortingRules.computeCardNeedsSorting(element.getCard(), name));
                        results.add(CardSortingRules.isUpgradeCandidate(element, name));
                        results.add(CardQualityService.isDegradedCopyInDeckOrCollection(element, name));
                        results.add(CardQualityService.findOwnedUpgradeCandidates(element, name));
                    }
                    results.add(CardQualityService.collectOwnedCopies(owned, element.getCard()));
                }
            }
        }
        return results;
    }

    @Test
    @DisplayName("markings are identical with and without the index on random data")
    void sameResultsAsScanning() {
        for (int seed = 0; seed < 200; seed++) {
            OwnedCardsCollection owned = randomModel(seed);
            List<Object> scanned = markings(owned);
            try (MarkingIndex.Scope ignored = MarkingIndex.open()) {
                assertEquals(scanned, markings(owned), "seed " + seed);
            }
        }
    }

    @Test
    @DisplayName("marking something as modified discards the index")
    void modificationDiscardsIndex() {
        OwnedCardsCollection owned = randomModel(1);
        Card card = pool.stream().filter(candidate -> candidate.getPassCode() != null).findFirst().orElseThrow();
        try (MarkingIndex.Scope ignored = MarkingIndex.open()) {
            int before = CardQualityService.collectOwnedCopies(owned, card).size();
            owned.getOwnedCollection().get(0).getContent().get(0).getCardList().add(new CardElement(card));
            UserInterfaceFunctions.markMyCollectionDirty();
            assertEquals(before + 1, CardQualityService.collectOwnedCopies(owned, card).size());
        } finally {
            UserInterfaceFunctions.clearMyCollectionDirty();
        }
    }

    @Test
    @DisplayName("on the JavaFX thread the index does not survive the event that built it")
    void indexDiscardedAfterEvent() throws Exception {
        try {
            Platform.startup(() -> {
            });
        } catch (IllegalStateException alreadyStarted) {
            // Another test started the toolkit.
        }
        CompletableFuture<MarkingIndex> first = new CompletableFuture<>();
        CompletableFuture<MarkingIndex> later = new CompletableFuture<>();
        Platform.runLater(() -> {
            first.complete(MarkingIndex.active());
            Platform.runLater(() -> later.complete(MarkingIndex.active()));
        });
        assertNotNull(first.get(10, TimeUnit.SECONDS));
        assertNotSame(first.get(), later.get(10, TimeUnit.SECONDS));
    }
}
