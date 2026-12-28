package Controller;

import Model.CardsLists.*;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.collections.ListChangeListener;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import org.controlsfx.control.GridView;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.ref.WeakReference;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * CardGroupRegistry — shared, static service layer for all live {@link CardsGroup} registries
 * that were previously scattered as static fields on {@code CardTreeCell}.
 *
 * <p>All registries use {@link WeakHashMap} (or {@link HashMap} where strong
 * references are required) so that entries are eligible for GC once the owning model object
 * is no longer referenced elsewhere in the application.</p>
 *
 * <p>Callers outside the View package that previously used
 * {@code CardTreeCell.someStaticMethod()} should be updated to call
 * {@code CardGroupRegistry.someStaticMethod()} instead.</p>
 */
public final class CardGroupRegistry {

    /**
     * Prefix prepended to a {@link CardsGroup} name to mark it as an archetype group
     * (read-only in the Decks & Collections and Archetypes tabs).
     */
    public static final String ARCHETYPE_MARKER = "[ARCHETYPE]";

    // ── Sentinel / marker values ──────────────────────────────────────────────
    /**
     * Maps each {@link CardsGroup} to the {@link ObservableList} that wraps its
     * backing card list and drives the corresponding {@link GridView}.
     * WeakHashMap: entries are GC'd when the CardsGroup is no longer referenced.
     */
    public static final WeakHashMap<CardsGroup, ObservableList<CardElement>>
            GROUP_OBSERVABLE_LISTS = new WeakHashMap<>();

    // ── Group-level observable-list registry ──────────────────────────────────
    /**
     * Maps each {@link CardsGroup} to a weak reference of the {@link GridView} that
     * currently renders it.  The reference becomes {@code null} when the cell is recycled.
     */
    public static final WeakHashMap<CardsGroup, WeakReference<GridView<CardElement>>>
            GROUP_GRID_VIEWS = new WeakHashMap<>();
    /**
     * Maps each {@link CardsGroup} to a weak reference of the {@link FilteredList} that
     * wraps its observable list, enabling the active middle-pane filter to be updated
     * without rebuilding the tree.
     */
    public static final WeakHashMap<CardsGroup,
            WeakReference<FilteredList<CardElement>>>
            GROUP_FILTERED_LISTS = new WeakHashMap<>();
    /**
     * Maps each {@link Deck} to its section sub-map keyed {@code "main"}, {@code "extra"},
     * or {@code "side"}.  Strong HashMap so GC never drops a Deck key mid-operation.
     */
    public static final HashMap<Deck, Map<String, CardsGroup>>
            DECK_SECTION_GROUPS = new HashMap<>();
    /**
     * Maps each {@link ThemeCollection} to its primary "Cards" {@link CardsGroup} so
     * paste/drop operations can route through the {@link ObservableList} rather than the
     * raw backing list.
     */
    public static final WeakHashMap<ThemeCollection, CardsGroup>
            COLLECTION_CARDS_GROUPS = new WeakHashMap<>();
    /**
     * Maps each {@link ThemeCollection} to its "Cards not to add" exclusion
     * {@link CardsGroup}.
     */
    public static final WeakHashMap<ThemeCollection, CardsGroup>
            COLLECTION_EXCEPTIONS_GROUPS = new WeakHashMap<>();

    // ── Deck-section registry (strong map — Deck lifetime equals model lifetime) ──
    /**
     * Maps each {@link CardsGroup} to the set of pass-codes / Konami IDs for multi-artwork
     * cards whose full artwork set is not yet owned.  Populated by
     * {@code RealMainController} after building the D&C / OuicheList tree.
     */
    public static final WeakHashMap<CardsGroup, Set<String>>
            MISSING_ARTWORK_SETS = new WeakHashMap<>();

    // ── ThemeCollection card-group registries ─────────────────────────────────
    /**
     * Groups with a {@link #resyncGridViewHeightForGroup} call already queued via
     * {@link Platform#runLater} but not yet run. Backed by a weak set so a group that stops
     * being referenced elsewhere while a resync is pending doesn't leak. Every add site
     * (all reached from the JavaFX Application Thread, same as {@link #dropHandledByCell}
     * below) only ever adds/removes its own group, so no further synchronization is needed.
     */
    private static final Set<CardsGroup> PENDING_HEIGHT_RESYNC =
            Collections.newSetFromMap(new WeakHashMap<>());
    /**
     * Tracks the single currently-registered section-visibility {@link ListChangeListener} for
     * each group's observable list, so {@link #setSectionVisibilityListener} can remove the
     * previous one before registering a new one instead of accumulating.
     *
     * <p>{@code DecksCollectionsController}'s tree-item builders ({@code createDeckTreeItem},
     * {@code createThemeCollectionTreeItem}) each wire a small listener onto a section's
     * observable list, to add/remove that section's {@code DataTreeItem} as its list becomes
     * non-empty/empty. Every {@code displayDecksAndCollections()} call reconstructs that
     * DataTreeItem fresh, closing a new listener over it — but the observable list underneath is
     * the same persistent, {@code getOrCreate}-cached one every time (see
     * {@link #getOrCreateDeckSectionGroup}, {@link #getOrCreateCollectionCardsGroup},
     * {@link #getOrCreateCollectionExceptionsGroup}). Registering directly via
     * {@code observableList.addListener(...)}, with nothing ever removing the previous rebuild's
     * listener, left one more permanently-registered listener on the same list after every full
     * rebuild — each one closing over an increasingly stale, orphaned {@code DataTreeItem} from a
     * tree that no longer exists. Since a Deck-section edit currently always triggers a full
     * rebuild (see {@code DecksCollectionsController#refreshDecksAndCollectionsContentForAffectedOwners}'s
     * Deck-owner fallback), this could accumulate on literally every edit to any deck, for the
     * life of the session — with no way to clear it short of restarting the app.
     */
    private static final WeakHashMap<CardsGroup, ListChangeListener<CardElement>>
            GROUP_VISIBILITY_LISTENERS = new WeakHashMap<>();

    // ── Missing-artwork registry ───────────────────────────────────────────────
    /**
     * Legacy global missing-set retained for callers that have not yet been updated to
     * use the per-group API.  The per-group sets are preferred.
     */
    public static final Set<String> LEGACY_GLOBAL_MISSING_SET = ConcurrentHashMap.newKeySet();
    private static final Logger logger = LoggerFactory.getLogger(CardGroupRegistry.class);

    // ── Active middle-pane filter ─────────────────────────────────────────────

    /**
     * Active filter predicate applied to every GridView in the middle pane.
     * {@code null} means no filtering (all cards shown).
     */
    /**
     * Active filter predicate applied to every GridView. Public so View classes can read it.
     */
    public static Predicate<Card> activeMiddleFilter = null;

    /**
     * Optional element-level filter ANDed into every {@link FilteredList} predicate.
     * Unlike {@link #activeMiddleFilter} (which operates on {@link Card}), this predicate
     * receives the individual {@link CardElement} so per-copy fields such as
     * {@code customTags} can be tested precisely. {@code null} means inactive (pass all
     * elements).
     */
    public static Predicate<CardElement> activeMiddleElementFilter = null;

    // ── Drop-event double-fire guard ──────────────────────────────────────────

    /**
     * Set to {@code true} by the {@code wrapper.setOnDragDropped} handler in
     * {@link View.CardGridCellDropHandler} when it successfully processes a drop, so
     * the enclosing {@code grid.setOnDragDropped} can detect the double-fire and bail
     * out immediately.  Always reset to {@code false} at the very start of
     * {@code wrapper.setOnDragDropped} so it is never stale across drag sessions.
     * Both handlers execute on the JavaFX Application Thread — no synchronisation needed.
     */
    public static boolean dropHandledByCell = false;

    // ── Last insertion ────────────────────────────────────────────────────────
    private static final WeakHashMap<CardsGroup, WeakReference<CardElement>>
            LAST_INSERTED_ELEMENTS = new WeakHashMap<>();

    static void recordInsertion(CardsGroup group, CardElement element) {
        LAST_INSERTED_ELEMENTS.put(group, new WeakReference<>(element));
    }

    /**
     * @return the element most recently inserted in {@code group} through
     * {@link #observableListFor}, or {@code null} if there is none
     */
    static CardElement lastInsertedElement(CardsGroup group) {
        WeakReference<CardElement> reference = LAST_INSERTED_ELEMENTS.get(group);
        return reference == null ? null : reference.get();
    }

    // ── Private constructor (utility class) ───────────────────────────────────

    private CardGroupRegistry() {
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Observable-list accessors
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Returns (or creates) the {@link ObservableList} that backs the {@link GridView} for
     * the given group.  Adding or removing through this list updates both the model and the
     * GridView automatically.
     *
     * <p>Backed by {@link CardGroupObservableList} rather than a plain
     * {@code FXCollections.observableList(...)} wrapper: every add/remove/set made through the
     * returned list detaches the group's live GridView (if any) first and reattaches it once the
     * change has settled, working around a ControlsFX {@code GridCell} defect that otherwise
     * crashes mid-render whenever a live, on-screen group's card count shrinks. See
     * {@link CardGroupObservableList}'s class Javadoc for the full explanation.
     */
    public static ObservableList<CardElement> observableListFor(CardsGroup group) {
        if (group == null) {
            return FXCollections.observableArrayList();
        }
        return GROUP_OBSERVABLE_LISTS.computeIfAbsent(group, targetGroup -> {
            List<CardElement> backing = targetGroup.getCardList();
            if (backing == null) {
                backing = new ArrayList<>();
                targetGroup.setCardList(backing);
            }
            return new CardGroupObservableList(backing, targetGroup);
        });
    }

    /**
     * Registers {@code listener} as the section-visibility listener for {@code group}'s
     * observable list, first removing whatever listener was previously registered this way for
     * the same group. See {@link #GROUP_VISIBILITY_LISTENERS}'s javadoc for why this replaces
     * rather than accumulates.
     *
     * @param group          the group {@code listener} is being wired for
     * @param observableList {@code group}'s live observable list — normally the result of
     *                       {@link #observableListFor(CardsGroup)}
     * @param listener       the new visibility listener to register
     */
    public static void setSectionVisibilityListener(
            CardsGroup group,
            ObservableList<CardElement> observableList,
            ListChangeListener<CardElement> listener) {
        if (group == null || observableList == null || listener == null) {
            return;
        }
        ListChangeListener<CardElement> previous =
                GROUP_VISIBILITY_LISTENERS.get(group);
        if (previous != null) {
            observableList.removeListener(previous);
        }
        observableList.addListener(listener);
        GROUP_VISIBILITY_LISTENERS.put(group, listener);
    }

    /**
     * Recomputes the preferred height of the {@link GridView} currently rendering
     * {@code group}.  No-ops silently if the group's grid has been GC'd or is not visible.
     *
     * <p>This is a pure UI side effect: every call site across the codebase invokes it as a
     * fire-and-forget statement, often with data-mutation logic still to run afterward in the
     * same method (e.g. {@link #dropInsertIntoGroup}'s sibling-section redirect). Dispatching
     * to {@link Platform#runLater} can throw if the JavaFX toolkit was never started — notably
     * in this project's own unit tests, which drive this class directly without an
     * {@code Application} thread. Such a failure must never propagate: doing so would abort
     * whichever caller invoked this method partway through, silently skipping any of its own
     * remaining logic. The failure is logged rather than surfaced.
     */
    public static void triggerHeightAdjustment(CardsGroup group) {
        if (group == null) {
            return;
        }
        try {
            Platform.runLater(() -> {
                WeakReference<GridView<CardElement>> gridRef = GROUP_GRID_VIEWS.get(group);
                if (gridRef == null) {
                    return;
                }
                GridView<CardElement> grid = gridRef.get();
                if (grid == null) {
                    GROUP_GRID_VIEWS.remove(group);
                    return;
                }
                int numItems = group.getCardList() == null ? 0 : group.getCardList().size();
                adjustGridViewHeightStatic(grid, numItems);
            });
        } catch (IllegalStateException toolkitNotInitialized) {
            logger.debug("Skipped grid height adjustment — JavaFX toolkit not running", toolkitNotInitialized);
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Deck-section registry
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Registers (or replaces) the {@link CardsGroup} for a specific section of a
     * {@link Deck}.
     *
     * @param deck    the owning deck
     * @param section one of {@code "main"}, {@code "extra"}, or {@code "side"} (lower-case)
     * @param group   the CardsGroup to associate with this section
     */
    public static void registerDeckSectionGroup(Deck deck, String section, CardsGroup group) {
        if (deck == null || section == null || group == null) {
            return;
        }
        DECK_SECTION_GROUPS
                .computeIfAbsent(deck, newDeck -> new HashMap<>())
                .put(section, group);
    }

    /**
     * Returns the {@link CardsGroup} for the given section of a {@link Deck}, or
     * {@code null} if not registered.
     *
     * @param deck    the owning deck
     * @param section one of {@code "main"}, {@code "extra"}, or {@code "side"}
     */
    public static CardsGroup getDeckSectionGroup(Deck deck, String section) {
        if (deck == null || section == null) {
            return null;
        }
        Map<String, CardsGroup> sectionMap = DECK_SECTION_GROUPS.get(deck);
        return sectionMap == null ? null : sectionMap.get(section);
    }

    /**
     * Returns the existing {@link CardsGroup} for {@code deck}/{@code section} if its backing
     * list is still the same object as {@code backingList}, otherwise constructs a fresh one,
     * registers it, and returns it.
     *
     * <p>{@link #GROUP_OBSERVABLE_LISTS} is keyed by {@link CardsGroup} <em>wrapper</em> identity.
     * {@code DecksCollectionsController} rebuilds its whole tree on every edit, constructing new
     * wrapper instances around the same never-recreated backing lists. If two different wrappers
     * ever cover the same list, {@link #observableListFor} hands out two independent
     * {@link ObservableList} facades; additions through either facade still mutate the shared data
     * (model and OuicheList stay correct) but listeners on one facade are never notified of
     * mutations through the other, so the GridView bound to one facade silently stops reflecting
     * changes. Reusing the same wrapper eliminates that split entirely.</p>
     */
    public static CardsGroup getOrCreateDeckSectionGroup(
            Deck deck, String section, String displayLabel, List<CardElement> backingList) {
        CardsGroup existing = getDeckSectionGroup(deck, section);
        if (existing != null && existing.getCardList() == backingList) {
            return existing;
        }
        CardsGroup fresh = new CardsGroup(displayLabel, backingList);
        registerDeckSectionGroup(deck, section, fresh);
        return fresh;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Collection-group registries
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Registers the primary "Cards" group for a {@link ThemeCollection}.
     */
    public static void registerCollectionCardsGroup(ThemeCollection collection, CardsGroup group) {
        if (collection != null && group != null) {
            COLLECTION_CARDS_GROUPS.put(collection, group);
        }
    }

    /**
     * Returns the primary "Cards" group for a {@link ThemeCollection}, or {@code null}.
     */
    public static CardsGroup getCollectionCardsGroup(ThemeCollection collection) {
        return collection == null ? null : COLLECTION_CARDS_GROUPS.get(collection);
    }

    /**
     * Returns the existing "Cards" {@link CardsGroup} for {@code collection} if its backing
     * list is still the same object as {@code backingList}, otherwise constructs and registers
     * a fresh one. See {@link #getOrCreateDeckSectionGroup} for the rationale.
     */
    public static CardsGroup getOrCreateCollectionCardsGroup(
            ThemeCollection collection, List<CardElement> backingList) {
        CardsGroup existing = getCollectionCardsGroup(collection);
        if (existing != null && existing.getCardList() == backingList) {
            return existing;
        }
        CardsGroup fresh = new CardsGroup("Cards", backingList);
        registerCollectionCardsGroup(collection, fresh);
        return fresh;
    }

    /**
     * Registers the "Cards not to add" exclusion group for a {@link ThemeCollection}.
     */
    public static void registerCollectionExceptionsGroup(ThemeCollection collection, CardsGroup group) {
        if (collection != null && group != null) {
            COLLECTION_EXCEPTIONS_GROUPS.put(collection, group);
        }
    }

    /**
     * Returns the "Cards not to add" exclusion group for a {@link ThemeCollection}, or {@code null}.
     */
    public static CardsGroup getCollectionExceptionsGroup(ThemeCollection collection) {
        return collection == null ? null : COLLECTION_EXCEPTIONS_GROUPS.get(collection);
    }

    /**
     * Returns the existing "Cards not to add" {@link CardsGroup} for {@code collection} if its
     * backing list is still the same object as {@code backingList}, otherwise constructs and
     * registers a fresh one. See {@link #getOrCreateDeckSectionGroup} for the rationale.
     */
    public static CardsGroup getOrCreateCollectionExceptionsGroup(
            ThemeCollection collection, List<CardElement> backingList) {
        CardsGroup existing = getCollectionExceptionsGroup(collection);
        if (existing != null && existing.getCardList() == backingList) {
            return existing;
        }
        CardsGroup fresh = new CardsGroup("Cards not to add", backingList);
        registerCollectionExceptionsGroup(collection, fresh);
        return fresh;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Missing-artwork registry
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Registers (or replaces) the missing-artwork set for {@code group}.
     * Called by {@code RealMainController} after computing which cards in a Collection
     * are missing at least one of their alternate artworks.
     */
    public static void setMissingArtworkSetForGroup(CardsGroup group, Set<String> artworkIdentifiers) {
        if (group != null) {
            MISSING_ARTWORK_SETS.put(group, artworkIdentifiers);
        }
    }

    /**
     * Marks a card identifier as missing (or present) in the legacy global set.
     * Prefer per-group missing sets via {@link #setMissingArtworkSetForGroup}.
     */
    public static void markArchetypeMissing(String cardIdentifier, boolean missing) {
        if (cardIdentifier == null) {
            return;
        }
        if (missing) {
            LEGACY_GLOBAL_MISSING_SET.add(cardIdentifier);
        } else {
            LEGACY_GLOBAL_MISSING_SET.remove(cardIdentifier);
        }
    }

    /**
     * Clears all entries from the legacy global missing set.
     */
    public static void clearArchetypeMissingSet() {
        LEGACY_GLOBAL_MISSING_SET.clear();
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Middle-pane filter
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Sets (or clears) the active filter for the middle pane.
     * Pass {@code null} to remove all filtering and restore the full card lists.
     * The change is applied immediately to every live GridView via their FilteredList.
     *
     * @param predicate a predicate on {@link Card}, or {@code null} to remove filtering
     */
    public static void setMiddleFilter(Predicate<Card> predicate) {
        activeMiddleFilter = predicate;
        Platform.runLater(CardGroupRegistry::applyFilterToAllGroups);
    }

    /**
     * Registers (or clears) a {@link CardElement}-level filter for the middle pane.
     *
     * <p>This predicate is ANDed with the card-level {@link #activeMiddleFilter} inside
     * {@link #buildCombinedPredicate}, allowing per-copy fields (e.g. {@code customTags})
     * to be tested on individual elements rather than on the shared {@link Card} object.
     *
     * @param predicate a predicate on {@link CardElement}, or {@code null} to remove the filter
     */
    public static void setMiddleElementFilter(Predicate<CardElement> predicate) {
        activeMiddleElementFilter = predicate;
        Platform.runLater(CardGroupRegistry::applyFilterToAllGroups);
    }

    /**
     * Pushes the current {@link #activeMiddleFilter} to every live {@link FilteredList} and
     * recalculates each GridView's preferred height accordingly.
     */
    public static void applyFilterToAllGroups() {
        // Snapshot to avoid ConcurrentModificationException on WeakHashMap iteration.
        List<Map.Entry<CardsGroup, WeakReference<FilteredList<CardElement>>>> snapshot =
                new ArrayList<>(GROUP_FILTERED_LISTS.entrySet());

        for (Map.Entry<CardsGroup, WeakReference<FilteredList<CardElement>>> entry : snapshot) {
            CardsGroup group = entry.getKey();
            FilteredList<CardElement> filteredList = entry.getValue().get();
            if (filteredList == null) {
                GROUP_FILTERED_LISTS.remove(group);
                continue;
            }

            GridViewDetachment detachment = detachGridViewForGroup(group);
            filteredList.setPredicate(buildCombinedPredicate(activeMiddleFilter));
            reattachGridViewForGroup(detachment);

            // Recompute height using the post-filter count.
            WeakReference<GridView<CardElement>> gridRef = GROUP_GRID_VIEWS.get(group);
            GridView<CardElement> grid = gridRef != null ? gridRef.get() : null;
            adjustGridViewHeightStatic(grid, filteredList.size());
        }
    }

    /**
     * Builds a combined {@link Predicate} for the middle-pane {@link FilteredList} of a
     * cards group.
     *
     * <p>The predicate ANDs two independent concerns:
     * <ol>
     *   <li>The active middle-pane card filter (may be {@code null} = pass all).</li>
     *   <li>When "Hide owned cards" is active in the OuicheList, {@link CardElement}s
     *       whose {@link CardElement#getOwnershipStatus()} is {@code OWNED} are excluded so
     *       they occupy zero space in the {@link GridView} — not just rendered invisible.</li>
     * </ol>
     *
     * @param middleFilter the currently active card filter, or {@code null} for none
     * @return a predicate to pass to {@link FilteredList#setPredicate}, or {@code null}
     * when neither filter is active (show everything)
     */
    public static Predicate<CardElement> buildCombinedPredicate(Predicate<Card> middleFilter) {
        boolean hideOwned = OuicheListController.isHideOwnedCardsEnabled();

        if (!hideOwned && middleFilter == null && activeMiddleElementFilter == null) {
            return null; // fastest path — no filtering at all
        }

        final Predicate<Card> capturedFilter = middleFilter;
        final Predicate<CardElement> capturedElementFilter = activeMiddleElementFilter;

        return cardElement -> {
            if (cardElement == null) {
                return false;
            }
            if (hideOwned && OwnershipStatus.OWNED.equals(cardElement.getOwnershipStatus())) {
                return false;
            }
            if (capturedFilter != null) {
                if (cardElement.getCard() == null || !capturedFilter.test(cardElement.getCard())) {
                    return false;
                }
            }
            if (capturedElementFilter != null) {
                return capturedElementFilter.test(cardElement);
            }
            return true;
        };
    }

    /**
     * Re-applies the combined predicate (hide-owned + active middle filter) to every live
     * {@link FilteredList} and recalculates each GridView's preferred height.
     *
     * <p>Called by {@link OuicheListController} after toggling the "Hide owned cards" flag
     * so that owned-card slots are removed or restored without rebuilding the whole tree.
     */
    public static void applyHideOwnedToAllGroups() {
        Platform.runLater(CardGroupRegistry::applyFilterToAllGroups);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Grid-view refresh
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Calls a forced refresh on every {@link GridView} currently registered in
     * {@link #GROUP_GRID_VIEWS}.  This propagates selection-state changes into nested
     * GridViews that a plain {@code TreeView.refresh()} call does not reach.
     *
     * <p>The refresh works by briefly swapping a grid's items for a fresh empty list and
     * back, which forces ControlsFX's {@code GridViewSkin} to recompute. A previous version
     * of this method used {@code null} as the temporary value instead. That triggers a
     * ControlsFX cell-layout path ({@code GridRowSkin.updateCells()}) that calls
     * {@code gridView.getItems().size()} with no null check, once the deferred JavaFX layout
     * pulse following {@code setItems(null)} runs. Because that call happens on the layout
     * pulse rather than synchronously inside {@code setItems()}, it falls outside the dynamic
     * scope of any try/catch wrapped directly around the {@code setItems(null)} call here —
     * the resulting {@link NullPointerException} cannot be caught at this call site no matter
     * how it is wrapped. Using an empty {@code ObservableList} instead of {@code null} avoids
     * the unguarded path entirely: {@code getItems()} is never null, so the later layout pulse
     * always has a safe, zero-size list to read. Each grid is still refreshed in isolation as
     * defense in depth: a failure on one grid is logged and does not affect any other, and the
     * restore step always runs even if the temporary-swap step failed.
     */
    public static void refreshAllGridViews() {
        refreshAllGridViews("refreshAllGridViews[untagged]");
    }

    /**
     * Same as {@link #refreshAllGridViews()}, but {@code callerTag} is threaded through every
     * log line this sweep produces (queue delay, per-grid timing, and the final summary), so a
     * slow sweep in the logs is traceable straight back to the call site that scheduled it
     * instead of requiring manual code archaeology to work out which of several
     * {@code Platform.runLater}-deferred callers was responsible. Prefer this overload at every
     * call site; the no-arg version exists only so nothing silently goes untagged.
     *
     * @param callerTag short, log-friendly label identifying the call site (e.g.
     *                  {@code "refreshAllGridViews[decksTreeRefresher]"})
     */
    public static void refreshAllGridViews(String callerTag) {
        // Unit 10 diagnostic instrumentation (camera-scanner real-world tuning pass): this method
        // is the lead suspect for the multi-second post-add lag reported against the scanner,
        // since it forces every currently-registered GridView across the whole session to fully
        // recompute, and its own Platform.runLater dispatch means none of the existing [PERF]
        // timers around the add pipeline ever measure it. These logs are temporary — remove once
        // the bottleneck is confirmed and a scoped fix replaces this whole-registry sweep.
        int registeredGroupCount = GROUP_GRID_VIEWS.size();
        long scheduledAtNanos = System.nanoTime();
        Platform.runLater(() -> {
            long queueDelayMillis = (System.nanoTime() - scheduledAtNanos) / 1_000_000;
            long sweepStartNanos = Utils.PerfLog.start();
            int liveGridCount = 0;
            for (WeakReference<GridView<CardElement>> gridRef : GROUP_GRID_VIEWS.values()) {
                GridView<CardElement> grid = gridRef.get();
                if (grid == null) {
                    continue;
                }
                liveGridCount++;
                refreshOneGridView(grid, callerTag);
            }
            logger.info("[PERF] {}: queued {} ms before running; swept {} live of {} "
                            + "registered grids",
                    callerTag, queueDelayMillis, liveGridCount, registeredGroupCount);
            Utils.PerfLog.stage(logger, callerTag + ": full sweep", sweepStartNanos);
        });
    }

    /**
     * Refreshes only the live {@link GridView}s registered for {@code affectedOwners} — the
     * {@link Deck} sections ({@link DeckSectionOwner}) and/or {@link ThemeCollection}s whose
     * detailed-OuicheList slot was just filled by {@link OuicheList#onOwnedCardAdded} — instead
     * of every grid in {@link #GROUP_GRID_VIEWS}. Scoped counterpart to
     * {@link #refreshAllGridViews()}, called from {@link OuicheListController} when the affected
     * set is non-empty and no collection/deck's tree membership changed.
     *
     * <p>Resolution uses the existing {@link #getDeckSectionGroup(Deck, String)} /
     * {@link #getCollectionCardsGroup(ThemeCollection)} lookups, which are read-only and never
     * create a group, so resolving an owner with nothing currently rendered for it costs nothing
     * beyond the map lookup. No-ops when {@code affectedOwners} is {@code null} or empty (the
     * common case: most newly-scanned cards aren't needed by any deck or collection).
     *
     * @param affectedOwners the owner keys collected by
     *                       {@link #notifyOuicheListOfGroupAdditions}'s My-Collection branch
     */
    static void refreshGridViewsForAffectedGroups(Set<Object> affectedOwners) {
        if (affectedOwners == null || affectedOwners.isEmpty()) {
            return;
        }

        Set<CardsGroup> affectedGroups = new LinkedHashSet<>();
        for (Object owner : affectedOwners) {
            CardsGroup group = resolveOwnerToGroup(owner);
            if (group != null) {
                affectedGroups.add(group);
            }
        }
        scheduleGroupsSweep(affectedGroups, "refreshGridViewsForAffectedGroups");
    }

    /**
     * Refreshes only the live {@link GridView}s registered for {@code groups} directly, with
     * no owner-key resolution step. Scoped counterpart to {@link #refreshAllGridViews()} for
     * callers that already know exactly which {@link CardsGroup}s need refreshing.
     *
     * <p><b>Step 5 note (reactive-selection-highlight plan):</b> this method's original and
     * only caller — the MIDDLE-pane selection-change listener in {@code RealMainController},
     * which used it to refresh just the group(s) whose selection highlight changed — was
     * removed in Step 3 once Step 2's per-cell {@link SelectionHighlightRegistry} binding made
     * that sweep redundant. It currently has no callers anywhere in the codebase. Retained
     * (rather than deleted) as a documented, deliberate fallback: a scoped, non-selection sweep
     * for any future caller that knows exactly which groups need refreshing without wanting to
     * pay for {@link #refreshAllGridViews()}'s whole-registry cost.
     *
     * <p>No-ops when {@code groups} is {@code null} or empty.
     *
     * @param groups the groups whose live grids should be refreshed
     */
    public static void refreshGridViewsForGroups(Set<CardsGroup> groups) {
        scheduleGroupsSweep(groups, "refreshGridViewsForGroups");
    }

    /**
     * Shared scoped-sweep body for {@link #refreshGridViewsForAffectedGroups(Set)} and
     * {@link #refreshGridViewsForGroups(Set)}: refreshes the live grid for each of
     * {@code groups} via {@link #refreshOneGridView}, deferred through
     * {@link Platform#runLater} the same way {@link #refreshAllGridViews()} is. No-ops when
     * {@code groups} is {@code null} or empty.
     *
     * @param groups    the groups whose live grids should be refreshed
     * @param logPrefix identifies the calling sweep in the info/warning/perf logs (e.g.
     *                  {@code "refreshGridViewsForGroups"})
     */
    private static void scheduleGroupsSweep(Set<CardsGroup> groups, String logPrefix) {
        if (groups == null || groups.isEmpty()) {
            return;
        }

        long scheduledAtNanos = System.nanoTime();
        Platform.runLater(() -> {
            long queueDelayMillis = (System.nanoTime() - scheduledAtNanos) / 1_000_000;
            long sweepStartNanos = Utils.PerfLog.start();
            int liveGridCount = 0;
            for (CardsGroup group : groups) {
                WeakReference<GridView<CardElement>> gridRef = GROUP_GRID_VIEWS.get(group);
                GridView<CardElement> grid = gridRef == null ? null : gridRef.get();
                if (grid == null) {
                    continue;
                }
                liveGridCount++;
                refreshOneGridView(grid, logPrefix);
            }
            logger.info("[PERF] {}: queued {} ms before running; refreshed {} live of {} groups",
                    logPrefix, queueDelayMillis, liveGridCount, groups.size());
            Utils.PerfLog.stage(logger, logPrefix + ": scoped sweep", sweepStartNanos);
        });
    }

    /**
     * Resolves a single {@code affectedOwners} entry (see {@link #ownerKeyForSlotFill}) to its
     * registered {@link CardsGroup}.
     */
    private static CardsGroup resolveOwnerToGroup(Object owner) {
        if (owner instanceof ThemeCollection collection) {
            return getCollectionCardsGroup(collection);
        }
        if (owner instanceof DeckSectionOwner deckSectionOwner) {
            return getDeckSectionGroup(deckSectionOwner.deck(), deckSectionOwner.section());
        }
        return null;
    }

    /**
     * Re-filters {@code group}'s {@link FilteredList} when it no longer matches the group's card
     * list. That list is kept from one rebuild of the row to the next and only follows changes
     * made through {@link #observableListFor}: a card written straight into the model list is
     * never notified to it, and stays off screen.
     *
     * @param group the group about to be shown
     */
    public static void repairStaleFilteredList(CardsGroup group) {
        WeakReference<FilteredList<CardElement>> filteredListReference = GROUP_FILTERED_LISTS.get(group);
        FilteredList<CardElement> filteredList =
                filteredListReference == null ? null : filteredListReference.get();
        if (filteredList == null || matchesCardList(filteredList, group.getCardList())) {
            return;
        }
        logger.warn("Displayed cards of group '{}' were out of date ({} shown, {} in the list): "
                        + "the list was changed without going through observableListFor",
                group.getName(), filteredList.size(), group.getCardList().size());
        GridViewDetachment detachment = detachGridViewForGroup(group);
        // The first call forces a re-filter even when the real predicate is already set.
        filteredList.setPredicate(element -> true);
        filteredList.setPredicate(buildCombinedPredicate(activeMiddleFilter));
        if (detachment != null) {
            detachment.gridView.setItems(filteredList);
        }
        resyncGridViewHeightForGroup(group);
    }

    private static boolean matchesCardList(FilteredList<CardElement> filteredList, List<CardElement> cardList) {
        Predicate<? super CardElement> predicate = filteredList.getPredicate();
        int shownCount = 0;
        for (CardElement element : cardList) {
            if (predicate != null && !predicate.test(element)) {
                continue;
            }
            if (shownCount >= filteredList.size()
                    || filteredList.getSourceIndex(shownCount) >= cardList.size()
                    || filteredList.get(shownCount) != element) {
                return false;
            }
            shownCount++;
        }
        return shownCount == filteredList.size();
    }

    /**
     * Detaches {@code group}'s live {@link GridView} (if any) from its {@link FilteredList} by
     * swapping in a fresh empty list, so it stops reacting to an about-to-happen change that
     * could shrink the list while its cells are still attached.
     *
     * <p>That shrink-while-attached situation is what triggers a ControlsFX {@code GridCell}
     * defect (still open upstream as of 11.2.1 — see controlsfx issues #1065 and #1070): a
     * {@code GridCell}'s index-invalidation listener reads {@code gridView.getItems().get(index)}
     * with no bounds check, and {@code GridRowSkin} does not reconcile cell indices against a
     * newly-shrunk list before that listener fires. The result is an uncaught
     * {@link IndexOutOfBoundsException} on the JavaFX Application Thread that aborts ControlsFX's
     * cell-recycling pass partway through, leaving most cards in the group's grid rendered blank
     * even though the underlying model list is completely unaffected.
     *
     * <p>Callers that are about to perform a change which could shrink a group's rendered card
     * count — a structural mutation of its {@link ObservableList} (see
     * {@link CardGroupObservableList}) or a predicate re-push in {@link #applyFilterToAllGroups}
     * — should call this first, make the change, then call {@link #reattachGridViewForGroup}
     * with the returned value once the change has fully settled.
     *
     * <p>Uses an empty {@link ObservableList} rather than {@code null} as the temporary
     * placeholder — see {@link #refreshAllGridViews()}'s note on why {@code setItems(null)}
     * triggers its own, uncatchable {@link NullPointerException} on a later layout pulse.
     *
     * @return a handle to reattach with, or {@code null} if {@code group} has no live GridView
     * currently bound to its FilteredList (nothing to detach)
     */
    static GridViewDetachment detachGridViewForGroup(CardsGroup group) {
        if (group == null) {
            return null;
        }
        WeakReference<GridView<CardElement>> gridViewReference = GROUP_GRID_VIEWS.get(group);
        GridView<CardElement> liveGridView = gridViewReference == null ? null : gridViewReference.get();
        WeakReference<FilteredList<CardElement>> filteredListReference = GROUP_FILTERED_LISTS.get(group);
        FilteredList<CardElement> liveFilteredList = filteredListReference == null
                ? null : filteredListReference.get();

        if (liveGridView == null || liveFilteredList == null || liveGridView.getItems() != liveFilteredList) {
            return null;
        }

        try {
            liveGridView.setItems(FXCollections.observableArrayList());
        } catch (Exception exception) {
            logger.warn("detachGridViewForGroup: temporary empty-items swap failed for group '{}'",
                    group.getName(), exception);
            return null;
        }
        return new GridViewDetachment(liveGridView, liveFilteredList);
    }

    /**
     * Reattaches a {@link GridView} previously detached by {@link #detachGridViewForGroup},
     * deferred to the next JavaFX pulse via {@link Platform#runLater} so that whatever change
     * prompted the detach has fully propagated through the group's {@link FilteredList} first —
     * reattaching any earlier would just reintroduce the live-incremental-update race being
     * worked around. One clean {@code setItems()} call against an already-settled list makes
     * ControlsFX rebuild every row and cell from scratch, instead of processing the change as a
     * live incremental update, which is the code path where the {@code GridCell} defect lives.
     *
     * <p>Also resyncs the GridView's own preferred height to the (already up to date)
     * {@code FilteredList} size it's being reattached to — see {@link
     * #resyncGridViewHeightForGroup} for why that resync can no longer be assumed to happen as a
     * side effect of something else.
     *
     * <p>No-ops silently when {@code detachment} is {@code null} (nothing was detached) or the
     * JavaFX toolkit isn't running, e.g. in this project's own unit tests.
     */
    static void reattachGridViewForGroup(GridViewDetachment detachment) {
        if (detachment == null) {
            return;
        }
        try {
            Platform.runLater(() -> {
                detachment.gridView.setItems(detachment.filteredList);
                View.GridViewSizer.adjustGridViewHeight(detachment.gridView, detachment.filteredList.size());
            });
        } catch (IllegalStateException toolkitNotInitialized) {
            logger.debug("Skipped GridView reattachment — JavaFX toolkit not running",
                    toolkitNotInitialized);
        }
    }
    /**
     * Guards {@link #scheduleWidthTriggeredHeightResync()} so it schedules at most one sweep per
     * pulse, no matter how many {@code CardTreeCell} instances' width listeners fire in that
     * pulse.
     */
    private static volatile boolean widthTriggeredResyncScheduled = false;

    /**
     * Recomputes and applies the live GridView's preferred height for {@code group}, if one is
     * currently on screen. A no-op when no live GridView is registered for this group (e.g. it
     * isn't currently rendered, or was already recycled).
     *
     * <p>Deferred via {@link Platform#runLater}, for the same reason {@link
     * #reattachGridViewForGroup} is: called from inside {@link CardGroupObservableList#doAdd},
     * this runs before {@link javafx.collections.ModifiableObservableListBase} fires its change
     * notification, so the group's live {@link FilteredList} hasn't observed the mutation yet —
     * reading its size synchronously here would silently use the pre-mutation count. By the next
     * pulse, the notification has already fired and the FilteredList is accurate.
     *
     * <p>Prefers the group's live {@link FilteredList} size over its raw card-list size, matching
     * {@code CardTreeCell#adjustGridViewHeight}'s own preference — a middle-pane filter can be
     * hiding some of the group's cards, and the container should only claim height for what's
     * actually being displayed.
     *
     * <p><b>Why this needs to be called explicitly.</b> {@link View.GridViewSizer#adjustGridViewHeight}
     * used to only ever run as a side effect of {@code CardTreeCell#createCardsGroupCell}
     * rebuilding a group's row from scratch, which happened on every single edit. Now that both
     * My Collection's and Decks &amp; Collections' refresh paths skip that rebuild for a group
     * whose {@link CardsGroup} identity is unchanged (see {@code CardTreeCell#updateItem}'s
     * {@code lastRenderedGroup} check) — the GridView's own reactive binding to this group's
     * {@link ObservableList} already keeps its cell content in sync on its own, but nothing else
     * was left to keep the surrounding container's height in sync with the new item count. A
     * stale, too-tall container (after a shrink) leaves a visible gap at the end; a stale,
     * too-short one (after growth crosses a row-wrap boundary) clips or crowds the new row — and
     * either one shifts every sibling rendered after it in the same tree, which is why an edit in
     * one collection can make an unrelated neighboring one look broken too.
     *
     * @param group the group whose live GridView (if any) should be resized
     */
    static void resyncGridViewHeightForGroup(CardsGroup group) {
        if (group == null || !PENDING_HEIGHT_RESYNC.add(group)) {
            // Either nothing to resize, or a resync for this exact group is already queued for
            // the next pulse -- e.g. a burst of scanner adds landing on the same group within one
            // pulse. Reading the group's card list / FilteredList happens inside the deferred
            // callback below, not here, so the single call that does run still reflects every
            // mutation that happened before it fires, not just the one that first scheduled it.
            return;
        }
        try {
            Platform.runLater(() -> {
                PENDING_HEIGHT_RESYNC.remove(group);
                WeakReference<GridView<CardElement>> gridViewReference = GROUP_GRID_VIEWS.get(group);
                GridView<CardElement> liveGridView = gridViewReference == null ? null : gridViewReference.get();
                if (liveGridView == null) {
                    return;
                }
                WeakReference<FilteredList<CardElement>> filteredListReference =
                        GROUP_FILTERED_LISTS.get(group);
                FilteredList<CardElement> liveFilteredList = filteredListReference == null
                        ? null : filteredListReference.get();
                int numItems = liveFilteredList != null
                        ? liveFilteredList.size()
                        : (group.getCardList() == null ? 0 : group.getCardList().size());
                View.GridViewSizer.adjustGridViewHeight(liveGridView, numItems);
            });
        } catch (IllegalStateException toolkitNotInitialized) {
            PENDING_HEIGHT_RESYNC.remove(group);
            logger.debug("Skipped GridView height resync — JavaFX toolkit not running",
                    toolkitNotInitialized);
        }
    }

    /**
     * Recomputes every currently-live {@link GridView}'s preferred height in one pass, deferred
     * to the next JavaFX pulse and deduplicated within it.
     *
     * <p>{@code CardTreeCell} attaches a width-change listener per realized cell on two
     * properties shared by the whole tree — the zoom-level {@code cardWidthProperty} and the
     * tree's own {@code widthProperty()} — since either one changing can change how many columns
     * fit and therefore every currently-rendered group's row count. Previously each cell's
     * listener independently called {@link Platform#runLater} and recomputed just its own group,
     * so one shared-property change fired one {@code runLater} dispatch (plus its own
     * {@link #GROUP_GRID_VIEWS} / {@link #GROUP_FILTERED_LISTS} lookups) per currently-realized
     * cell. Since every live group needs revisiting anyway when the shared width actually
     * changes, doing it as one sweep over {@link #GROUP_GRID_VIEWS} — mirroring
     * {@link #refreshAllGridViews()}'s iteration, but calling the cheap
     * {@link View.GridViewSizer#adjustGridViewHeight} rather than that method's full
     * empty-list/restore teardown — replaces that per-cell fan-out with one dispatch and one pass
     * regardless of how many cells are currently realized.
     *
     * <p>Every {@code CardTreeCell} width listener should call this instead of recomputing its
     * own group directly.
     */
    public static void scheduleWidthTriggeredHeightResync() {
        if (widthTriggeredResyncScheduled) {
            return;
        }
        widthTriggeredResyncScheduled = true;
        try {
            Platform.runLater(() -> {
                widthTriggeredResyncScheduled = false;
                for (Map.Entry<CardsGroup, WeakReference<GridView<CardElement>>> entry
                        : GROUP_GRID_VIEWS.entrySet()) {
                    GridView<CardElement> grid = entry.getValue().get();
                    if (grid == null) {
                        continue;
                    }
                    CardsGroup group = entry.getKey();
                    WeakReference<FilteredList<CardElement>> filteredListReference =
                            GROUP_FILTERED_LISTS.get(group);
                    FilteredList<CardElement> filteredList = filteredListReference == null
                            ? null : filteredListReference.get();
                    int numItems = filteredList != null
                            ? filteredList.size()
                            : (group.getCardList() == null ? 0 : group.getCardList().size());
                    View.GridViewSizer.adjustGridViewHeight(grid, numItems);
                }
            });
        } catch (IllegalStateException toolkitNotInitialized) {
            widthTriggeredResyncScheduled = false;
            logger.debug("Skipped width-triggered GridView height resync — JavaFX toolkit not running",
                    toolkitNotInitialized);
        }
    }

    /**
     * Small holder pairing a detached {@link GridView} with the {@link FilteredList} it should
     * be reattached to. Returned by {@link #detachGridViewForGroup}, consumed by
     * {@link #reattachGridViewForGroup}.
     */
    static final class GridViewDetachment {
        private final GridView<CardElement> gridView;
        private final FilteredList<CardElement> filteredList;

        private GridViewDetachment(GridView<CardElement> gridView, FilteredList<CardElement> filteredList) {
            this.gridView = gridView;
            this.filteredList = filteredList;
        }
    }

    /**
     * Forces a single {@link GridView} to recompute by briefly swapping its items for a fresh
     * empty list and back — see this class's {@link #refreshAllGridViews()} note on why an
     * empty list is used instead of {@code null}. Shared by {@link #refreshAllGridViews()} and
     * {@link #refreshGridViewsForAffectedGroups}. A failure on this grid is logged and does not
     * prevent the caller's loop from continuing to the next grid.
     *
     * @param grid      the grid to refresh; must be non-{@code null} and still live
     * @param logPrefix identifies the calling sweep in the warning/perf logs (e.g.
     *                  {@code "refreshAllGridViews"})
     */
    private static void refreshOneGridView(GridView<CardElement> grid, String logPrefix) {
        long perGridStartNanos = Utils.PerfLog.start();
        ObservableList<CardElement> items = grid.getItems();
        try {
            grid.setItems(FXCollections.observableArrayList());
        } catch (Exception exception) {
            logger.warn("{}: temporary empty-items swap failed for a GridView; still restoring its items",
                    logPrefix, exception);
        }
        try {
            grid.setItems(items);
        } catch (Exception exception) {
            logger.warn("{}: restoring items failed for a GridView", logPrefix, exception);
        }
        long perGridElapsedMillis = (System.nanoTime() - perGridStartNanos) / 1_000_000;
        if (perGridElapsedMillis >= 50) {
            logger.info("[PERF] {}: one grid ({} items) took {} ms", logPrefix, items.size(), perGridElapsedMillis);
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Drop-insert helper
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Inserts {@code sourceElements} (or newly-created wrappers for {@code sourceCards})
     * into {@code targetGroup} at {@code insertionIndex}.
     *
     * <p>If {@code sourceElements} is non-null and non-empty each element is first removed
     * from its current group (MOVE semantics); otherwise new {@link CardElement} wrappers
     * are created from the provided cards (ADD semantics).</p>
     *
     * <p>Dirty marking and view refresh are the caller's responsibility.</p>
     *
     * @return the set of source groups that were modified by a MOVE operation
     */
    public static Set<CardsGroup> dropInsertIntoGroup(
            CardsGroup targetGroup,
            int insertionIndex,
            List<CardElement> sourceElements,
            List<Card> sourceCards) {
        return dropInsertIntoGroup(targetGroup, insertionIndex, sourceElements, sourceCards, null);
    }

    /**
     * Same as {@link #dropInsertIntoGroup(CardsGroup, int, List, List)}, but also exposes
     * the freshly-created {@link CardElement} wrappers from the ADD-semantics branch (in the
     * same order as {@code sourceCards}, skipping any {@code null} entries) to callers that
     * need to act on exactly those elements afterward — e.g. opening an edit popup for
     * whichever of them still lack a printCode. Insertion position within the target list
     * depends on where the drop landed (a specific card, an empty group, etc.), so the newly
     * added elements are not reliably at the tail of the list; passing them back directly
     * avoids callers having to guess.
     *
     * @param outNewlyAddedElements if non-{@code null}, the newly-created elements from the
     *                              ADD branch are appended to this list; unused for MOVE
     * @return the set of source groups that were modified by a MOVE operation
     */
    public static Set<CardsGroup> dropInsertIntoGroup(
            CardsGroup targetGroup,
            int insertionIndex,
            List<CardElement> sourceElements,
            List<Card> sourceCards,
            List<CardElement> outNewlyAddedElements) {

        Set<CardsGroup> modifiedSourceGroups = new LinkedHashSet<>();
        if (targetGroup == null) {
            return modifiedSourceGroups;
        }

        // ── Deck-compatibility split ───────────────────────────────────────────
        // If the target is a main/extra deck section, split the payload per card/element:
        // compatible ones are inserted at the requested position in targetGroup, incompatible
        // ones are redirected to the sibling section of the same Deck. Unlike a whole-batch
        // redirect decision, this keeps every card correct regardless of what else is in the
        // same drag/drop payload.
        String targetGroupName = targetGroup.getName();
        boolean targetIsMainOrExtra = Utils.DeckCompatibility.isMainDeckSection(targetGroupName)
                || Utils.DeckCompatibility.isExtraDeckSection(targetGroupName);

        List<CardElement> compatibleElements = sourceElements;
        List<CardElement> incompatibleElements = new ArrayList<>();
        List<Card> compatibleCards = sourceCards;
        List<Card> incompatibleCards = new ArrayList<>();

        if (targetIsMainOrExtra && sourceElements != null) {
            compatibleElements = new ArrayList<>();
            for (CardElement cardElement : sourceElements) {
                if (cardElement != null && cardElement.getCard() != null
                        && !Utils.DeckCompatibility.isCompatibleWith(cardElement.getCard(), targetGroupName)) {
                    incompatibleElements.add(cardElement);
                } else {
                    compatibleElements.add(cardElement);
                }
            }
        } else if (targetIsMainOrExtra && sourceCards != null) {
            compatibleCards = new ArrayList<>();
            for (Card card : sourceCards) {
                if (card != null
                        && !Utils.DeckCompatibility.isCompatibleWith(card, targetGroupName)) {
                    incompatibleCards.add(card);
                } else {
                    compatibleCards.add(card);
                }
            }
        }
        // ────────────────────────────────────────────────────────────────────────

        insertIntoGroupTrackingSources(targetGroup, insertionIndex, compatibleElements, compatibleCards,
                outNewlyAddedElements, modifiedSourceGroups);

        if (!incompatibleElements.isEmpty() || !incompatibleCards.isEmpty()) {
            Card sampleIncompatibleCard = !incompatibleElements.isEmpty()
                    ? incompatibleElements.get(0).getCard()
                    : incompatibleCards.get(0);
            String redirectSectionName =
                    Utils.DeckCompatibility.redirectSection(sampleIncompatibleCard, targetGroupName);
            Deck ownerDeck = findDeckOwnerForGroup(targetGroup);
            CardsGroup redirectGroup = null;
            if (redirectSectionName != null && ownerDeck != null) {
                String redirectKey = redirectSectionName.toLowerCase(Locale.ROOT)
                        .replace(" deck", "").trim();
                redirectGroup = getDeckSectionGroup(ownerDeck, redirectKey);
            }
            if (redirectGroup != null) {
                insertIntoGroupTrackingSources(redirectGroup, Integer.MAX_VALUE, incompatibleElements,
                        incompatibleCards, outNewlyAddedElements, modifiedSourceGroups);
            }
        }

        return modifiedSourceGroups;
    }

    /**
     * Inserts {@code element} into {@code targetList} at {@code position}, tolerating a {@code
     * targetList} that has shrunk out from under the caller's index bookkeeping between when
     * {@code position} was computed and when this call actually runs (observed in the wild as an
     * {@link IndexOutOfBoundsException} thrown from inside {@link #insertIntoGroupTrackingSources}'s
     * insertion loops -- see that method's Javadoc). Rather than letting that exception propagate
     * uncaught out of a drag-and-drop event handler -- which aborts the insertion loop partway and,
     * because MOVE semantics already removed the element from its source group before this call,
     * permanently drops the card from the model -- this re-clamps against a freshly read {@code
     * targetList.size()} and retries once, then falls back to a plain append (always in range) if
     * the retry still fails. The card is never silently lost; at worst it lands at the wrong index.
     */
    private static void safeInsert(ObservableList<CardElement> targetList, int position, CardElement element) {
        int freshlyClampedPosition = Math.max(0, Math.min(position, targetList.size()));
        try {
            targetList.add(freshlyClampedPosition, element);
            return;
        } catch (IndexOutOfBoundsException firstFailure) {
            logger.warn(
                    "safeInsert: add(index={}, size-at-computation={}) failed (list now size={}),"
                            + " retrying with a fresh clamp",
                    freshlyClampedPosition,
                    position,
                    targetList.size(),
                    firstFailure);
        }
        try {
            int reclampedPosition = Math.max(0, Math.min(freshlyClampedPosition, targetList.size()));
            targetList.add(reclampedPosition, element);
            return;
        } catch (IndexOutOfBoundsException secondFailure) {
            logger.warn(
                    "safeInsert: retry also failed (list now size={}), appending at the end instead"
                            + " so the card is not dropped",
                    targetList.size(),
                    secondFailure);
        }
        try {
            targetList.add(element);
        } catch (RuntimeException lastResortFailure) {
            logger.error(
                    "safeInsert: append-at-end fallback also failed -- card may be lost", lastResortFailure);
            throw lastResortFailure;
        }
    }

    private static boolean containsByIdentity(List<CardElement> elements, CardElement candidate) {
        for (CardElement element : elements) {
            if (element == candidate) {
                return true;
            }
        }
        return false;
    }

    /**
     * Inserts {@code elementsToInsert} (MOVE semantics) or {@code cardsToInsert} (ADD semantics,
     * mutually exclusive with {@code elementsToInsert}) into {@code group} at {@code
     * insertionIndex}, removing MOVE elements from their current groups first. Shared by both the
     * primary insertion and the sibling-section redirect in {@link #dropInsertIntoGroup}.
     */
    private static void insertIntoGroupTrackingSources(
            CardsGroup group,
            int insertionIndex,
            List<CardElement> elementsToInsert,
            List<Card> cardsToInsert,
            List<CardElement> outNewlyAddedElements,
            Set<CardsGroup> modifiedSourceGroups) {

        ObservableList<CardElement> targetList = observableListFor(group);
        int clampedIndex = Math.max(0, Math.min(insertionIndex, targetList.size()));

        // Tracks whether either branch below actually touched targetList, so the trailing
        // triggerHeightAdjustment(group) call can be skipped for a no-op invocation (e.g. a
        // deck-compatibility split in dropInsertIntoGroup where every element/card in this
        // particular call turned out to belong to the sibling redirect group instead — see
        // its "Deck-compatibility split" section). Beyond avoiding a wasted Platform.runLater
        // dispatch, this matters functionally: dropInsertIntoGroup relies on the target-list
        // mutation completing before this call, and calling it unconditionally here — even
        // when there is nothing to adjust for — meant that call could throw (e.g. in a
        // headless/no-FX-toolkit context) before dropInsertIntoGroup ever reached its
        // sibling-section redirect for the incompatible elements/cards, silently dropping them
        // instead of relocating them.
        boolean targetListMutated = false;

        if (elementsToInsert != null && !elementsToInsert.isEmpty()) {
            // Defensive: collapse the payload to distinct live objects (by reference --
            // CardElement uses identity equality) before processing the MOVE. The removal
            // loop below only removes each object from its source group once it actually
            // finds it there, so if the same live element ever appeared twice in this list
            // (e.g. an upstream selection/drag-payload bug), it would be removed from its
            // source exactly once but then inserted at the target twice -- the same object
            // occupying two slots, which look like a "cloned" card that shares selection
            // state because it really is the same instance.
            List<CardElement> distinctElementsToInsert = new ArrayList<>();
            Set<CardElement> seenElements = Collections.newSetFromMap(new IdentityHashMap<>());
            for (CardElement candidateElement : elementsToInsert) {
                if (seenElements.add(candidateElement)) {
                    distinctElementsToInsert.add(candidateElement);
                }
            }
            elementsToInsert = distinctElementsToInsert;

            // Elements of this very group that sit before the insertion point: once removed they
            // shift the requested index (computed against the list as it was at drop time) left.
            int removedBeforeInsertion = 0;
            for (int position = 0; position < clampedIndex; position++) {
                if (containsByIdentity(elementsToInsert, targetList.get(position))) {
                    removedBeforeInsertion++;
                }
            }

            // MOVE: remove elements from their current groups first.
            targetListMutated = true;
            for (CardElement cardElement : elementsToInsert) {
                for (Map.Entry<CardsGroup, ObservableList<CardElement>> registryEntry
                        : GROUP_OBSERVABLE_LISTS.entrySet()) {
                    if (registryEntry.getValue().remove(cardElement)) {
                        CardsGroup sourceGroup = registryEntry.getKey();
                        triggerHeightAdjustment(sourceGroup);
                        modifiedSourceGroups.add(sourceGroup);
                        break;
                    }
                }
            }
            // Re-position: removals from this group before the insertion point shifted the index.
            clampedIndex = Math.max(0, Math.min(clampedIndex - removedBeforeInsertion, targetList.size()));
            for (int elementIndex = 0; elementIndex < elementsToInsert.size(); elementIndex++) {
                int insertPosition = Math.min(clampedIndex + elementIndex, targetList.size());
                safeInsert(targetList, insertPosition, elementsToInsert.get(elementIndex));
            }
        } else if (cardsToInsert != null && !cardsToInsert.isEmpty()) {
            // ADD: create new CardElement wrappers.
            targetListMutated = true;
            List<CardElement> newlyAddedElements = new ArrayList<>();
            for (int cardIndex = 0; cardIndex < cardsToInsert.size(); cardIndex++) {
                Card card = cardsToInsert.get(cardIndex);
                if (card == null) {
                    continue;
                }
                int insertPosition = Math.min(clampedIndex + cardIndex, targetList.size());
                CardElement newElement = new CardElement(card);
                safeInsert(targetList, insertPosition, newElement);
                newlyAddedElements.add(newElement);
            }
            notifyOuicheListOfGroupAdditions(group, newlyAddedElements);
            if (outNewlyAddedElements != null) {
                outNewlyAddedElements.addAll(newlyAddedElements);
            }
        }

        if (targetListMutated) {
            triggerHeightAdjustment(group);
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // OuicheList incremental-update notification
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Notifies the OuicheList of cards just added to {@code targetGroup}, routing to the
     * correct {@link OuicheList} dispatch method based on what {@code targetGroup}
     * represents: a deck section ({@link #DECK_SECTION_GROUPS}), a collection's cardsList
     * ({@link #COLLECTION_CARDS_GROUPS}), or — if neither registry has a match — the owned
     * collection (My Collection tab).
     *
     * <p>Shared by every drop/paste/add path that inserts new {@link CardElement}s into a
     * {@link CardsGroup} via this registry, so the OuicheList always reflects manual
     * additions regardless of which UI gesture (gap-drop, cell-drop, context menu, paste)
     * performed the insertion. Each element's actual index within {@code targetGroup}'s
     * backing list at call time is used as its insertion position in the detailed
     * OuicheList's matching section, so ordering mirrors the live Decks and Collections
     * list rather than always appending.
     *
     * @param targetGroup   the group new elements were added to
     * @param addedElements the newly-created {@link CardElement}s (not pre-existing moves)
     */
    public static void notifyOuicheListOfGroupAdditions(
            CardsGroup targetGroup, List<CardElement> addedElements) {
        if (targetGroup == null || addedElements == null || addedElements.isEmpty()
                || !OuicheList.isGenerated()) {
            return;
        }

        // Resolve the owning Deck/ThemeCollection via findOwnerForGroup(), which compares
        // the *backing* List<CardElement> identity (deck.getMainDeck(), etc. — never
        // recreated for the lifetime of the model object) rather than the CardsGroup wrapper
        // reference. The wrapper is recreated on every Decks & Collections tree rebuild
        // (triggered by markDirtyAndRefreshForGroup after every drop/paste/add), so a
        // targetGroup captured by an in-flight gesture can be a stale wrapper around the
        // correct, still-live backing list.
        List<CardElement> backingList = targetGroup.getCardList();
        Object owner = findOwnerForGroup(targetGroup);

        if (owner instanceof Deck deck) {
            String sectionKey = deckSectionKeyForBackingList(deck, backingList);
            if (sectionKey != null) {
                String collectionName = findCollectionNameOwningDeck(deck);
                for (CardElement addedElement : addedElements) {
                    try {
                        int insertionIndex = backingList.indexOf(addedElement);
                        if (insertionIndex < 0) {
                            insertionIndex = Integer.MAX_VALUE;
                        }
                        OuicheList.onDeckCardAdded(
                                addedElement, deck.getName(), sectionKey, collectionName, insertionIndex);
                    } catch (Throwable throwable) {
                        logger.error("OuicheList update failed after adding to deck '{}' section '{}'",
                                deck.getName(), sectionKey, throwable);
                    }
                }
                UserInterfaceFunctions.refreshOuicheListViewAfterEdit();
                return;
            }
        } else if (owner instanceof ThemeCollection collection
                && backingList != null && backingList == collection.getCardsList()) {
            for (CardElement addedElement : addedElements) {
                try {
                    int insertionIndex = backingList.indexOf(addedElement);
                    if (insertionIndex < 0) {
                        insertionIndex = Integer.MAX_VALUE;
                    }
                    OuicheList.onDeckCardAdded(addedElement, null, null, collection.getName(), insertionIndex);
                } catch (Throwable throwable) {
                    logger.error("OuicheList update failed after adding to collection '{}'",
                            collection.getName(), throwable);
                }
            }
            UserInterfaceFunctions.refreshOuicheListViewAfterEdit();
            return;
        }

        // Otherwise (a My Collection group, or a non-cardsList collection section):
        // treat as an owned-card addition. Each fill reports which Deck section or
        // ThemeCollection it actually touched (or null, the common case, when the new card
        // isn't needed by any deck/collection), so only those groups' grids get refreshed
        // instead of every live grid in the session.
        long onOwnedCardAddedStartNanos = Utils.PerfLog.start();
        Set<Object> affectedOwners = new LinkedHashSet<>();
        for (CardElement addedElement : addedElements) {
            try {
                OuicheList.OuicheListSlotFill fill = OuicheList.onOwnedCardAdded(addedElement);
                Object ownerKey = ownerKeyForSlotFill(fill);
                if (ownerKey != null) {
                    affectedOwners.add(ownerKey);
                }
            } catch (Throwable throwable) {
                logger.error("OuicheList update failed after adding to owned collection group", throwable);
            }
        }
        Utils.PerfLog.stage(logger, "notifyOuicheListOfGroupAdditions: OuicheList.onOwnedCardAdded loop",
                onOwnedCardAddedStartNanos);

        long refreshOuicheListDispatchStartNanos = Utils.PerfLog.start();
        UserInterfaceFunctions.refreshOuicheListViewForAffectedGroups(affectedOwners);
        Utils.PerfLog.stage(logger,
                "notifyOuicheListOfGroupAdditions: refreshOuicheListViewForAffectedGroups dispatch",
                refreshOuicheListDispatchStartNanos);
    }

    /**
     * Identifies the {@link Deck} section (wrapped in {@link DeckSectionOwner}) or
     * {@link ThemeCollection} that a single {@link OuicheList.OuicheListSlotFill} touched, for
     * collecting into the {@code affectedOwners} set passed to
     * {@link UserInterfaceFunctions#refreshOuicheListViewForAffectedGroups}.
     *
     * @param fill the result of an {@link OuicheList#onOwnedCardAdded} call
     * @return the owner key, or {@code null} if {@code fill} is {@code null} (nothing was
     * filled — the common case for a scan session) or carries neither a collection nor
     * a deck (should not happen in practice, but guarded defensively)
     */
    private static Object ownerKeyForSlotFill(OuicheList.OuicheListSlotFill fill) {
        if (fill == null) {
            return null;
        }
        if (fill.collection != null) {
            return fill.collection;
        }
        if (fill.deck != null) {
            return new DeckSectionOwner(fill.deck, fill.deckSection);
        }
        return null;
    }

    /**
     * Identifies a single {@link Deck} section (main/extra/side) as an entry in the
     * {@code affectedOwners} set built by {@link #notifyOuicheListOfGroupAdditions}. A bare
     * {@link Deck} cannot be used by itself since each deck has three independently-registered
     * {@link CardsGroup}s (one per section) in {@link #DECK_SECTION_GROUPS}.
     */
    /**
     * @return the owner keys that {@link #refreshGridViewsForAffectedGroups} expects for these sections
     */
    static Set<Object> ownerKeys(List<OuicheList.ChangedSection> sections) {
        Set<Object> owners = new LinkedHashSet<>();
        for (OuicheList.ChangedSection section : sections) {
            owners.add(section.owner() instanceof Deck deck
                    ? new DeckSectionOwner(deck, section.part())
                    : section.owner());
        }
        return owners;
    }

    private record DeckSectionOwner(Deck deck, String section) {
    }

    /**
     * Notifies the OuicheList of cards just removed from {@code sourceGroup} as the
     * "remove" half of a cross-group MOVE gesture. Routing is symmetric to
     * {@link #notifyOuicheListOfGroupAdditions}: deck-section groups dispatch to
     * {@link OuicheList#onDeckCardRemoved}, collection-cardsList groups dispatch to
     * {@link OuicheList#onDeckCardRemoved} with {@code deckName=null}, and unrecognised
     * groups (My Collection) dispatch to {@link OuicheList#onOwnedCardRemoved}.
     *
     * <p>Only call this for cross-group moves ({@code sourceGroup != targetGroup}). For
     * intra-group reorders (pure position changes within a single group), use
     * {@link #notifyOuicheListOfGroupReorder} instead.</p>
     *
     * @param sourceGroup     the group the elements were moved out of
     * @param removedElements the {@link CardElement}s that were removed
     * @param originalIndices each removed element's index within {@code sourceGroup}
     *                        immediately before the removal, or {@code null}/missing entries
     *                        when unknown. Disambiguates which detailed-OuicheList slot to
     *                        touch when duplicates are present; see
     *                        {@link OuicheList#onDeckCardRemoved}.
     */
    public static void notifyOuicheListOfGroupRemovals(
            CardsGroup sourceGroup, List<CardElement> removedElements,
            Map<CardElement, Integer> originalIndices) {
        if (sourceGroup == null || removedElements == null || removedElements.isEmpty()
                || !OuicheList.isGenerated()) {
            return;
        }

        List<CardElement> backingList = sourceGroup.getCardList();
        Object owner = findOwnerForGroup(sourceGroup);

        if (owner instanceof Deck deck) {
            String sectionKey = deckSectionKeyForBackingList(deck, backingList);
            if (sectionKey != null) {
                String collectionName = findCollectionNameOwningDeck(deck);
                for (CardElement removedElement : removedElements) {
                    try {
                        int sourceIndex = sourceIndexOf(originalIndices, removedElement);
                        OuicheList.onDeckCardRemoved(
                                removedElement, deck.getName(), sectionKey, collectionName, sourceIndex);
                    } catch (Throwable throwable) {
                        logger.error("OuicheList update failed after removing from deck '{}' section '{}'",
                                deck.getName(), sectionKey, throwable);
                    }
                }
                UserInterfaceFunctions.refreshOuicheListViewAfterEdit();
                return;
            }
        } else if (owner instanceof ThemeCollection collection
                && backingList != null && backingList == collection.getCardsList()) {
            for (CardElement removedElement : removedElements) {
                try {
                    int sourceIndex = sourceIndexOf(originalIndices, removedElement);
                    OuicheList.onDeckCardRemoved(removedElement, null, null, collection.getName(), sourceIndex);
                } catch (Throwable throwable) {
                    logger.error("OuicheList update failed after removing from collection '{}'",
                            collection.getName(), throwable);
                }
            }
            UserInterfaceFunctions.refreshOuicheListViewAfterEdit();
            return;
        }

        // Otherwise (a My Collection group): treat as an owned-card removal.
        for (CardElement removedElement : removedElements) {
            try {
                OuicheList.onOwnedCardRemoved(removedElement);
            } catch (Throwable throwable) {
                logger.error("OuicheList update failed after removing from owned collection group",
                        throwable);
            }
        }
        UserInterfaceFunctions.refreshOuicheListViewAfterEdit();
    }

    /**
     * Notifies the OuicheList of cards repositioned within {@code group} (an intra-group
     * reorder — no card left or entered the group, only display order changed).
     *
     * <p>Routing mirrors {@link #notifyOuicheListOfGroupAdditions}: deck-section groups and
     * collection-cardsList groups dispatch to {@link OuicheList#onDeckCardMoved}, which
     * relocates the matching slot within the detailed OuicheList's corresponding section to
     * the element's new index, preserving that slot's ownership status untouched. Unrecognised
     * groups (My Collection) are a no-op — the OuicheList has no position-sensitive
     * representation of the owned-card pool.
     *
     * <p>Only call this for pure intra-group reorders ({@code sourceGroup == targetGroup} for
     * every moved element). Cross-group moves must go through
     * {@link #notifyOuicheListOfGroupRemovals} + {@link #notifyOuicheListOfGroupAdditions}
     * instead.
     *
     * @param group           the group elements were repositioned within
     * @param movedElements   the {@link CardElement}s that were repositioned
     * @param originalIndices each moved element's index within {@code group} immediately
     *                        before the reorder, or {@code null}/missing entries when
     *                        unknown. Disambiguates which detailed-OuicheList slot to touch
     *                        (and, when it's a MISSING slot displacing a same-card duplicate
     *                        that's OWNED/OWNED_SUBSTANDARD, swaps their statuses) when
     *                        duplicates are present; see {@link OuicheList#onDeckCardMoved}.
     */
    public static void notifyOuicheListOfGroupReorder(
            CardsGroup group, List<CardElement> movedElements, Map<CardElement, Integer> originalIndices) {
        if (group == null || movedElements == null || movedElements.isEmpty()
                || !OuicheList.isGenerated()) {
            return;
        }

        List<CardElement> backingList = group.getCardList();
        Object owner = findOwnerForGroup(group);

        if (owner instanceof Deck deck) {
            String sectionKey = deckSectionKeyForBackingList(deck, backingList);
            if (sectionKey != null) {
                String collectionName = findCollectionNameOwningDeck(deck);
                for (CardElement movedElement : movedElements) {
                    try {
                        int newIndex = backingList.indexOf(movedElement);
                        if (newIndex < 0) {
                            continue;
                        }
                        int sourceIndex = sourceIndexOf(originalIndices, movedElement);
                        OuicheList.onDeckCardMoved(
                                movedElement, deck.getName(), sectionKey, collectionName, newIndex, sourceIndex);
                    } catch (Throwable throwable) {
                        logger.error("OuicheList update failed after reordering deck '{}' section '{}'",
                                deck.getName(), sectionKey, throwable);
                    }
                }
                UserInterfaceFunctions.refreshOuicheListViewAfterEdit();
            }
            return;
        } else if (owner instanceof ThemeCollection collection
                && backingList != null && backingList == collection.getCardsList()) {
            for (CardElement movedElement : movedElements) {
                try {
                    int newIndex = backingList.indexOf(movedElement);
                    if (newIndex < 0) {
                        continue;
                    }
                    int sourceIndex = sourceIndexOf(originalIndices, movedElement);
                    OuicheList.onDeckCardMoved(
                            movedElement, null, null, collection.getName(), newIndex, sourceIndex);
                } catch (Throwable throwable) {
                    logger.error("OuicheList update failed after reordering collection '{}'",
                            collection.getName(), throwable);
                }
            }
            UserInterfaceFunctions.refreshOuicheListViewAfterEdit();
            return;
        }

        // Otherwise (a My Collection group): the OuicheList has no position-sensitive
        // representation of the owned-card pool, so there is nothing to update.
    }

    /**
     * Returns {@code originalIndices.get(element)}, or {@code -1} ("unknown") when
     * {@code originalIndices} is {@code null} or has no entry for {@code element}.
     */
    private static int sourceIndexOf(Map<CardElement, Integer> originalIndices, CardElement element) {
        if (originalIndices == null) {
            return -1;
        }
        Integer sourceIndex = originalIndices.get(element);
        return sourceIndex != null ? sourceIndex : -1;
    }

    /**
     * Captures, for each element in {@code elements}, its current index within whichever
     * registered {@link CardsGroup} it currently belongs to (via {@link #findGroupForCardElement}).
     * Must be called before any of {@code elements} are moved/removed — the returned indices
     * describe the pre-move layout, which is what {@link OuicheList#onDeckCardMoved} and
     * {@link OuicheList#onDeckCardRemoved} need to disambiguate duplicate slots.
     *
     * @param elements the elements about to be moved or removed
     * @return an identity-keyed map from element to its pre-move index in its origin group;
     *         elements whose origin group can't be found are simply absent from the map
     */
    public static Map<CardElement, Integer> captureOriginalIndices(List<CardElement> elements) {
        Map<CardElement, Integer> originalIndices = new IdentityHashMap<>();
        if (elements == null) {
            return originalIndices;
        }
        for (CardElement element : elements) {
            CardsGroup originGroup = findGroupForCardElement(element);
            if (originGroup == null) {
                continue;
            }
            List<CardElement> originList = observableListFor(originGroup);
            int index = originList != null ? originList.indexOf(element) : -1;
            if (index >= 0) {
                originalIndices.put(element, index);
            }
        }
        return originalIndices;
    }

    /**
     * Returns {@code "main"}, {@code "extra"}, or {@code "side"} when {@code backingList}
     * is the same object (by reference) as the corresponding section list of {@code deck},
     * or {@code null} if it matches none of them.
     */
    private static String deckSectionKeyForBackingList(Deck deck, List<CardElement> backingList) {
        if (deck == null || backingList == null) {
            return null;
        }
        if (backingList == deck.getMainDeck()) {
            return "main";
        }
        if (backingList == deck.getExtraDeck()) {
            return "extra";
        }
        if (backingList == deck.getSideDeck()) {
            return "side";
        }
        return null;
    }

    /**
     * Finds the name of the {@link ThemeCollection} that owns {@code deck} via
     * {@link ThemeCollection#getLinkedDecks()}, or {@code null} for a standalone deck.
     */
    private static String findCollectionNameOwningDeck(Deck deck) {
        if (deck == null) {
            return null;
        }
        for (ThemeCollection collection : COLLECTION_CARDS_GROUPS.keySet()) {
            if (collection == null || collection.getLinkedDecks() == null) {
                continue;
            }
            for (List<Deck> unit : collection.getLinkedDecks()) {
                if (unit == null) {
                    continue;
                }
                for (Deck linkedDeck : unit) {
                    if (linkedDeck == deck) {
                        return collection.getName();
                    }
                }
            }
        }
        return null;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Registry search helpers
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Finds the {@link CardsGroup} whose observable list contains {@code targetElement},
     * by searching the live {@link #GROUP_OBSERVABLE_LISTS} registry.
     * Returns {@code null} when not found.
     */
    public static CardsGroup findGroupForCardElement(CardElement targetElement) {
        if (targetElement == null) {
            return null;
        }
        for (Map.Entry<CardsGroup, ObservableList<CardElement>> registryEntry
                : GROUP_OBSERVABLE_LISTS.entrySet()) {
            if (registryEntry.getValue().contains(targetElement)) {
                return registryEntry.getKey();
            }
        }
        return null;
    }

    /**
     * Returns the {@link Deck} that owns {@code group} via the
     * {@link #DECK_SECTION_GROUPS} registry, or {@code null} if not found.
     */
    public static Deck findDeckOwnerForGroup(CardsGroup group) {
        if (group == null) {
            return null;
        }
        for (Map.Entry<Deck, Map<String, CardsGroup>> deckEntry : DECK_SECTION_GROUPS.entrySet()) {
            if (deckEntry.getValue() != null && deckEntry.getValue().containsValue(group)) {
                return deckEntry.getKey();
            }
        }
        return null;
    }

    /**
     * Finds the dirty-markable owner ({@link ThemeCollection} or {@link Deck}) for a
     * {@link CardsGroup}.
     *
     * <p>Matching rules (matching save-file structure):</p>
     * <ul>
     *   <li>{@code ThemeCollection.cardsList} / {@code exceptionsToNotAdd} → {@code ThemeCollection}</li>
     *   <li>{@code Deck.mainDeck} / {@code extraDeck} / {@code sideDeck} → {@code Deck} (not the parent collection)</li>
     * </ul>
     *
     * <p>Uses the typed registries as the primary source (O(1)), then falls back to
     * raw-list identity comparison for any group created outside the registries.</p>
     *
     * @return the owning {@link ThemeCollection} or {@link Deck}, or {@code null} if the
     * group belongs to My Collection or cannot be found.
     */
    public static Object findOwnerForGroup(CardsGroup group) {
        return findOwnerForGroup(group, UserInterfaceFunctions.getDecksList());
    }

    /**
     * Same as {@link #findOwnerForGroup(CardsGroup)}, but searches a caller-supplied
     * {@link DecksAndCollectionsList} instead of always using the live Decks &amp; Collections
     * model. Used to resolve ownership within the OuicheList tab's own detailed (ephemeral)
     * copy of the deck/collection structure — see {@link #resolveRealGroupForOuicheListGroup}.
     *
     * @param group   the group whose owner to find
     * @param dacList the deck/collection list to search
     */
    public static Object findOwnerForGroup(CardsGroup group, DecksAndCollectionsList dacList) {
        if (group == null || dacList == null) {
            return null;
        }

        // ── 1. Registry lookup (O(1)) ─────────────────────────────────────────
        if (dacList.getCollections() != null) {
            for (ThemeCollection themeCollection : dacList.getCollections()) {
                if (themeCollection == null) {
                    continue;
                }
                // Collection-owned groups → mark the collection.
                if (group == getCollectionCardsGroup(themeCollection)
                        || group == getCollectionExceptionsGroup(themeCollection)) {
                    return themeCollection;
                }
                // Deck-section groups → mark the individual deck.
                if (themeCollection.getLinkedDecks() != null) {
                    for (List<Deck> deckUnit : themeCollection.getLinkedDecks()) {
                        if (deckUnit == null) {
                            continue;
                        }
                        for (Deck deck : deckUnit) {
                            if (deck == null) {
                                continue;
                            }
                            Map<String, CardsGroup> deckSections = DECK_SECTION_GROUPS.get(deck);
                            if (deckSections != null && deckSections.containsValue(group)) {
                                return deck;
                            }
                        }
                    }
                }
            }
        }
        if (dacList.getDecks() != null) {
            for (Deck deck : dacList.getDecks()) {
                if (deck == null) {
                    continue;
                }
                Map<String, CardsGroup> deckSections = DECK_SECTION_GROUPS.get(deck);
                if (deckSections != null && deckSections.containsValue(group)) {
                    return deck;
                }
            }
        }

        // ── 2. Raw-list identity fallback ─────────────────────────────────────
        // For groups created outside the registries; compares the backing List directly.
        List<CardElement> rawList = group.getCardList();
        if (rawList != null) {
            if (dacList.getCollections() != null) {
                for (ThemeCollection themeCollection : dacList.getCollections()) {
                    if (themeCollection == null) {
                        continue;
                    }
                    if (rawList == themeCollection.getCardsList()
                            || rawList == themeCollection.getExceptionsToNotAdd()) {
                        return themeCollection;
                    }
                    if (themeCollection.getLinkedDecks() != null) {
                        for (List<Deck> deckUnit : themeCollection.getLinkedDecks()) {
                            if (deckUnit == null) {
                                continue;
                            }
                            for (Deck deck : deckUnit) {
                                if (deck == null) {
                                    continue;
                                }
                                if (rawList == deck.getMainDeck()
                                        || rawList == deck.getExtraDeck()
                                        || rawList == deck.getSideDeck()) {
                                    return deck;
                                }
                            }
                        }
                    }
                }
            }
            if (dacList.getDecks() != null) {
                for (Deck deck : dacList.getDecks()) {
                    if (deck == null) {
                        continue;
                    }
                    if (rawList == deck.getMainDeck()
                            || rawList == deck.getExtraDeck()
                            || rawList == deck.getSideDeck()) {
                        return deck;
                    }
                }
            }
        }

        return null;
    }

    /**
     * Resolves the corresponding <b>real</b> Decks &amp; Collections {@link CardsGroup} for a
     * {@link CardsGroup} that belongs to the OuicheList tab's ephemeral detailed-list copy
     * ({@link OuicheList#getDetailedOuicheList()}).
     *
     * <p>The OuicheList tab renders its own deep-copied {@link Deck}/{@link ThemeCollection}
     * structure so that per-slot ownership status can be annotated without touching the real
     * model. Drag-and-drop performed on that tab must instead mutate the real Decks &amp;
     * Collections model; this resolves the ephemeral group to its real, by-name counterpart so
     * the existing drop/notify pipeline can operate on it unchanged, which in turn re-syncs the
     * OuicheList's own display automatically.</p>
     *
     * @param group a {@link CardsGroup} as encountered anywhere in the UI
     * @return the matching real {@link CardsGroup}, or {@code null} if {@code group} is not
     * part of the OuicheList's ephemeral copy, or no real Deck/ThemeCollection with a matching
     * name can be found
     */
    public static CardsGroup resolveRealGroupForOuicheListGroup(CardsGroup group) {
        if (group == null) {
            return null;
        }
        DecksAndCollectionsList ephemeralList = OuicheList.getDetailedOuicheList();
        if (ephemeralList == null) {
            return null;
        }
        Object ephemeralOwner = findOwnerForGroup(group, ephemeralList);
        if (ephemeralOwner == null) {
            return null;
        }
        DecksAndCollectionsList realList = UserInterfaceFunctions.getDecksList();
        if (realList == null) {
            return null;
        }

        if (ephemeralOwner instanceof Deck ephemeralDeck) {
            String sectionKey = deckSectionKeyForBackingList(ephemeralDeck, group.getCardList());
            if (sectionKey == null) {
                return null;
            }
            String collectionName = findCollectionNameOwningDeck(ephemeralDeck);
            Deck realDeck = realList.findDeckByName(ephemeralDeck.getName(), collectionName);
            if (realDeck == null) {
                return null;
            }
            List<CardElement> realSectionList;
            String sectionLabel;
            if ("main".equals(sectionKey)) {
                realSectionList = realDeck.getMainDeck();
                sectionLabel = "Main Deck";
            } else if ("extra".equals(sectionKey)) {
                realSectionList = realDeck.getExtraDeck();
                sectionLabel = "Extra Deck";
            } else {
                realSectionList = realDeck.getSideDeck();
                sectionLabel = "Side Deck";
            }
            if (realSectionList == null) {
                return null;
            }
            CardsGroup realDeckSectionGroup =
                    getOrCreateDeckSectionGroup(realDeck, sectionKey, sectionLabel, realSectionList);
            // dropInsertIntoGroup's MOVE branch locates an element's current group by
            // scanning GROUP_OBSERVABLE_LISTS only — a group that has never been the target
            // of a drop, nor built by the Decks & Collections tab, has no entry there yet.
            // Force registration now so a group resolved solely through this OuicheList
            // redirect (source or target) is just as discoverable as one built the normal
            // way; otherwise a MOVE whose *source* is such a group silently fails to remove
            // the element (duplicating it at the target instead of relocating it).
            observableListFor(realDeckSectionGroup);
            return realDeckSectionGroup;
        }

        if (ephemeralOwner instanceof ThemeCollection ephemeralCollection
                && group.getCardList() == ephemeralCollection.getCardsList()) {
            ThemeCollection realCollection = realList.findCollectionByName(ephemeralCollection.getName());
            if (realCollection == null) {
                return null;
            }
            CardsGroup realCollectionCardsGroup =
                    getOrCreateCollectionCardsGroup(realCollection, realCollection.getCardsList());
            observableListFor(realCollectionCardsGroup);
            return realCollectionCardsGroup;
        }

        return null;
    }

    /**
     * Resolves the real {@link CardElement} that corresponds to {@code ephemeralElement}, an
     * element belonging to the OuicheList tab's ephemeral detailed-list copy.
     *
     * <p>The OuicheList's per-section card lists are index-parallel to the real Decks &amp;
     * Collections lists: {@code OuicheListComputer} only annotates ownership status in place
     * and never removes or reorders elements when computing the detailed list, and every
     * subsequent incremental update keeps both sides' ordering in sync. The element at the
     * same index in the resolved real group's backing list is therefore the real
     * counterpart.</p>
     *
     * @param ephemeralElement an element as dragged from the OuicheList tab
     * @return the real {@link CardElement}, or {@code null} if {@code ephemeralElement} is not
     * part of the OuicheList's ephemeral copy, or no matching real group/index can be found
     */
    public static CardElement resolveRealElementForOuicheListElement(CardElement ephemeralElement) {
        if (ephemeralElement == null) {
            return null;
        }
        CardsGroup ephemeralGroup = findGroupForCardElement(ephemeralElement);
        if (ephemeralGroup == null) {
            return null;
        }
        CardsGroup realGroup = resolveRealGroupForOuicheListGroup(ephemeralGroup);
        if (realGroup == null) {
            return null;
        }
        List<CardElement> ephemeralBackingList = ephemeralGroup.getCardList();
        List<CardElement> realBackingList = realGroup.getCardList();
        if (ephemeralBackingList == null || realBackingList == null) {
            return null;
        }
        int index = ephemeralBackingList.indexOf(ephemeralElement);
        if (index < 0 || index >= realBackingList.size()) {
            return null;
        }
        return realBackingList.get(index);
    }

    /**
     * Marks the owner of {@code group} dirty and triggers the appropriate view refresh.
     * This is the preferred single entry point for post-mutation dirty marking in both
     * the My Collection and Decks &amp; Collections trees.
     */
    public static void markDirtyAndRefreshForGroup(CardsGroup group) {
        if (group == null) {
            return;
        }
        Object dacOwner = findOwnerForGroup(group);
        if (dacOwner != null) {
            UserInterfaceFunctions.markDirty(dacOwner);
            UserInterfaceFunctions.triggerTabDirtyIndicatorUpdate();
            // A plain card-level change (add/move/reorder/clear) only affects dacOwner's own
            // archetype completion -- see
            // DecksCollectionsController#refreshDecksAndCollectionsContentForAffectedOwners for
            // exactly what that recomputes and which cases it still falls back to a full
            // displayDecksAndCollections() rebuild for -- so there is no need to rebuild every
            // other collection and deck here. Structural changes (create/rename/move/delete a
            // deck or collection) go through their own call sites, which call
            // setPendingDecksFullRebuild() directly and are unaffected by this.
            UserInterfaceFunctions.refreshDecksAndCollectionsViewForAffectedOwners(Set.of(dacOwner));
        } else {
            UserInterfaceFunctions.markMyCollectionDirty();
            UserInterfaceFunctions.triggerTabDirtyIndicatorUpdate();
            UserInterfaceFunctions.refreshOwnedCollectionView();
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // GridView height computation (package-private — used by CardTreeCell and CardGridCell)
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Recomputes and applies the preferred height of {@code grid} for the given item count.
     * No-ops silently when {@code grid} is {@code null}.
     *
     * @deprecated use {@link View.GridViewSizer#adjustGridViewHeight} directly.
     * Kept as a forwarding stub for existing callers.
     */
    @Deprecated
    public static void adjustGridViewHeightStatic(GridView<CardElement> grid, int numItems) {
        View.GridViewSizer.adjustGridViewHeight(grid, numItems);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Private helpers
    // ─────────────────────────────────────────────────────────────────────────
}