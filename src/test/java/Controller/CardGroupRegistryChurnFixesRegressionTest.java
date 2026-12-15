package Controller;

import Model.CardsLists.Card;
import Model.CardsLists.CardElement;
import Model.CardsLists.CardsGroup;
import View.GridViewSizer;
import javafx.application.Platform;
import javafx.collections.ListChangeListener;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import org.controlsfx.control.GridView;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Regression tests locking in four real bugs found and fixed during the GridView/TreeView churn
 * investigation, none of which had a test protecting against a re-regression before this suite:
 *
 * <ul>
 *   <li><b>Listener accumulation</b> ({@link CardGroupRegistry#setSectionVisibilityListener}) --
 *       used to register directly via {@code observableList.addListener(...)}, leaving one more
 *       permanently-registered listener (closing over an increasingly stale {@code DataTreeItem})
 *       after every full {@code displayDecksAndCollections()} rebuild.</li>
 *   <li><b>Pending-resync deduplication</b> ({@link CardGroupRegistry#resyncGridViewHeightForGroup})
 *       -- used to schedule a fresh {@code Platform.runLater} on every call; a burst of adds to
 *       the same group within one pulse queued redundant resyncs.</li>
 *   <li><b>Width-triggered resync batching</b> ({@link CardGroupRegistry#scheduleWidthTriggeredHeightResync})
 *       -- replaced N independent per-cell {@code Platform.runLater} dispatches with one
 *       deduplicated sweep over every live GridView.</li>
 *   <li><b>{@link CardGroupObservableList#doAdd}/{@code doRemove} routing correctness</b> -- a
 *       growing mutation must never pay for the detach/reattach workaround (only a shrink can
 *       trigger the ControlsFX defect it guards against), while a shrinking mutation must.</li>
 * </ul>
 *
 * <p>The resync-dedup and width-batching tests need the real, running JavaFX Application Thread
 * -- not just a started toolkit -- to prove a burst of calls collapses to a single deferred
 * {@code Platform.runLater} action, following the exact blocking-then-latch idiom already
 * established by {@code PythonCardScannerBridgeFrameCoalescingTest}.
 *
 * <p><b>How the actual resize execution is counted.</b> Neither Mockito nor a {@link GridView}
 * subclass can observe this directly: {@link GridViewSizer} is a {@code final} utility class of
 * static methods (unmockable without inline/static mocking, which this project's Mockito usage
 * doesn't rely on elsewhere), and {@code GridView}'s own height setters are inherited from
 * {@code javafx.scene.layout.Region}, which declares them {@code final}. Instead, {@link
 * CountingCardsGroup} overrides {@link CardsGroup#getCardList()} (a plain, overridable method) --
 * every test in this class registers a live {@code GridView} but deliberately <em>never</em>
 * registers a {@code FilteredList} for it, which forces {@code
 * resyncGridViewHeightForGroup}/{@code scheduleWidthTriggeredHeightResync}'s deferred callback
 * down their {@code group.getCardList()} fallback branch (see either method's source) instead of
 * reading a {@code FilteredList} size -- so every actual resize execution calls {@code
 * getCardList()} exactly twice (once for the null-check, once for {@code .size()}), giving an
 * exact, unambiguous count of how many times the callback body actually ran.
 */
class CardGroupRegistryChurnFixesRegressionTest {

    @BeforeAll
    static void startFxToolkit() throws InterruptedException {
        CountDownLatch toolkitReady = new CountDownLatch(1);
        try {
            Platform.startup(toolkitReady::countDown);
        } catch (IllegalStateException alreadyStarted) {
            toolkitReady.countDown();
        }
        toolkitReady.await();
    }

    private static Card card(String name) {
        Card newCard = new Card();
        newCard.setName_EN(name);
        return newCard;
    }

    /**
     * Registers {@code grid} as the live GridView for {@code group}, with a {@link FilteredList}
     * wrapping the group's observable list already attached as its items -- mirroring what
     * {@code CardTreeCell} wires up for a group actually on screen.
     */
    private static FilteredList<CardElement> registerLiveGroup(CardsGroup group, GridView<CardElement> grid) {
        ObservableList<CardElement> observableList = CardGroupRegistry.observableListFor(group);
        FilteredList<CardElement> filteredList = new FilteredList<>(observableList);
        grid.setItems(filteredList);
        CardGroupRegistry.GROUP_GRID_VIEWS.put(group, new WeakReference<>(grid));
        CardGroupRegistry.GROUP_FILTERED_LISTS.put(group, new WeakReference<>(filteredList));
        return filteredList;
    }

    /**
     * Registers {@code grid} as the live GridView for {@code group} with <b>no</b> {@link
     * FilteredList} -- deliberately, so the resize callback's fallback branch calls {@code
     * group.getCardList()} and a {@link CountingCardsGroup} can count actual executions. See the
     * class javadoc.
     */
    private static void registerLiveGroupWithoutFilteredList(CardsGroup group, GridView<CardElement> grid) {
        CardGroupRegistry.GROUP_GRID_VIEWS.put(group, new WeakReference<>(grid));
    }

    /**
     * Occupies the FX Application Thread with a blocking task so subsequent {@code
     * Platform.runLater} dispatches queue up but cannot start yet -- exactly the window in which
     * a dedup guard must stay engaged across a whole burst. Mirrors {@code
     * PythonCardScannerBridgeFrameCoalescingTest#burstOfFrames_whileFxThreadBusyElsewhere_coalescesToOneDelivery}.
     *
     * @return the latch to count down once the burst of calls under test has been issued
     */
    private static CountDownLatch blockFxThread() throws InterruptedException {
        CountDownLatch fxThreadBusyStarted = new CountDownLatch(1);
        CountDownLatch releaseFxThread = new CountDownLatch(1);
        Platform.runLater(() -> {
            fxThreadBusyStarted.countDown();
            try {
                releaseFxThread.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        });
        assertTrue(fxThreadBusyStarted.await(5, TimeUnit.SECONDS),
                "FX thread never picked up the blocking task");
        return releaseFxThread;
    }

    /**
     * Blocks until every {@code Platform.runLater} task queued before this call has run, by
     * queuing one more and awaiting it -- since the FX Application Thread drains its queue FIFO,
     * everything queued earlier is guaranteed to have completed first.
     */
    private static void awaitFxThreadSettled() throws InterruptedException {
        CountDownLatch settled = new CountDownLatch(1);
        Platform.runLater(settled::countDown);
        assertTrue(settled.await(5, TimeUnit.SECONDS), "FX thread never drained the queued work");
    }

    @BeforeEach
    void resetRegistries() {
        CardGroupRegistryTestSupport.resetRegistries();
    }

    @AfterEach
    void tearDown() {
        CardGroupRegistryTestSupport.resetRegistries();
    }

    @Test
    void setSectionVisibilityListener_calledRepeatedlyForSameGroup_onlyLastListenerFires() {
        CardsGroup group = new CardsGroup("Group", new ArrayList<>());
        ObservableList<CardElement> observableList = CardGroupRegistry.observableListFor(group);

        int registrationCount = 5;
        AtomicInteger[] counters = new AtomicInteger[registrationCount];
        for (int index = 0; index < registrationCount; index++) {
            AtomicInteger counter = new AtomicInteger(0);
            counters[index] = counter;
            CardGroupRegistry.setSectionVisibilityListener(group, observableList,
                    (ListChangeListener<CardElement>) change -> counter.incrementAndGet());
        }

        observableList.add(new CardElement(card("New Card")));

        for (int index = 0; index < registrationCount - 1; index++) {
            assertEquals(0, counters[index].get(),
                    "listener #" + index + " should have been replaced (removed) by the next "
                            + "registration, not left accumulating on the list");
        }
        assertEquals(1, counters[registrationCount - 1].get(),
                "only the most recently registered listener should fire");
    }

    // =========================================================================
    // Listener accumulation
    // =========================================================================

    @Test
    void resyncGridViewHeightForGroup_burstOfCallsWithinOnePulse_resizesExactlyOnce() throws Exception {
        AtomicInteger getCardListCalls = new AtomicInteger(0);
        CardsGroup group = new CountingCardsGroup("Group", new ArrayList<>(), getCardListCalls);
        // Kept in a local variable (rather than passed inline) so the WeakReference registered
        // below can't be garbage-collected mid-test.
        GridView<CardElement> liveGrid = new GridView<>();
        registerLiveGroupWithoutFilteredList(group, liveGrid);
        // observableListFor's own one-time backing-list lookup also calls getCardList() -- start
        // counting only from here, so the assertions below reflect resize executions alone.
        CardGroupRegistry.observableListFor(group);
        getCardListCalls.set(0);

        CountDownLatch releaseFxThread = blockFxThread();
        for (int callIndex = 0; callIndex < 20; callIndex++) {
            CardGroupRegistry.resyncGridViewHeightForGroup(group);
        }
        releaseFxThread.countDown();
        awaitFxThreadSettled();
        // Give a moment past settling in case (incorrectly) more than one resync had been
        // scheduled -- asserting immediately after settling could pass even with a bug if a
        // second, wrongly-queued resize just hadn't run yet.
        Thread.sleep(200);

        assertEquals(2, getCardListCalls.get(),
                "20 resync calls for the same group within one pulse (e.g. a burst of scanner "
                        + "adds) must collapse to exactly 1 actual resize (2 getCardList() calls "
                        + "-- see class javadoc), not one resize per call");
    }

    // =========================================================================
    // Pending-resync deduplication
    // =========================================================================

    @Test
    void resyncGridViewHeightForGroup_afterPreviousResyncSettled_schedulesAgain() throws Exception {
        AtomicInteger getCardListCalls = new AtomicInteger(0);
        CardsGroup group = new CountingCardsGroup("Group", new ArrayList<>(), getCardListCalls);
        // Kept in a local variable (rather than passed inline) so the WeakReference registered
        // below can't be garbage-collected mid-test.
        GridView<CardElement> liveGrid = new GridView<>();
        registerLiveGroupWithoutFilteredList(group, liveGrid);
        CardGroupRegistry.observableListFor(group);
        getCardListCalls.set(0);

        CardGroupRegistry.resyncGridViewHeightForGroup(group);
        awaitFxThreadSettled();
        assertEquals(2, getCardListCalls.get(), "the first resync should have run exactly once");

        CardGroupRegistry.resyncGridViewHeightForGroup(group);
        awaitFxThreadSettled();

        assertEquals(4, getCardListCalls.get(),
                "a resync requested after the previous one fully settled must schedule its own "
                        + "new resize, not be silently dropped because PENDING_HEIGHT_RESYNC "
                        + "was left stuck");
    }

    @Test
    void scheduleWidthTriggeredHeightResync_burstOfCallsWithinOnePulse_sweepsEveryGroupExactlyOnce()
            throws Exception {
        AtomicInteger getCardListCallsA = new AtomicInteger(0);
        AtomicInteger getCardListCallsB = new AtomicInteger(0);
        CardsGroup groupA = new CountingCardsGroup("Group A", new ArrayList<>(), getCardListCallsA);
        CardsGroup groupB = new CountingCardsGroup("Group B", new ArrayList<>(), getCardListCallsB);
        // Kept in local variables (rather than passed inline) so the WeakReferences registered
        // below can't be garbage-collected mid-test.
        GridView<CardElement> liveGridA = new GridView<>();
        GridView<CardElement> liveGridB = new GridView<>();
        registerLiveGroupWithoutFilteredList(groupA, liveGridA);
        registerLiveGroupWithoutFilteredList(groupB, liveGridB);
        CardGroupRegistry.observableListFor(groupA);
        CardGroupRegistry.observableListFor(groupB);
        getCardListCallsA.set(0);
        getCardListCallsB.set(0);

        CountDownLatch releaseFxThread = blockFxThread();
        // Simulates 20 currently-realized CardTreeCells' width listeners all firing for the
        // same shared cardWidthProperty/treeView.widthProperty() change.
        for (int callIndex = 0; callIndex < 20; callIndex++) {
            CardGroupRegistry.scheduleWidthTriggeredHeightResync();
        }
        releaseFxThread.countDown();
        awaitFxThreadSettled();
        Thread.sleep(200);

        assertEquals(2, getCardListCallsA.get(),
                "20 width-change calls within one pulse must collapse to exactly 1 sweep (2 "
                        + "getCardList() calls per group -- see class javadoc), not one "
                        + "dispatch per realized cell");
        assertEquals(2, getCardListCallsB.get(),
                "the single sweep must still cover every live group, not just the first one "
                        + "found");
    }

    // =========================================================================
    // Width-triggered resync batching
    // =========================================================================

    @Test
    void doAdd_growsBackingListAtRequestedIndex_withoutDetachingLiveGridView() {
        CardsGroup group = new CardsGroup("Group", new ArrayList<>());
        GridView<CardElement> liveGrid = new GridView<>();
        registerLiveGroup(group, liveGrid);
        ObservableList<CardElement> observableList = CardGroupRegistry.observableListFor(group);

        ObservableList<CardElement> itemsBeforeAdd = liveGrid.getItems();
        CardElement inserted = new CardElement(card("Inserted First"));
        observableList.add(0, inserted);
        observableList.add(new CardElement(card("Appended Second")));

        assertSame(itemsBeforeAdd, liveGrid.getItems(),
                "doAdd must never swap the live GridView's items -- growing a group can never "
                        + "trigger the ControlsFX shrink defect that doAdd's sibling doRemove "
                        + "guards against, so it should let GridView pick up the addition "
                        + "incrementally instead of paying for a full detach/reattach cycle");
        assertEquals(2, group.getCardList().size());
        assertSame(inserted, group.getCardList().get(0),
                "an indexed add must land at the requested index in the backing list");
    }

    // =========================================================================
    // CardGroupObservableList#doAdd / doRemove routing correctness
    // =========================================================================

    @Test
    void doRemove_withLiveGridView_detachesBeforeMutatingAndReattachesOnceSettled() throws Exception {
        List<CardElement> backingList = new ArrayList<>(List.of(new CardElement(card("Existing Card"))));
        CardsGroup group = new CardsGroup("Group", backingList);
        GridView<CardElement> liveGrid = new GridView<>();
        FilteredList<CardElement> filteredList = registerLiveGroup(group, liveGrid);
        ObservableList<CardElement> observableList = CardGroupRegistry.observableListFor(group);
        assertSame(filteredList, liveGrid.getItems(), "test setup: grid must start on the real list");

        // The FX thread is held busy so the deferred reattachment cannot run before the assertion.
        CountDownLatch releaseFxThread = blockFxThread();
        observableList.remove(0);

        // detachGridViewForGroup runs synchronously, before the mutation, swapping in a fresh
        // empty placeholder -- so by the time remove() returns, the GridView's items must no
        // longer be the original FilteredList.
        boolean detachedBeforeReattachment = liveGrid.getItems() != filteredList;
        releaseFxThread.countDown();
        assertTrue(detachedBeforeReattachment,
                "doRemove must detach the live GridView (swap to a placeholder) before "
                        + "mutating, to work around the ControlsFX shrink defect -- see "
                        + "CardGroupObservableList's class javadoc");
        assertTrue(group.getCardList().isEmpty());

        // reattachGridViewForGroup is deferred via Platform.runLater to the next pulse, once the
        // change notification has fully propagated.
        awaitFxThreadSettled();
        assertSame(filteredList, liveGrid.getItems(),
                "once the mutation has settled, the GridView must be reattached to the real, "
                        + "already-updated FilteredList");
    }

    /**
     * A {@link CardsGroup} that counts every call to {@link #getCardList()} -- see the class
     * javadoc for why this is what the dedup tests below count actual resize executions with.
     */
    private static final class CountingCardsGroup extends CardsGroup {
        private final AtomicInteger callCount;

        CountingCardsGroup(String name, List<CardElement> cardList, AtomicInteger callCount) {
            super(name, cardList);
            this.callCount = callCount;
        }

        @Override
        public List<CardElement> getCardList() {
            callCount.incrementAndGet();
            return super.getCardList();
        }
    }
}