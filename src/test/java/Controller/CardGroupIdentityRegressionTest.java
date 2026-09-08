package Controller;

import Model.CardsLists.*;
import javafx.collections.ListChangeListener;
import javafx.collections.ObservableList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Direct regression coverage for the two-wrapper split described in the class javadoc on
 * {@link CardGroupRegistry#getOrCreateDeckSectionGroup}: two different {@link CardsGroup}
 * wrapper instances ending up covering the same backing card list. Mutations through either
 * wrapper's {@link ObservableList} facade still correctly mutate the shared backing list (so the
 * saved model stays correct), but a {@code GridView}/{@code FilteredList} bound to wrapper A is
 * never notified of mutations made through wrapper B, so cards silently stop appearing in the
 * display even though the underlying data is never actually lost.
 *
 * <p>This is the missing-cards investigation's leading, never-actually-confirmed-or-ruled-out
 * hypothesis. It was previously checked only by reading code (every construction path found does
 * correctly route through one of the {@code getOrCreate*} helpers below) but never verified by an
 * actual test, and not every code path was necessarily checked. This suite closes that gap.
 *
 * <p>Nothing here needs the JavaFX toolkit: {@link CardGroupRegistry#observableListFor} returns a
 * plain {@link CardGroupObservableList}, whose {@code doAdd}/{@code doRemove} both catch their own
 * {@code Platform.runLater} failures internally (see {@link CardGroupRegistry#resyncGridViewHeightForGroup}
 * and {@link CardGroupRegistry#reattachGridViewForGroup}'s javadoc) rather than propagating when no
 * toolkit is running -- mirroring {@code CardGroupRegistryOuicheListSyncTest}'s own note that
 * plain {@code ObservableList} wrapping does not require the toolkit.
 */
class CardGroupIdentityRegressionTest {

    private DecksAndCollectionsList originalDecksList;

    private static Card card(String name) {
        Card newCard = new Card();
        newCard.setName_EN(name);
        return newCard;
    }

    private static Deck deck(String name) {
        Deck newDeck = new Deck();
        newDeck.setName(name);
        return newDeck;
    }

    private static ThemeCollection themeCollection(String name) {
        ThemeCollection collection = new ThemeCollection();
        collection.setName(name);
        return collection;
    }

    @BeforeEach
    void setUp() {
        originalDecksList = UserInterfaceFunctions.getDecksList();
        CardGroupRegistryTestSupport.resetRegistries();
    }

    @AfterEach
    void tearDown() {
        UserInterfaceFunctions.setDecksList(originalDecksList);
        CardGroupRegistryTestSupport.resetRegistries();
    }

    // =========================================================================
    // getOrCreate* identity: two lookups for the same owner/backing-list must
    // return the same CardsGroup wrapper, not two independent ones.
    // =========================================================================

    @Test
    void getOrCreateDeckSectionGroup_calledTwiceWithSameArgs_returnsSameInstance() {
        Deck deck = deck("TestDeck");
        List<CardElement> mainDeck = deck.getMainDeck();

        CardsGroup first = CardGroupRegistry.getOrCreateDeckSectionGroup(
                deck, "main", "Main Deck", mainDeck);
        CardsGroup second = CardGroupRegistry.getOrCreateDeckSectionGroup(
                deck, "main", "Main Deck", mainDeck);

        assertSame(first, second,
                "Two lookups for the same deck/section/backing list must return the same "
                        + "CardsGroup wrapper, not two independent ones covering the same list");
    }

    @Test
    void getOrCreateDeckSectionGroup_differentBackingList_returnsFreshInstance() {
        Deck deck = deck("TestDeck");
        CardsGroup first = CardGroupRegistry.getOrCreateDeckSectionGroup(
                deck, "main", "Main Deck", deck.getMainDeck());

        List<CardElement> replacementList = new ArrayList<>();
        CardsGroup second = CardGroupRegistry.getOrCreateDeckSectionGroup(
                deck, "main", "Main Deck", replacementList);

        assertNotSame(first, second,
                "A genuinely different backing list must get its own wrapper -- confirms the "
                        + "identity check above is actually exercising backing-list comparison, "
                        + "not just always returning whatever was cached first");
    }

    @Test
    void getOrCreateCollectionCardsGroup_calledTwiceWithSameArgs_returnsSameInstance() {
        ThemeCollection collection = themeCollection("TestCollection");
        List<CardElement> cardsList = new ArrayList<>();
        collection.setCardsList(cardsList);

        CardsGroup first = CardGroupRegistry.getOrCreateCollectionCardsGroup(collection, cardsList);
        CardsGroup second = CardGroupRegistry.getOrCreateCollectionCardsGroup(collection, cardsList);

        assertSame(first, second);
    }

    @Test
    void getOrCreateCollectionExceptionsGroup_calledTwiceWithSameArgs_returnsSameInstance() {
        ThemeCollection collection = themeCollection("TestCollection");
        List<CardElement> exceptions = new ArrayList<>();

        CardsGroup first = CardGroupRegistry.getOrCreateCollectionExceptionsGroup(collection, exceptions);
        CardsGroup second = CardGroupRegistry.getOrCreateCollectionExceptionsGroup(collection, exceptions);

        assertSame(first, second);
    }

    // =========================================================================
    // observableListFor identity: two lookups for the same CardsGroup must
    // return the same ObservableList facade.
    // =========================================================================

    @Test
    void observableListFor_calledTwiceForSameGroup_returnsSameInstance() {
        CardsGroup group = new CardsGroup("Group", new ArrayList<>());

        ObservableList<CardElement> first = CardGroupRegistry.observableListFor(group);
        ObservableList<CardElement> second = CardGroupRegistry.observableListFor(group);

        assertSame(first, second,
                "Two lookups for the same CardsGroup must return the same ObservableList "
                        + "facade, not two independent wrappers over the same backing list");
    }

    // =========================================================================
    // End-to-end split-detection: the actual bug class this investigation
    // never confirmed fixed. A mutation made through one lookup of "the same"
    // group must be visible to a listener attached through a different lookup.
    // =========================================================================

    @Test
    void mutationThroughSecondLookup_isVisibleToListenerAttachedThroughFirstLookup() {
        CardsGroup group = new CardsGroup("Group", new ArrayList<>());

        ObservableList<CardElement> firstReference = CardGroupRegistry.observableListFor(group);
        AtomicInteger changeCount = new AtomicInteger(0);
        firstReference.addListener((ListChangeListener<CardElement>) change -> changeCount.incrementAndGet());

        // Simulates a second, independent code path resolving "the same" group -- e.g. a second
        // displayDecksAndCollections() rebuild constructing a fresh section item around the same
        // never-recreated backing list.
        ObservableList<CardElement> secondReference = CardGroupRegistry.observableListFor(group);
        secondReference.add(new CardElement(card("New Card")));

        assertEquals(1, changeCount.get(),
                "A mutation made through a second lookup of \"the same\" group must be visible "
                        + "to a listener attached through the first lookup -- if this fails, "
                        + "observableListFor is handing out two independent facades over the "
                        + "same backing list, which is exactly the missing-cards bug class this "
                        + "test guards against");
    }

    // =========================================================================
    // Simulated tree rebuild: getOrCreate* called twice in a row, as a real
    // displayDecksAndCollections() rebuild would -- this mirrors a Deck-owner
    // edit, which currently always triggers a full rebuild (see
    // DecksCollectionsController#refreshDecksAndCollectionsContentForAffectedOwners's
    // Deck-owner fallback), making this the exact scenario most likely to
    // manifest the split if it exists anywhere.
    // =========================================================================

    @Test
    void simulatedDeckSectionRebuild_groupAndListenerIdentitySurvivesTwoRebuilds() {
        Deck deck = deck("TestDeck");
        List<CardElement> mainDeck = deck.getMainDeck();

        // "Rebuild" #1, as displayDecksAndCollections() would on first display.
        CardsGroup firstRebuildGroup = CardGroupRegistry.getOrCreateDeckSectionGroup(
                deck, "main", "Main Deck", mainDeck);
        ObservableList<CardElement> firstRebuildList =
                CardGroupRegistry.observableListFor(firstRebuildGroup);
        AtomicInteger changeCount = new AtomicInteger(0);
        firstRebuildList.addListener((ListChangeListener<CardElement>) change -> changeCount.incrementAndGet());

        // "Rebuild" #2, as would happen after any edit that falls back to a full rebuild.
        CardsGroup secondRebuildGroup = CardGroupRegistry.getOrCreateDeckSectionGroup(
                deck, "main", "Main Deck", mainDeck);
        ObservableList<CardElement> secondRebuildList =
                CardGroupRegistry.observableListFor(secondRebuildGroup);

        assertSame(firstRebuildGroup, secondRebuildGroup,
                "The group identity must survive a full tree rebuild");
        assertSame(firstRebuildList, secondRebuildList,
                "The observable list facade must survive a full tree rebuild");

        secondRebuildList.add(new CardElement(card("Added After Rebuild")));
        assertEquals(1, changeCount.get(),
                "A listener wired during the first rebuild must still see mutations made "
                        + "through the list resolved after a second rebuild");
    }

    @Test
    void simulatedCollectionCardsRebuild_groupAndListenerIdentitySurvivesTwoRebuilds() {
        ThemeCollection collection = themeCollection("TestCollection");
        List<CardElement> cardsList = new ArrayList<>();
        collection.setCardsList(cardsList);

        CardsGroup firstRebuildGroup =
                CardGroupRegistry.getOrCreateCollectionCardsGroup(collection, cardsList);
        ObservableList<CardElement> firstRebuildList =
                CardGroupRegistry.observableListFor(firstRebuildGroup);
        AtomicInteger changeCount = new AtomicInteger(0);
        firstRebuildList.addListener((ListChangeListener<CardElement>) change -> changeCount.incrementAndGet());

        CardsGroup secondRebuildGroup =
                CardGroupRegistry.getOrCreateCollectionCardsGroup(collection, cardsList);
        ObservableList<CardElement> secondRebuildList =
                CardGroupRegistry.observableListFor(secondRebuildGroup);

        assertSame(firstRebuildGroup, secondRebuildGroup,
                "The group identity must survive a full tree rebuild");

        secondRebuildList.add(new CardElement(card("Added After Rebuild")));
        assertEquals(1, changeCount.get(),
                "A listener wired during the first rebuild must still see mutations made "
                        + "through the list resolved after a second rebuild");
    }

    @Test
    void simulatedCollectionExceptionsRebuild_groupAndListenerIdentitySurvivesTwoRebuilds() {
        ThemeCollection collection = themeCollection("TestCollection");
        List<CardElement> exceptions = new ArrayList<>();

        CardsGroup firstRebuildGroup =
                CardGroupRegistry.getOrCreateCollectionExceptionsGroup(collection, exceptions);
        ObservableList<CardElement> firstRebuildList =
                CardGroupRegistry.observableListFor(firstRebuildGroup);
        AtomicInteger changeCount = new AtomicInteger(0);
        firstRebuildList.addListener((ListChangeListener<CardElement>) change -> changeCount.incrementAndGet());

        CardsGroup secondRebuildGroup =
                CardGroupRegistry.getOrCreateCollectionExceptionsGroup(collection, exceptions);
        ObservableList<CardElement> secondRebuildList =
                CardGroupRegistry.observableListFor(secondRebuildGroup);

        assertSame(firstRebuildGroup, secondRebuildGroup,
                "The group identity must survive a full tree rebuild");

        secondRebuildList.add(new CardElement(card("Added After Rebuild")));
        assertEquals(1, changeCount.get(),
                "A listener wired during the first rebuild must still see mutations made "
                        + "through the list resolved after a second rebuild");
    }
}