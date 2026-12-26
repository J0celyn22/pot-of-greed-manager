package Controller;

import Model.CardsLists.Card;
import Model.CardsLists.CardElement;
import Model.CardsLists.SubListCreator;
import View.*;
import View.SharedCollectionTab.TabType;
import javafx.application.Platform;
import javafx.beans.property.DoubleProperty;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.input.ScrollEvent;
import javafx.scene.layout.AnchorPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * RealMainController — thin coordinator for the Pot of Greed Manager application.
 *
 * <p>Responsibilities retained here:
 * <ul>
 *   <li>{@link #initialize()} wired via FXML {@code fx:controller="Controller.RealMainController"}.</li>
 *   <li>Shared state: card-size properties, the shared right panel (filter + card display),
 *       sort toggle buttons, view-mode flags ({@code isMosaicMode}, {@code isPrintedMode}).</li>
 *   <li>Tab-switch listener that delegates to the four sub-controllers.</li>
 *   <li>View toggle buttons (incomplete-mark, unsorted-mark, hide-archetypes,
 *       condition/rarity overlay).</li>
 *   <li>Coordinator-level helpers used by all sub-controllers:
 *       {@link #buildMiddlePaneEmptySpaceFilter()},
 *       {@link #doCardPasteOnNavItem}, {@link #updateTabDirtyIndicators()}, etc.</li>
 * </ul>
 *
 * <p>Tab-specific logic is fully delegated to:
 * <ul>
 *   <li>{@link MyCollectionController} — My Collection tab</li>
 *   <li>{@link DecksCollectionsController} — Decks and Collections tab</li>
 *   <li>{@link OuicheListController} — OuicheList tab</li>
 *   <li>{@link ArchetypesController} — Archetypes tab</li>
 * </ul>
 *
 * <p>{@link KeyboardShortcutHandler} owns global keyboard shortcuts (save, tab-switch,
 * copy/cut/paste/duplicate, delete) and the numpad/Enter "quick add from the right pane"
 * workflow.
 *
 * <p>{@link SaveStateCoordinator} owns the three save buttons, the tab-header dirty
 * indicators, and the unsaved-changes prompt shown on window close.
 *
 * <p>{@link NavigationHelper} provides shared static nav utilities used by all sub-controllers.
 *
 * <p>{@link CardFilterMatcher} provides the pure card/element filter-matching logic
 * used by {@link #updateCardsDisplay()}, {@link #updateMiddlePaneDisplay()}, and
 * {@link #getCompactOuicheListElementFilter()}.
 */
public class RealMainController {

    private static final Logger logger = LoggerFactory.getLogger(RealMainController.class);

    // ── Shared card-size properties ───────────────────────────────────────────

    private final DoubleProperty cardWidthProperty = new SimpleDoubleProperty(100);
    private final DoubleProperty cardHeightProperty = new SimpleDoubleProperty(146);

    /**
     * Debounces the card-image decode resolution (see {@link Utils.CardImageResolution})
     * against zoom gestures. A trackpad pinch or Ctrl+scroll fires 20-40 {@link ScrollEvent}s
     * per second via {@link #adjustCardSize} — reloading every visible card's image on each
     * one would mean dozens of full-resolution JPEG decodes per second. Restarted on every
     * zoom step; only once it fires (200ms after the gesture actually stops) does the active
     * decode tier change, so mid-gesture {@code markDirty()} calls from the resulting height
     * relayouts never trigger a reload — the loaded/active tier comparison in
     * {@code CardGridCell.applyViewportState} stays false throughout the gesture.
     */
    private final javafx.animation.PauseTransition zoomSettleDelay =
            new javafx.animation.PauseTransition(javafx.util.Duration.millis(200));

    // ── FXML fields (must stay here — wired by FXML loader) ──────────────────

    @FXML
    private TabPane mainTabPane;

    // ── Tab UI containers ─────────────────────────────────────────────────────

    private SharedCollectionTab myCollectionTab;
    private SharedCollectionTab decksTab;
    private SharedCollectionTab ouicheListTab;
    private SharedCollectionTab archetypesTab;
    private SharedCollectionTab friendsTab;
    private SharedCollectionTab shopsTab;

    // ── Tab handles (for dirty-indicator updates) ─────────────────────────────

    /**
     * Gap between the List/Printed/AZ/ATK/DEF/LVL buttons, and the padding around that whole
     * row — same value for both so the row reads as one consistent rhythm rather than two
     * different numbers.
     */
    private static final double CARDS_TOP_BAR_GAP = 8;
    private static final String SORT_BTN_PADDING =
            "-fx-font-size: 11px; "
                    + "-fx-alignment: CENTER; "
                    + "-fx-padding: 4 6 4 6; "
                    + "-fx-min-width: 48px; "
                    + "-fx-pref-width: 48px; "
                    + "-fx-max-width: 48px;";
    private final java.util.Set<FilterPane> wiredEnterPanes = new java.util.HashSet<>();

    private Tab myCollectionTabHandle;

    // ── Sub-controllers ───────────────────────────────────────────────────────
    private Tab decksTabHandle;
    private Tab ouicheListTabHandle;
    private MyCollectionController myCollectionController;
    private DecksCollectionsController decksController;

    // ── Shared right-panel state ──────────────────────────────────────────────
    private OuicheListController ouicheListController;
    private ArchetypesController archetypesController;
    private KeyboardShortcutHandler keyboardShortcutHandler;
    private SaveStateCoordinator saveStateCoordinator;
    private TabSwitchCoordinator tabSwitchCoordinator;

    // ── View-mode flags ───────────────────────────────────────────────────────

    private boolean isMosaicMode = true;
    private boolean isPrintedMode = false;

    // ── Sort toggle buttons ───────────────────────────────────────────────────
    /**
     * The single FilterPane instance that moves between tabs.
     */
    private FilterPane sharedFilterPane;
    /**
     * Owns the camera scanner pane's lifecycle, pane-swap, and (as of Unit 6) detection-to-insert
     * logic — see {@link CardScannerCoordinator}'s own javadoc for why this moved out of this
     * class rather than growing here alongside everything Unit 6 added.
     */
    private CardScannerCoordinator cardScannerCoordinator;
    /**
     * AnchorPane that holds the right-panel card list/mosaic view. Shared across tabs.
     */
    private AnchorPane cardsDisplayContainer;
    /**
     * 0 = AZ/ZA  |  1 = ATK  |  2 = DEF  |  3 = LVL.
     * ATK↓ is selected by default.
     */
    private int activeSortButtonIndex = 1;
    private Button sortAzButton;
    private Button sortAtkButton;
    private Button sortDefButton;
    private Button sortLvlButton;
    private Button listMosaicButton;

    // ── Live tree-view references (kept for selection-refresh listener) ────────
    private Button printedUniqueButton;
    private TreeView<String> decksAndCollectionsTreeView;
    private TreeView<String> myCollectionTreeView;
    private TreeView<String> ouicheListTreeView;
    private TreeView<String> archetypesTreeView;

    // ── Panes that have already had their ENTER shortcut wired ───────────────
    /**
     * Stores the current OuicheList view type for the OuicheList toggle buttons.
     * Values: "TREE" | "COMPACT_LIST" | "COMPACT_MOSAIC".
     */
    private String activeOuicheListView = "TREE";

    // =========================================================================
    // FXML lifecycle
    // =========================================================================

    /**
     * Whether {@link #incompleteMarkingWasOnBeforeScan}/{@link #unsortedMarkingWasOnBeforeScan}
     * currently hold a real pre-scan snapshot to restore — set by
     * {@link #suspendMarkTogglesForScanner()}, cleared by
     * {@link #restoreMarkTogglesAfterScanner()}. Guards against a stray restore running with no
     * matching suspend (shouldn't happen given {@link CardScannerCoordinator} only ever calls
     * one after the other, but cheap to guard rather than assume).
     */
    private boolean markTogglesSuspendedForScanner;

    // =========================================================================
    // Shared right panel
    // =========================================================================

    /**
     * Moves the shared {@code cardsDisplayContainer} (with list/mosaic + printed/unique
     * toggle buttons) into the given tab's right-content pane, and ensures the shared
     * {@link FilterPane} is wired to that tab's right-header pane.
     *
     * <p>Called once for every tab during {@link #initialize()} to pre-wire all FilterPanes,
     * then called again for the active tab on every tab switch so the container is always
     * in the correct pane.
     *
     * @param tab the tab to inject into; no-op if {@code null}
     */
    void injectSharedRightPanel(SharedCollectionTab tab) {
        if (tab == null) {
            return;
        }

        if (sharedFilterPane == null) {
            sharedFilterPane = new FilterPane();
            sharedFilterPane.setOnRightFilterChange(this::updateCardsDisplay);
            sharedFilterPane.setOnLeftFilterChange(this::updateMiddlePaneDisplay);
            sharedFilterPane.addEventFilter(javafx.scene.input.KeyEvent.KEY_PRESSED, evt -> {
                if (evt.getCode() == javafx.scene.input.KeyCode.ENTER) {
                    keyboardShortcutHandler.handleEnterAddFromRightPane();
                    evt.consume();
                }
            });
            sharedFilterPane.getCameraButton().setOnAction(
                    event -> cardScannerCoordinator.toggleCardScannerPane(sharedFilterPane));
        }

        // The shared camera button's enabled state has to be re-set on every injection (not just
        // the first), since it's a single instance reused across every tab, and needs to reflect
        // whichever tab is being injected right now, not whichever was active when it was built.
        sharedFilterPane.getCameraButton().setDisable(!cardScannerCoordinator.isCameraAvailableFor(tab.getTabType()));

        AnchorPane rightHeaderPane = tab.getRightHeaderPane();
        // A tab switch always lands on the ordinary filters view, even if the scanner pane was
        // left open in whichever tab it was last shown in — scanning is tied to the collection
        // you were adding to, and switching tabs makes that ambiguous. Route through the same
        // close path a manual "Close" click uses, rather than silently dropping the pane below.
        cardScannerCoordinator.closeIfOpenIn(rightHeaderPane, sharedFilterPane);
        if (!rightHeaderPane.getChildren().contains(sharedFilterPane)) {
            rightHeaderPane.getChildren().clear();
            rightHeaderPane.getChildren().add(sharedFilterPane);
            AnchorPane.setTopAnchor(sharedFilterPane, 0.0);
            AnchorPane.setBottomAnchor(sharedFilterPane, 0.0);
            AnchorPane.setLeftAnchor(sharedFilterPane, 0.0);
            AnchorPane.setRightAnchor(sharedFilterPane, 0.0);
        }

        HBox viewModeGroup = new HBox(CARDS_TOP_BAR_GAP, listMosaicButton, printedUniqueButton);
        viewModeGroup.setAlignment(javafx.geometry.Pos.CENTER_LEFT);

        HBox sortGroup = new HBox(
                CARDS_TOP_BAR_GAP, sortAzButton, sortAtkButton, sortDefButton, sortLvlButton);
        sortGroup.setAlignment(javafx.geometry.Pos.CENTER_LEFT);

        HBox cardsTopBar = new HBox(CARDS_TOP_BAR_GAP, viewModeGroup, sortGroup);
        cardsTopBar.setPadding(new Insets(CARDS_TOP_BAR_GAP));
        cardsTopBar.setStyle("-fx-background-color: #121216;");

        VBox.setVgrow(cardsDisplayContainer, Priority.ALWAYS);
        VBox rightContentVBox = new VBox(0, cardsTopBar, cardsDisplayContainer);
        rightContentVBox.setStyle("-fx-background-color: #121216;");

        AnchorPane rightContentPane = tab.getRightContentPane();
        rightContentPane.getChildren().clear();
        rightContentPane.getChildren().add(rightContentVBox);
        AnchorPane.setTopAnchor(rightContentVBox, 0.0);
        AnchorPane.setBottomAnchor(rightContentVBox, 0.0);
        AnchorPane.setLeftAnchor(rightContentVBox, 0.0);
        AnchorPane.setRightAnchor(rightContentVBox, 0.0);
    }

    // =========================================================================
    // Cards display (right panel)
    // =========================================================================

    /**
     * Rebuilds the right-panel cards list or mosaic view from the current filter
     * and sort state.
     */
    void updateCardsDisplay() {
        FilterPane filterPane = getActiveFilterPane();

        if (filterPane != null) {
            filterPane.saveCurrentPageState();
        }

        List<FilterPane.FilterPageState> activeStates = new ArrayList<>();
        if (filterPane != null) {
            for (int pageIndex = 0; pageIndex < 5; pageIndex++) {
                FilterPane.FilterPageState pageState = filterPane.getPageState(pageIndex);
                if (pageState != null && pageState.enabled && pageState.bottomRightEnabled) {
                    activeStates.add(pageState);
                }
            }
        }

        List<Card> allCards;
        try {
            allCards = isPrintedMode
                    ? new ArrayList<>(Model.Database.Database.getAllPrintedCardsList().values())
                    : new ArrayList<>(Model.Database.Database.getAllCardsList().values());
        } catch (URISyntaxException uriSyntaxException) {
            throw new RuntimeException(uriSyntaxException);
        }

        List<Card> filteredCards = allCards.stream()
                .filter(card -> {
                    for (FilterPane.FilterPageState pageState : activeStates) {
                        if (!CardFilterMatcher.matchesPageFilter(card, pageState, isPrintedMode)) {
                            return false;
                        }
                    }
                    return true;
                })
                .collect(Collectors.toList());

        filteredCards = Utils.CardSorter.sort(filteredCards, getCurrentSortMode());

        Node cardDisplayView;
        double mosaicImageWidth = 100;
        double mosaicImageHeight = 146;
        double listImageWidth = 80;
        double listImageHeight = 116;

        if (isMosaicMode) {
            double availableWidth =
                    cardsDisplayContainer == null ? 375 : cardsDisplayContainer.getWidth();
            if (availableWidth <= 0) {
                availableWidth = 375;
            }
            double cellGap = 5;
            List<List<Card>> rows = groupCardsIntoRows(
                    filteredCards, availableWidth, mosaicImageWidth, cellGap);
            ListView<List<Card>> mosaicListView =
                    new ListView<>(FXCollections.observableArrayList(rows));
            mosaicListView.setCellFactory(
                    param -> new CardsMosaicRowCell(mosaicImageWidth, mosaicImageHeight));
            mosaicListView.setStyle(
                    "-fx-background-color: #121216; -fx-control-inner-background: #121216;");
            mosaicListView.addEventHandler(
                    javafx.scene.input.MouseEvent.MOUSE_CLICKED,
                    buildRightPaneEmptySpaceClearHandler());
            cardDisplayView = mosaicListView;
        } else {
            ListView<Card> listView =
                    new ListView<>(FXCollections.observableArrayList(filteredCards));
            listView.setCellFactory(
                    param -> new CardsListCell(isPrintedMode, listImageWidth, listImageHeight));
            listView.setStyle(
                    "-fx-background-color: #121216; -fx-control-inner-background: #121216;");
            listView.addEventHandler(
                    javafx.scene.input.MouseEvent.MOUSE_CLICKED,
                    buildRightPaneEmptySpaceClearHandler());
            cardDisplayView = listView;
        }

        if (cardsDisplayContainer != null) {
            cardsDisplayContainer.getChildren().clear();
            cardsDisplayContainer.getChildren().add(cardDisplayView);
            AnchorPane.setTopAnchor(cardDisplayView, 0.0);
            AnchorPane.setBottomAnchor(cardDisplayView, 0.0);
            AnchorPane.setLeftAnchor(cardDisplayView, 0.0);
            AnchorPane.setRightAnchor(cardDisplayView, 0.0);
        }
    }

    /**
     * Re-computes the middle-pane card filter from all active FilterPane pages that
     * have their bottom-left arrow enabled, and pushes it into all live GridViews.
     *
     * <p>Also refreshes the OuicheList compact view (List/Mosaic), if currently
     * displayed, so the same left-pane filters apply there.
     */
    void updateMiddlePaneDisplay() {
        FilterPane filterPane = getActiveFilterPane();

        if (filterPane != null) {
            filterPane.saveCurrentPageState();
        }

        List<FilterPane.FilterPageState> activeStates = CardFilterMatcher.getActiveLeftFilterStates(filterPane);

        if (activeStates.isEmpty()) {
            CardGroupRegistry.setMiddleFilter(null);
            CardGroupRegistry.setMiddleElementFilter(null);
        } else {
            final List<FilterPane.FilterPageState> captured = activeStates;

            // Card-level predicate: all filters except Tags (Tags needs CardElement granularity).
            CardGroupRegistry.setMiddleFilter(card -> {
                for (FilterPane.FilterPageState pageState : captured) {
                    if (!CardFilterMatcher.matchesPageFilter(card, pageState, isPrintedMode)) {
                        return false;
                    }
                }
                return true;
            });

            // Element-level predicate: Tags filter, applied per-copy so that only
            // elements whose customTags actually match are shown, not all copies of
            // a card that happens to have at least one matching copy.
            boolean anyTagsFilter = captured.stream()
                    .anyMatch(ps -> ps.tags != null && !ps.tags.isBlank());
            if (anyTagsFilter) {
                CardGroupRegistry.setMiddleElementFilter(element -> {
                    if (element == null) {
                        return false;
                    }
                    for (FilterPane.FilterPageState pageState : captured) {
                        if (!CardFilterMatcher.matchesTagsFilter(element, pageState.tags)) {
                            return false;
                        }
                    }
                    return true;
                });
            } else {
                CardGroupRegistry.setMiddleElementFilter(null);
            }
        }

        refreshOuicheListCompactViewIfVisible();
    }

    /**
     * Builds a single {@link java.util.function.Predicate} on {@link CardElement} that
     * combines every active left-pane filter (card-level fields plus the per-copy Tags
     * filter), for use by views that operate on {@link CardElement} maps directly, such
     * as the OuicheList compact List/Mosaic.
     * <p>
     * Delegates to {@link CardFilterMatcher#buildElementFilter}.
     *
     * @return a predicate to apply to each {@link CardElement}, or {@code null} when
     * no left-pane filter is currently active (meaning every element passes)
     */
    public java.util.function.Predicate<CardElement> getCompactOuicheListElementFilter() {
        return CardFilterMatcher.buildElementFilter(getActiveFilterPane(), isPrintedMode);
    }

    /**
     * Refreshes the OuicheList compact view (List or Mosaic) so its content reflects
     * the current left-pane filters, but only when the OuicheList tab is currently
     * showing the compact view.
     */
    void refreshOuicheListCompactViewIfVisible() {
        Button compactDetailedButton = ouicheListTab.getCompactDetailedButton();
        Button mosaicListButton = ouicheListTab.getMosaicListButton();
        if (compactDetailedButton == null || mosaicListButton == null) {
            return;
        }
        boolean isCompactMode = "Detailed mode".equals(compactDetailedButton.getText());
        if (!isCompactMode) {
            return;
        }
        boolean isMosaicMode = "List".equals(mosaicListButton.getText());
        try {
            ouicheListController.displayCompactOuicheList(isMosaicMode);
        } catch (Exception exception) {
            logger.error("Error refreshing compact OuicheList after filter change", exception);
        }
    }

    // =========================================================================
    // Sort helpers
    // =========================================================================

    private void applySortButtonSelectedStyle(Button btn) {
        btn.setStyle("-fx-background-color: #2A2A30; -fx-text-fill: rgba(255,255,255,0.92); "
                + "-fx-border-color: #6C63FF; -fx-border-width: 1.5; -fx-border-radius: 10; "
                + "-fx-background-radius: 10; -fx-font-weight: bold; " + SORT_BTN_PADDING);
    }

    private void applySortButtonUnselectedStyle(Button btn) {
        btn.setStyle(SORT_BTN_PADDING);
    }

    private Utils.CardSorter.SortMode getCurrentSortMode() {
        switch (activeSortButtonIndex) {
            case 0:
                return "ZA".equals(sortAzButton.getText())
                        ? Utils.CardSorter.SortMode.ZA
                        : Utils.CardSorter.SortMode.AZ;
            case 1:
                return "ATK↑".equals(sortAtkButton.getText())
                        ? Utils.CardSorter.SortMode.ATK_ASC
                        : Utils.CardSorter.SortMode.ATK_DESC;
            case 2:
                return "DEF↑".equals(sortDefButton.getText())
                        ? Utils.CardSorter.SortMode.DEF_ASC
                        : Utils.CardSorter.SortMode.DEF_DESC;
            case 3:
                return "LVL↑".equals(sortLvlButton.getText())
                        ? Utils.CardSorter.SortMode.LVL_ASC
                        : Utils.CardSorter.SortMode.LVL_DESC;
            default:
                return Utils.CardSorter.SortMode.ATK_DESC;
        }
    }

    private List<List<Card>> groupCardsIntoRows(List<Card> cards, double availableWidth,
                                                double cellWidth, double gap) {
        int cardsPerRow = (int) Math.floor((availableWidth + gap) / (cellWidth + gap));
        if (cardsPerRow < 1) {
            cardsPerRow = 1;
        }
        List<List<Card>> rows = new ArrayList<>();
        for (int index = 0; index < cards.size(); index += cardsPerRow) {
            int end = Math.min(index + cardsPerRow, cards.size());
            rows.add(new ArrayList<>(cards.subList(index, end)));
        }
        return rows;
    }

    // =========================================================================
    // Zoom
    // =========================================================================

    private void setupZoom(SharedCollectionTab tab) {
        if (tab == null) {
            return;
        }
        tab.getContentPane().addEventFilter(ScrollEvent.SCROLL, event -> {
            if (event.isControlDown()) {
                adjustCardSize(event.getDeltaY());
                event.consume();
            }
        });
    }

    private void adjustCardSize(double scrollDelta) {
        double scalingFactor = scrollDelta > 0 ? 1.1 : 0.9;
        double newWidth = cardWidthProperty.get() * scalingFactor;
        if (newWidth < 50) {
            newWidth = 50;
        } else if (newWidth > 300) {
            newWidth = 300;
        }
        cardWidthProperty.set(newWidth);
        cardHeightProperty.set(newWidth * 146.0 / 100.0);
        zoomSettleDelay.playFromStart();
    }

    // =========================================================================
    // Filter helpers
    // =========================================================================

    private FilterPane getActiveFilterPane() {
        return sharedFilterPane;
    }

    // =========================================================================
    // Empty-space handlers (used by sub-controllers when building TreeViews)
    // =========================================================================

    /**
     * Returns an event filter for the middle-pane TreeView that clears the card
     * selection when the user clicks on an empty area below all tree nodes.
     * <p>
     * Delegates to {@link CardFilterMatcher#buildMiddlePaneEmptySpaceFilter}.
     *
     * @return an EventHandler suitable for {@code treeView.addEventFilter(...)}
     */
    public javafx.event.EventHandler<javafx.scene.input.MouseEvent> buildMiddlePaneEmptySpaceFilter() {
        return CardFilterMatcher.buildMiddlePaneEmptySpaceFilter();
    }

    /**
     * Returns an event handler for the right-panel ListView that clears the selection
     * when the user clicks on empty space (i.e. a non-consumed click).
     * <p>
     * Delegates to {@link CardFilterMatcher#buildRightPaneEmptySpaceClearHandler}.
     *
     * @return an EventHandler suitable for {@code listView.addEventHandler(...)}
     */
    public javafx.event.EventHandler<javafx.scene.input.MouseEvent> buildRightPaneEmptySpaceClearHandler() {
        return CardFilterMatcher.buildRightPaneEmptySpaceClearHandler();
    }

    // =========================================================================
    // Card paste routing
    // =========================================================================

    /**
     * Routes a card-paste (drag-and-drop from the right panel or the middle pane)
     * onto a model object exposed through a nav item.
     *
     * @param modelObj   the target model object (Box, CardsGroup, Deck, ThemeCollection…)
     * @param sourcePane identifier of the source pane ("RIGHT" / "MIDDLE" / "NAV" etc.)
     * @param event      the drop event
     */
    public void doCardPasteOnNavItem(Object modelObj, String sourcePane,
                                     javafx.scene.input.DragEvent event) {
        if (modelObj == null || sourcePane == null) {
            return;
        }
        if ("RIGHT".equals(sourcePane)) {
            List<Card> cards =
                    new ArrayList<>(DragDropManager.getDraggedCards());
            if (!cards.isEmpty()) {
                MiddleSelectionActionHandler.pasteCardsIntoNavigationItem(cards, modelObj);
            }
        } else if ("MIDDLE".equals(sourcePane)) {
            List<CardElement> elements =
                    new ArrayList<>(DragDropManager.getDraggedElements());
            if (elements.isEmpty()) {
                event.setDropCompleted(false);
                return;
            }
            List<Card> cards = new ArrayList<>();
            for (CardElement cardElement : elements) {
                if (cardElement.getCard() != null) {
                    cards.add(cardElement.getCard());
                }
            }
            MenuActionHandler.handleBulkRemoveElementsFromDecksAndCollections(elements);
            MenuActionHandler.handleBulkRemoveFromOwnedCollection(elements);
            if (!cards.isEmpty()) {
                final int count = cards.size();
                MiddleSelectionActionHandler.pasteCardsIntoNavigationItem(cards, modelObj);
                Platform.runLater(() -> {
                    List<CardElement> targetElements = MiddleSelectionActionHandler.getTargetGroupElements(modelObj);
                    int startIndex = Math.max(0, targetElements.size() - count);
                    SelectionManager.clearSelection();
                    for (int index = startIndex; index < targetElements.size(); index++) {
                        SelectionManager.toggleElementSelection(targetElements.get(index));
                    }
                    // Selection-driven (Step 4 audit, reactive-selection-highlight plan):
                    // highlighting these newly-selected elements is handled reactively by
                    // each cell's own SelectionHighlightRegistry binding — no grid sweep
                    // needed. The pasted content itself is already visible via the target
                    // group's ObservableList<CardElement> plus pasteCardsIntoNavigationItem's
                    // own refreshOwnedCollectionView() call.
                });
            }
        }
    }

    // =========================================================================
    // Tab dirty indicators
    // =========================================================================

    /**
     * Updates the text of the three saveable tab headers to show or remove the
     * {@code "*"} dirty marker based on the current dirty state in
     * {@link UserInterfaceFunctions}.
     */
    public void updateTabDirtyIndicators() {
        saveStateCoordinator.updateTabDirtyIndicators();
    }

    /**
     * Refreshes the Decks &amp; Collections tree view and all grid views in place,
     * without a full tree rebuild. Used by {@link TabSwitchCoordinator} after a
     * non-structural model change.
     */
    void refreshDecksAndCollectionsTreeView() {
        if (decksAndCollectionsTreeView != null) {
            decksAndCollectionsTreeView.refresh();
            // Content-driven (a non-structural model change, per this method's javadoc
            // above) — Step 4 audit, reactive-selection-highlight plan. Left as-is.
            CardGroupRegistry.refreshAllGridViews("refreshAllGridViews[refreshDecksAndCollectionsTreeView]");
        }
    }

    /**
     * Returns the tree view belonging to whichever tab is currently selected.
     *
     * <p>Passed as a {@code Supplier} into {@link KeyboardShortcutHandler} and
     * {@link MiddleSelectionActionHandler} so those classes never need to hold
     * their own references to the four tab tree views.
     */
    private TreeView<String> getActiveMiddleTreeView() {
        if (mainTabPane == null) {
            return null;
        }
        int activeTabIndex = mainTabPane.getSelectionModel().getSelectedIndex();
        return switch (activeTabIndex) {
            case 0 -> myCollectionTreeView;
            case 1 -> decksAndCollectionsTreeView;
            case 2 -> ouicheListTreeView;
            case 3 -> archetypesTreeView;
            default -> null;
        };
    }

    /**
     * @return the active tab's {@code rightContentPane} — the same tab-index-to-tab mapping as
     * {@link #getActiveMiddleTreeView()}, for {@link CardScannerCoordinator}'s Unit 9 artwork
     * gallery to mount into. Friends and Shops don't have a card-scanner-eligible tree view
     * mapped above either, so this stays consistent with that rather than adding tabs the
     * scanner's {@code CAMERA_AVAILABLE_TABS} restriction already excludes.
     */
    private AnchorPane getActiveRightContentPane() {
        if (mainTabPane == null) {
            return null;
        }
        int activeTabIndex = mainTabPane.getSelectionModel().getSelectedIndex();
        return switch (activeTabIndex) {
            case 0 -> myCollectionTab.getRightContentPane();
            case 1 -> decksTab.getRightContentPane();
            case 2 -> ouicheListTab.getRightContentPane();
            case 3 -> archetypesTab.getRightContentPane();
            default -> null;
        };
    }

    // =========================================================================
    // View toggle buttons (incomplete-mark, unsorted-mark, hide-archetypes,
    // condition/rarity)
    // =========================================================================
    private boolean incompleteMarkingWasOnBeforeScan;
    private boolean unsortedMarkingWasOnBeforeScan;
    /**
     * Whether the person has clicked {@code incompleteMarkButton}/{@code unsortedMarkButton}
     * themselves since {@link #suspendMarkTogglesForScanner()} last ran — checked by
     * {@link #restoreMarkTogglesAfterScanner()} to decide whether restoring the pre-scan state
     * would clobber a choice the person just made on purpose. Reset to {@code false} at the
     * start of every suspend, not just once, so an earlier scan session's click doesn't linger
     * and suppress a later session's restore.
     */
    private boolean incompleteMarkingChangedSinceSuspend;
    private boolean unsortedMarkingChangedSinceSuspend;

    /**
     * Builds the archetype lists from the cards in use, and gives each card the archetypes found by its name.
     */
    private void buildArchetypeIndex() {
        try {
            Map<Integer, Card> allCards = Model.Database.Database.getAllCardsList();
            if (allCards != null && !allCards.isEmpty()) {
                SubListCreator.CreateArchetypeLists(allCards);
                SubListCreator.UpdateCardArchetypes();
                logger.info("SubListCreator archetypes loaded: names={}, lists={}",
                        SubListCreator.getArchetypesList() == null ? 0
                                : SubListCreator.getArchetypesList().size(),
                        SubListCreator.getArchetypesCardsLists() == null ? 0
                                : SubListCreator.getArchetypesCardsLists().size());
            } else {
                logger.info("Database.getAllCardsList() returned empty/null; "
                        + "archetypes not initialised now.");
            }
        } catch (Exception exception) {
            logger.warn("Failed to initialise SubListCreator archetypes", exception);
        }
    }

    /**
     * FXML entry point — called by the FX loader after field injection.
     *
     * <p>Must stay in this class because {@code main_layout.fxml} has
     * {@code fx:controller="Controller.RealMainController"}.
     */
    @FXML
    private void initialize() {
        UserInterfaceFunctions.readPathsFromFile();

        // ── 1. Warm up the archetype index ───────────────────────────────────
        buildArchetypeIndex();

        // A card file downloaded while the application runs is put in use by the database; the right pane
        // lists the cards it holds, so it is rebuilt then, after the archetype lists.
        Model.Database.Database.addRefreshListener(() -> Platform.runLater(() -> {
            buildArchetypeIndex();
            updateCardsDisplay();
        }));

        // ── 2. Build tab containers ───────────────────────────────────────────
        myCollectionTab = new SharedCollectionTab(TabType.MY_COLLECTION);
        decksTab = new SharedCollectionTab(TabType.DECKS);
        ouicheListTab = new SharedCollectionTab(TabType.OUICHE_LIST);
        archetypesTab = new SharedCollectionTab(TabType.ARCHETYPES);
        friendsTab = new SharedCollectionTab(TabType.FRIENDS);
        shopsTab = new SharedCollectionTab(TabType.SHOPS);

        zoomSettleDelay.setOnFinished(event -> {
            int settledDecodeWidth = Utils.CardImageResolution.quantizeDecodeWidth(cardWidthProperty.get());
            if (settledDecodeWidth == Utils.CardImageResolution.getActiveDecodeWidth()) {
                return;
            }
            Utils.CardImageResolution.setActiveDecodeWidth(settledDecodeWidth);
            CardCellViewportRegistry.markDirty();
        });

        setupZoom(myCollectionTab);
        setupZoom(decksTab);
        setupZoom(ouicheListTab);
        setupZoom(archetypesTab);

        // ── 3. Instantiate sub-controllers ───────────────────────────────────
        myCollectionController = new MyCollectionController(
                this, cardWidthProperty, cardHeightProperty, myCollectionTab);
        decksController = new DecksCollectionsController(
                this, cardWidthProperty, cardHeightProperty, decksTab);
        ouicheListController = new OuicheListController(
                this, cardWidthProperty, cardHeightProperty, ouicheListTab, decksController);
        archetypesController = new ArchetypesController(
                this, cardWidthProperty, cardHeightProperty, archetypesTab);

        // ── 3b. Keyboard shortcuts / numpad-add handler ────────────────────────
        keyboardShortcutHandler = new KeyboardShortcutHandler(
                mainTabPane,
                () -> cardsDisplayContainer,
                () -> isMosaicMode,
                this::getActiveMiddleTreeView,
                this::updateTabDirtyIndicators);

        // ── 3c. Camera scanner pane lifecycle + detection-to-insert handling ───
        cardScannerCoordinator = new CardScannerCoordinator(
                mainTabPane,
                this::getActiveMiddleTreeView,
                this::getActiveRightContentPane,
                cardWidthProperty,
                cardHeightProperty,
                this::suspendMarkTogglesForScanner,
                this::restoreMarkTogglesAfterScanner);

        // ── 4. Wire CardDetailPane action buttons ─────────────────────────────
        for (SharedCollectionTab tab : List.of(myCollectionTab, decksTab, ouicheListTab)) {
            CardDetailPane cdp = tab.getCardDetailPane();
            cdp.setOnMinusOne(keyboardShortcutHandler::handleDeleteMiddleSelection);
            cdp.setOnPlusOne(keyboardShortcutHandler::handleDuplicateMiddleSelection);
            cdp.setOnCompleteToThree(keyboardShortcutHandler::handleCompleteToThree);
            cdp.setOnEdit(() -> {
                java.util.Set<CardElement> sel =
                        SelectionManager.getSelectedMiddleElements();
                if (sel.isEmpty()) {
                    return;
                }
                CardElement element = sel.iterator().next();
                CardEditPopup popup = new CardEditPopup(element);
                popup.setOnOk(() -> {
                    UserInterfaceFunctions.refreshOwnedCollectionView();
                    UserInterfaceFunctions.refreshDecksAndCollectionsView();
                });
                popup.showCenteredOn(cdp);
            });
        }

        // Tag the archetypes tree view so cells can identify it without relying
        // on which tab is currently selected.
        if (archetypesTreeView != null) {
            archetypesTreeView.getProperties().put("tabType", "ARCHETYPES");
        }

        // Lightweight D&C tree refresh: re-renders archetype-card glow states
        // inside Collections without rebuilding the model.
        UserInterfaceFunctions.registerDecksTreeRefresher(() -> {
            if (decksAndCollectionsTreeView != null) {
                decksAndCollectionsTreeView.refresh();
                // Content-driven (archetype-card glow reflects model content — which cards
                // exist where — not MIDDLE-pane selection) — Step 4 audit,
                // reactive-selection-highlight plan. Left as-is.
                CardGroupRegistry.refreshAllGridViews("refreshAllGridViews[decksTreeRefresher]");
            }
        });

        // Refresh the archetype tab tree view whenever the model changes.
        UserInterfaceFunctions.registerArchetypesRefresher(() -> {
            if (archetypesTreeView != null) {
                archetypesTreeView.refresh();
                // Content-driven, same reasoning as decksTreeRefresher above — Step 4 audit.
                CardGroupRegistry.refreshAllGridViews("refreshAllGridViews[archetypesRefresher]");
            }
        });

        // ── 5. Place tabs and build shared right panel ────────────────────────
        if (mainTabPane != null && mainTabPane.getTabs().size() >= 6) {
            mainTabPane.getTabs().get(0).setContent(myCollectionTab);
            mainTabPane.getTabs().get(1).setContent(decksTab);
            mainTabPane.getTabs().get(2).setContent(ouicheListTab);
            mainTabPane.getTabs().get(3).setContent(archetypesTab);
            mainTabPane.getTabs().get(4).setContent(friendsTab);
            mainTabPane.getTabs().get(5).setContent(shopsTab);

            // cardsDisplayContainer holds the live cards list/mosaic view (shared across tabs).
            cardsDisplayContainer = new AnchorPane();
            cardsDisplayContainer.setStyle("-fx-background-color: #121216;");

            // ── List/Mosaic and Printed/Unique toggle buttons ─────────────────
            listMosaicButton = new Button("List");
            listMosaicButton.getStyleClass().addAll("small-button", "btn-secondary");
            listMosaicButton.setStyle("-fx-font-size: 12px; -fx-alignment: CENTER; -fx-padding: 4 10 4 10;");
            listMosaicButton.setOnAction(event -> {
                isMosaicMode = !isMosaicMode;
                listMosaicButton.setText(isMosaicMode ? "List" : "Mosaic");
                updateCardsDisplay();
            });

            printedUniqueButton = new Button("Printed");
            printedUniqueButton.getStyleClass().addAll("small-button", "btn-secondary");
            printedUniqueButton.setStyle("-fx-font-size: 12px; -fx-alignment: CENTER; -fx-padding: 4 10 4 10;");
            printedUniqueButton.setOnAction(event -> {
                isPrintedMode = !isPrintedMode;
                printedUniqueButton.setText(isPrintedMode ? "Unique" : "Printed");
                updateCardsDisplay();
            });

            // ── Sort toggle buttons ───────────────────────────────────────────
            sortAzButton = new Button("AZ");
            sortAtkButton = new Button("ATK↓");
            sortDefButton = new Button("DEF↓");
            sortLvlButton = new Button("LVL↓");
            sortAzButton.getStyleClass().addAll("sort-button", "btn-secondary");
            sortAtkButton.getStyleClass().addAll("sort-button", "btn-secondary");
            sortDefButton.getStyleClass().addAll("sort-button", "btn-secondary");
            sortLvlButton.getStyleClass().addAll("sort-button", "btn-secondary");

            applySortButtonSelectedStyle(sortAtkButton);
            applySortButtonUnselectedStyle(sortAzButton);
            applySortButtonUnselectedStyle(sortDefButton);
            applySortButtonUnselectedStyle(sortLvlButton);

            sortAzButton.setOnAction(event -> {
                if (activeSortButtonIndex == 0) {
                    sortAzButton.setText("AZ".equals(sortAzButton.getText()) ? "ZA" : "AZ");
                } else {
                    activeSortButtonIndex = 0;
                    applySortButtonSelectedStyle(sortAzButton);
                    applySortButtonUnselectedStyle(sortAtkButton);
                    applySortButtonUnselectedStyle(sortDefButton);
                    applySortButtonUnselectedStyle(sortLvlButton);
                }
                updateCardsDisplay();
            });

            sortAtkButton.setOnAction(event -> {
                if (activeSortButtonIndex == 1) {
                    sortAtkButton.setText("ATK↓".equals(sortAtkButton.getText()) ? "ATK↑" : "ATK↓");
                } else {
                    activeSortButtonIndex = 1;
                    applySortButtonSelectedStyle(sortAtkButton);
                    applySortButtonUnselectedStyle(sortAzButton);
                    applySortButtonUnselectedStyle(sortDefButton);
                    applySortButtonUnselectedStyle(sortLvlButton);
                }
                updateCardsDisplay();
            });

            sortDefButton.setOnAction(event -> {
                if (activeSortButtonIndex == 2) {
                    sortDefButton.setText("DEF↓".equals(sortDefButton.getText()) ? "DEF↑" : "DEF↓");
                } else {
                    activeSortButtonIndex = 2;
                    applySortButtonSelectedStyle(sortDefButton);
                    applySortButtonUnselectedStyle(sortAzButton);
                    applySortButtonUnselectedStyle(sortAtkButton);
                    applySortButtonUnselectedStyle(sortLvlButton);
                }
                updateCardsDisplay();
            });

            sortLvlButton.setOnAction(event -> {
                if (activeSortButtonIndex == 3) {
                    sortLvlButton.setText("LVL↓".equals(sortLvlButton.getText()) ? "LVL↑" : "LVL↓");
                } else {
                    activeSortButtonIndex = 3;
                    applySortButtonSelectedStyle(sortLvlButton);
                    applySortButtonUnselectedStyle(sortAzButton);
                    applySortButtonUnselectedStyle(sortAtkButton);
                    applySortButtonUnselectedStyle(sortDefButton);
                }
                updateCardsDisplay();
            });

            // Pre-wire all tabs so their FilterPanes have listeners, then
            // re-inject myCollectionTab last so the container lands in the right place.
            injectSharedRightPanel(myCollectionTab);
            injectSharedRightPanel(decksTab);
            injectSharedRightPanel(ouicheListTab);
            injectSharedRightPanel(archetypesTab);
            injectSharedRightPanel(friendsTab);
            injectSharedRightPanel(shopsTab);
            injectSharedRightPanel(myCollectionTab);

            myCollectionTabHandle = mainTabPane.getTabs().get(0);
            decksTabHandle = mainTabPane.getTabs().get(1);
            ouicheListTabHandle = mainTabPane.getTabs().get(2);

            UserInterfaceFunctions.registerTabDirtyIndicatorUpdater(
                    this::updateTabDirtyIndicators);
        }

        // ── 7. Wire save buttons ──────────────────────────────────────────────
        saveStateCoordinator = new SaveStateCoordinator(
                myCollectionTab, decksTab, ouicheListTab,
                myCollectionTabHandle, decksTabHandle, ouicheListTabHandle,
                myCollectionController, decksController);
        saveStateCoordinator.wireSaveButtons();
        wireViewToggleButtons();

        // ── 8. Display My Collection (the always-visible default tab) ─────────
        try {
            myCollectionController.displayMyCollection();
            myCollectionController.populateMyCollectionMenu();
        } catch (Exception exception) {
            logger.error("Error displaying My Collection", exception);
        }

        // ── 9. Wire tab-switch listener ───────────────────────────────────────
        tabSwitchCoordinator = new TabSwitchCoordinator(
                this, decksController, ouicheListController, archetypesController, decksTab);
        if (mainTabPane != null) {
            mainTabPane.getSelectionModel().selectedItemProperty()
                    .addListener((obs, oldTab, newTab) ->
                            tabSwitchCoordinator.handleTabSwitch(mainTabPane.getTabs().indexOf(newTab)));
        }

        // ── 11. Wire OuicheList toggle buttons ────────────────────────────────
        ouicheListController.setupOuicheListButtons();

        // ── 12. Decks "Load" button ───────────────────────────────────────────
        decksTab.setOnDecksLoad(() -> {
            try {
                decksController.displayDecksAndCollections();
            } catch (Exception exception) {
                logger.error("Error displaying Decks and Collections", exception);
            }
        });

        // ── 13. Initial right-panel display ──────────────────────────────────
        updateCardsDisplay();

        // ── 14. Selection-change listener (keeps all trees in sync) ──────────
        SelectionManager.addSelectionChangeListener(() -> Platform.runLater(() -> {
            // myCollectionTreeView is deliberately NOT refreshed here (perf pass, see
            // refreshFromModel()'s javadoc for the sibling fix this pairs with):
            // CardTreeCell — myCollectionTreeView's cell factory — never reads
            // SelectionManager anywhere in its rendering, so this refresh had no visual
            // effect for that tree. It was previously the third of three
            // myCollectionTreeView.refresh() calls firing on every single card add (each
            // one able to force a full GridView-content rebuild for the visible group —
            // see CardTreeCell.createCardsGroupCell's rebuild-counter log), for zero
            // benefit here.
            if (decksAndCollectionsTreeView != null) {
                decksAndCollectionsTreeView.refresh();
            }
            if (ouicheListTreeView != null) {
                ouicheListTreeView.refresh();
            }
            if (archetypesTreeView != null) {
                archetypesTreeView.refresh();
            }
            // Grid-cell selection borders are kept correct reactively (each rendered
            // CardGridCell observes its own SelectionHighlightRegistry property directly —
            // see the reactive-selection-highlight plan), so no grid sweep is needed here.
            if (cardsDisplayContainer != null) {
                for (Node node : cardsDisplayContainer.getChildren()) {
                    if (node instanceof ListView) {
                        ((ListView<?>) node).refresh();
                    }
                }
            }
        }));

        UserInterfaceFunctions.registerOwnedCollectionRefresher(this::refreshFromModel);

        // ── 15. Global keyboard shortcuts ─────────────────────────────────────
        keyboardShortcutHandler.setupGlobalKeyShortcuts();

        // ── 16. Window close interception ────────────────────────────────────
        Platform.runLater(() -> {
            if (mainTabPane != null
                    && mainTabPane.getScene() != null
                    && mainTabPane.getScene().getWindow() instanceof Stage) {
                ((Stage) mainTabPane.getScene().getWindow())
                        .setOnCloseRequest(saveStateCoordinator::handleWindowCloseRequest);
            }
        });
    }

    /**
     * Sets {@link CardTreeCell}'s incomplete-marking flag, restyles {@code incompleteMarkButton}
     * to match, and refreshes everything that flag's glow affects — the same three steps the
     * button's own click handler always did, pulled out here so
     * {@link #suspendMarkTogglesForScanner()}/{@link #restoreMarkTogglesAfterScanner()} can drive
     * the exact same state change a click would, without duplicating it.
     */
    private void setIncompleteMarkingEnabled(boolean enabled) {
        CardTreeCell.setIncompleteMarkingEnabled(enabled);
        if (myCollectionTab.getIncompleteMarkButton() != null) {
            myCollectionTab.getIncompleteMarkButton().getStyleClass().setAll(
                    enabled ? "toggle-button-on" : "toggle-button-off");
        }
        try {
            myCollectionController.populateMyCollectionMenu();
        } catch (Exception exception) {
            logger.error("Error refreshing My Collection menu after incomplete-mark toggle", exception);
        }
        if (myCollectionTreeView != null) {
            myCollectionTreeView.refresh();
            // Content-driven (toggles the incomplete-marking glow flag every cell
            // reads via outer.incompleteMarkingEnabled, not a selection change) —
            // Step 4 audit, reactive-selection-highlight plan. Left as-is.
            CardGroupRegistry.refreshAllGridViews("refreshAllGridViews[incompleteMarkToggle]");
        }
    }

    /**
     * {@link #setIncompleteMarkingEnabled}'s counterpart for the unsorted-marking flag.
     */
    private void setUnsortedMarkingEnabled(boolean enabled) {
        CardTreeCell.setUnsortedMarkingEnabled(enabled);
        if (myCollectionTab.getUnsortedMarkButton() != null) {
            myCollectionTab.getUnsortedMarkButton().getStyleClass().setAll(
                    enabled ? "toggle-button-on" : "toggle-button-off");
        }
        try {
            myCollectionController.populateMyCollectionMenu();
        } catch (Exception exception) {
            logger.error("Error refreshing My Collection menu after unsorted-mark toggle", exception);
        }
        if (myCollectionTreeView != null) {
            myCollectionTreeView.refresh();
            // Content-driven (toggles the unsorted-marking glow flag every cell
            // reads via outer.unsortedMarkingEnabled, not a selection change),
            // mirroring the incomplete-mark toggle above.
            CardGroupRegistry.refreshAllGridViews("refreshAllGridViews[unsortedMarkToggle]");
        }
    }

    /**
     * Turns both marking toggles off (if currently on) for as long as the scanner stays open,
     * recording whatever they were set to first so {@link #restoreMarkTogglesAfterScanner()} can
     * put them back. Wired as {@link CardScannerCoordinator}'s {@code onScannerStarted} callback,
     * so it runs once per scanner pane open — see that field's own javadoc for why that's not the
     * same as every individual camera (re)start.
     *
     * <p>Scanning already glows every newly-added card as a lightweight "just added" cue (see
     * {@code CardScannerPane}); leaving the incomplete/unsorted glows on top of that at the same
     * time made a freshly-scanned collection look noisier than it needed to, which is the actual
     * motivation here — the toggles aren't disabled outright (see {@link #wireViewToggleButtons}
     * below, unchanged: both buttons stay clickable the whole time), just defaulted off while
     * scanning, on the assumption that's rarely what someone actively adding cards wants to look
     * at anyway.
     */
    private void suspendMarkTogglesForScanner() {
        markTogglesSuspendedForScanner = true;
        incompleteMarkingChangedSinceSuspend = false;
        unsortedMarkingChangedSinceSuspend = false;

        incompleteMarkingWasOnBeforeScan = CardTreeCell.isIncompleteMarkingEnabled();
        if (incompleteMarkingWasOnBeforeScan) {
            setIncompleteMarkingEnabled(false);
        }
        unsortedMarkingWasOnBeforeScan = CardTreeCell.isUnsortedMarkingEnabled();
        if (unsortedMarkingWasOnBeforeScan) {
            setUnsortedMarkingEnabled(false);
        }
    }

    /**
     * Restores whichever of the two marking toggles {@link #suspendMarkTogglesForScanner()}
     * turned off, unless the person clicked that specific button themselves in the meantime (see
     * {@link #incompleteMarkingChangedSinceSuspend}/{@link #unsortedMarkingChangedSinceSuspend}) —
     * a deliberate choice made while scanning should stick, not get silently reverted the moment
     * the scanner closes. Wired as {@link CardScannerCoordinator}'s {@code onScannerStopped}
     * callback, so this runs whether the scanner closed via its own close button or a tab switch
     * closing it instead — {@link CardScannerCoordinator#closeIfOpenIn} routes through the same
     * {@code onScannerStopped} call, so both are already covered without this needing to know
     * which one happened.
     */
    private void restoreMarkTogglesAfterScanner() {
        if (!markTogglesSuspendedForScanner) {
            return;
        }
        markTogglesSuspendedForScanner = false;

        if (!incompleteMarkingChangedSinceSuspend) {
            setIncompleteMarkingEnabled(incompleteMarkingWasOnBeforeScan);
        }
        if (!unsortedMarkingChangedSinceSuspend) {
            setUnsortedMarkingEnabled(unsortedMarkingWasOnBeforeScan);
        }
    }

    private void wireViewToggleButtons() {
        if (myCollectionTab.getIncompleteMarkButton() != null) {
            Button incompleteMarkButton = myCollectionTab.getIncompleteMarkButton();
            incompleteMarkButton.getStyleClass().setAll("toggle-button-on");
            incompleteMarkButton.setOnAction(event -> {
                incompleteMarkingChangedSinceSuspend = true;
                setIncompleteMarkingEnabled(!CardTreeCell.isIncompleteMarkingEnabled());
            });
        }

        if (myCollectionTab.getUnsortedMarkButton() != null) {
            Button unsortedMarkButton = myCollectionTab.getUnsortedMarkButton();
            unsortedMarkButton.getStyleClass().setAll("toggle-button-on");
            unsortedMarkButton.setOnAction(event -> {
                unsortedMarkingChangedSinceSuspend = true;
                setUnsortedMarkingEnabled(!CardTreeCell.isUnsortedMarkingEnabled());
            });
        }

        if (decksTab.getHideArchetypesButton() != null) {
            Button hideArchetypesButton = decksTab.getHideArchetypesButton();

            hideArchetypesButton.setOnAction(event -> {
                boolean nowHiding =
                        !DecksCollectionsController.isHideArchetypesEnabled();
                DecksCollectionsController.setHideArchetypesEnabled(nowHiding);

                if (nowHiding) {
                    hideArchetypesButton.setText("Show archetypes & exceptions");
                    hideArchetypesButton.getStyleClass().setAll("toggle-button-on");
                } else {
                    hideArchetypesButton.setText("Hide archetypes & exceptions");
                    hideArchetypesButton.getStyleClass().setAll("toggle-button-off");
                }

                // A full tree rebuild is required because the archetypes/exceptions
                // sections are DataTreeItem subtrees, not FilteredList-backed GridViews.
                try {
                    decksController.displayDecksAndCollections();
                } catch (Exception exception) {
                    logger.error("Error rebuilding Decks & Collections tree after "
                            + "archetypes toggle", exception);
                }
            });
        }

        // ── "Show condition / rarity" toggle (shared across all three tabs) ──
        // The same static flag in CardTreeCell drives all three mosaic views,
        // but each tab has its own button instance so they all need to be wired.
        final String conditionRarityOnStyle =
                "-fx-background-color: #2A2A30;"
                        + "-fx-text-fill: rgba(255,255,255,0.92);"
                        + "-fx-border-color: rgba(255,255,255,0.08);"
                        + "-fx-border-width: 1;"
                        + "-fx-border-radius: 10;"
                        + "-fx-background-radius: 10;"
                        + "-fx-font-size: 12px;"
                        + "-fx-font-weight: bold;"
                        + "-fx-padding: 4 10 4 10;"
                        + "-fx-cursor: hand;";
        final String conditionRarityOffStyle =
                "-fx-background-color: #08080A;"
                        + "-fx-text-fill: rgba(255,255,255,0.55);"
                        + "-fx-border-color: rgba(255,255,255,0.08);"
                        + "-fx-border-width: 1;"
                        + "-fx-border-radius: 10;"
                        + "-fx-background-radius: 10;"
                        + "-fx-font-size: 12px;"
                        + "-fx-padding: 4 10 4 10;"
                        + "-fx-cursor: hand;";

        javafx.event.EventHandler<javafx.event.ActionEvent> conditionRarityToggleHandler =
                event -> {
                    boolean nowEnabled = !CardTreeCell.isShowConditionRarityOverlayEnabled();
                    CardTreeCell.setShowConditionRarityOverlayEnabled(nowEnabled);
                    String newStyle = nowEnabled ? conditionRarityOnStyle : conditionRarityOffStyle;
                    if (myCollectionTab.getShowConditionRarityButton() != null) {
                        myCollectionTab.getShowConditionRarityButton().setStyle(newStyle);
                    }
                    if (decksTab.getShowConditionRarityButton() != null) {
                        decksTab.getShowConditionRarityButton().setStyle(newStyle);
                    }
                    if (ouicheListTab.getShowConditionRarityButton() != null) {
                        ouicheListTab.getShowConditionRarityButton().setStyle(newStyle);
                    }
                    if (myCollectionTreeView != null) {
                        myCollectionTreeView.refresh();
                    }
                    if (decksAndCollectionsTreeView != null) {
                        decksAndCollectionsTreeView.refresh();
                    }
                    if (ouicheListTreeView != null) {
                        ouicheListTreeView.refresh();
                    }
                    // Content-driven (toggles the condition/rarity badge overlay every cell
                    // reads via CardTreeCell.isShowConditionRarityOverlayEnabled(), not a
                    // selection change) — Step 4 audit, reactive-selection-highlight plan.
                    // Left as-is.
                    CardGroupRegistry.refreshAllGridViews("refreshAllGridViews[conditionRarityOverlayToggle]");
                };

        if (myCollectionTab.getShowConditionRarityButton() != null) {
            myCollectionTab.getShowConditionRarityButton()
                    .setOnAction(conditionRarityToggleHandler);
        }
        if (decksTab.getShowConditionRarityButton() != null) {
            decksTab.getShowConditionRarityButton()
                    .setOnAction(conditionRarityToggleHandler);
        }
        if (ouicheListTab.getShowConditionRarityButton() != null) {
            ouicheListTab.getShowConditionRarityButton()
                    .setOnAction(conditionRarityToggleHandler);
        }
    }

    // =========================================================================
    // Lifecycle
    // =========================================================================

    /**
     * Cleans up resources held by this controller and its sub-controllers.
     *
     * <p>Called by {@code RealMain} when the application window is closed.
     * Unregisters the {@link #refreshFromModel} refresher registered during
     * {@link #initialize()} and delegates disposal to each sub-controller.
     */
    public void dispose() {
        try {
            UserInterfaceFunctions.unregisterOwnedCollectionRefresher(this::refreshFromModel);
        } catch (Throwable ignored) {
        }
        if (myCollectionController != null) {
            myCollectionController.dispose();
        }
    }

    // =========================================================================
    // Generic refresh
    // =========================================================================

    /**
     * Generic owned-collection refresh: re-renders the Decks &amp; Collections,
     * OuicheList, and Archetypes tree views in place.
     *
     * <p>Registered via {@code registerOwnedCollectionRefresher} alongside
     * {@link MyCollectionController}'s own dedicated refresher, so this runs on every
     * owned-collection change too. It used to also call {@link CardGroupRegistry#refreshAllGridViews()}
     * here, but that duplicated the grid-highlight refresh {@link MyCollectionController}'s
     * refresher already does in a scoped way, and was the second of two full unscoped sweeps
     * firing on every scanner add (Unit 10 latency fix; see the selection-change listener in
     * {@link #initialize()} for the first).
     *
     * <p><b>{@code myCollectionTreeView} is deliberately NOT refreshed here</b> (perf pass
     * following the Unit 10 fix above): {@code registerOwnedCollectionRefresher} runs every
     * registered refresher in registration order on the very same call, and
     * {@link MyCollectionController}'s refresher — registered first, so it always runs
     * immediately before this one, synchronously, with no state change in between — already
     * calls {@code myCollectionTreeView.refresh()} itself once it knows exactly which group
     * changed. Calling {@code .refresh()} on the same tree a second time here was pure
     * duplication: each call can force {@code CardTreeCell} to fully rebuild the visible
     * group's GridView content (see {@code createCardsGroupCell}'s rebuild-counter log) even
     * though nothing changed between the two calls, doubling that rebuild cost on every single
     * card add. The other three tree views have no such dedicated refresher and still need the
     * blanket refresh here.
     */
    public void refreshFromModel() {
        if (!Platform.isFxApplicationThread()) {
            Platform.runLater(this::refreshFromModel);
            return;
        }
        if (decksAndCollectionsTreeView != null) {
            decksAndCollectionsTreeView.refresh();
        }
        if (ouicheListTreeView != null) {
            ouicheListTreeView.refresh();
        }
        if (archetypesTreeView != null) {
            archetypesTreeView.refresh();
        }
    }

    // =========================================================================
    // Shared-state setters (called by sub-controllers after tree rebuilds)
    // =========================================================================

    /**
     * Called by {@link MyCollectionController} after it builds a new My Collection TreeView.
     *
     * @param treeView the newly built TreeView
     */
    public void setMyCollectionTreeView(TreeView<String> treeView) {
        this.myCollectionTreeView = treeView;
    }

    /**
     * Called by {@link DecksCollectionsController} after it builds a new Decks TreeView.
     *
     * @param treeView the newly built TreeView
     */
    public void setDecksAndCollectionsTreeView(TreeView<String> treeView) {
        this.decksAndCollectionsTreeView = treeView;
    }

    /**
     * Called by {@link OuicheListController} after it builds a new OuicheList TreeView.
     *
     * @param treeView the newly built TreeView
     */
    public void setOuicheListTreeView(TreeView<String> treeView) {
        this.ouicheListTreeView = treeView;
    }

    /**
     * Called by {@link ArchetypesController} after it builds a new Archetypes TreeView.
     *
     * @param treeView the newly built TreeView
     */
    public void setArchetypesTreeView(TreeView<String> treeView) {
        this.archetypesTreeView = treeView;
    }

    /**
     * Called by {@link OuicheListController} when the active view type changes.
     *
     * @param viewType "TREE" | "COMPACT_LIST" | "COMPACT_MOSAIC"
     */
    public void setActiveOuicheListView(String viewType) {
        this.activeOuicheListView = viewType;
    }

    // =========================================================================
    // Tab mapping
    // =========================================================================

    SharedCollectionTab getSharedTabAt(int index) {
        return switch (index) {
            case 0 -> myCollectionTab;
            case 1 -> decksTab;
            case 2 -> ouicheListTab;
            case 3 -> archetypesTab;
            case 4 -> friendsTab;
            case 5 -> shopsTab;
            default -> null;
        };
    }
}