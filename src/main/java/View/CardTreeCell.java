package View;

import Controller.CardGroupRegistry;
import Controller.UserInterfaceFunctions;
import Model.CardsLists.*;
import Utils.CardMatcher;
import Utils.CardNameUtils;
import Utils.PriceFormat;
import javafx.application.Platform;
import javafx.beans.property.DoubleProperty;
import javafx.geometry.Bounds;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.effect.ColorAdjust;
import javafx.scene.effect.DropShadow;
import javafx.scene.image.ImageView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.Popup;
import org.controlsfx.control.GridView;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;

/**
 * CardTreeCell - updated to accept DataTreeItem data that may be:
 * - a CardsGroup (normal groups), or
 * - a Map<String,Object> with keys "group" (CardsGroup) and "missing" (Set<String>) for archetype groups.
 *
 * Additionally: when rendering groups that belong to the "My Cards Collection" tree,
 * the GridView userData is set to a Set<String> of identifiers for cards that "need sorting".
 * For this first iteration "need sorting" is defined as:
 *   - card.getName_EN() contains "Trap" (case-insensitive)
 *   - OR card.getName_FR() contains "Piège" (case-insensitive)
 *
 * The renderer checks only that per-group missing set when deciding to glow.
 */
public class CardTreeCell extends TreeCell<String> {

    private static final Logger logger = LoggerFactory.getLogger(CardTreeCell.class);

    /**
     * When {@code true}, cards in the My Collection tab that have a missing
     * printCode glow red, and cards missing condition or rarity glow orange.
     * Toggled by the "Mark incomplete cards" button in the header.
     */
    static volatile boolean incompleteMarkingEnabled = true;

    /**
     * When {@code true}, boxes/categories containing unsorted cards are
     * highlighted in the My Collection navigation menu, and individual cards
     * that need sorting (or a better copy elsewhere) glow white in the grid
     * view. Toggled by the "Mark unsorted cards" button in the header.
     */
    static volatile boolean unsortedMarkingEnabled = true;

    /**
     * When {@code true}, the condition/rarity overlay is rendered on cards
     * in the grid views. Toggled by the "Show condition/rarity" button in the header.
     */
    private static volatile boolean showConditionRarityOverlayEnabled = false;

    final DoubleProperty cardWidthProperty;
    final DoubleProperty cardHeightProperty;

    /**
     * Handles all async image loading for this cell.
     */
    final CardImageLoader imageLoader;

    private Label customTriangleLabel;
    private GridView<CardElement> cardGridView;

    /**
     * The {@link CardsGroup} (and, for archetype cells, the missing-card set) that
     * was rendered into this cell the last time {@link #updateItem} actually rebuilt
     * it. Used to detect a re-render of the exact same group — e.g. triggered by a
     * {@code TreeView.refresh()} after a card was added elsewhere — so {@link
     * #createCardsGroupCell} can be skipped instead of tearing down and rebuilding
     * the whole {@link GridView} and every card's image cell from scratch. The
     * existing {@code GridView} is already bound to the group's live {@link
     * CardGroupRegistry#observableListFor}, so it reflects additions/removals on its
     * own without any rebuild.
     */
    private CardsGroup lastRenderedGroup;
    private Set<String> lastRenderedMissingSet;

    /**
     * The listeners {@link #buildMosaicModeGroupContent} attaches to the shared
     * {@link #cardWidthProperty} and to this cell's {@code TreeView}'s width property,
     * so a later rebuild can detach them before attaching a fresh pair.
     * <p>
     * Both properties are shared across every {@code CardTreeCell} in the tree (the
     * width property is handed to every cell's constructor; the TreeView is the same
     * object for the cell's lifetime), so every rebuild that skipped removing its old
     * listener left it permanently attached — each card add that forced a rebuild of a
     * visible group therefore leaked one more listener onto each property. Once enough
     * had piled up, the next actual width change (e.g. layout settling at startup) fired
     * all of them at once, each scheduling its own {@code Platform.runLater}, producing
     * a burst of redundant height-adjustment work several seconds after the add that
     * triggered it.
     */
    private javafx.beans.value.ChangeListener<Number> cardWidthRebuildListener;
    private javafx.beans.value.ChangeListener<Number> treeWidthRebuildListener;
    // The exact WeakChangeListener wrapper instances currently attached to the shared
    // properties, kept so removeListener can find them again — removeListener(plainListener)
    // does not match a WeakChangeListener wrapper around it, since it's a different object.
    private javafx.beans.value.WeakChangeListener<Number> attachedCardWidthWeakListener;
    private javafx.beans.value.WeakChangeListener<Number> attachedTreeWidthWeakListener;

    /**
     * TEMPORARY diagnostic aid (camera-scanner Unit 10 add-latency investigation, round 2) —
     * counts how many times {@link #createCardsGroupCell} has run for a given group, across the
     * whole application lifetime, and whether it reused an existing {@code FilteredList} from
     * {@link CardGroupRegistry#GROUP_FILTERED_LISTS} or had to create a fresh one. With the
     * FilteredList-reuse and width-listener-detach fixes now in place, this and {@link
     * #DIAGNOSTIC_CELL_INSTANCE_IDS_SEEN} are here mainly to confirm those fixes are actually
     * working at runtime rather than to re-chase the leaks themselves. Remove this, the two maps
     * below, and the related logging call sites once the round-2 root cause is confirmed or
     * ruled out — same disposition as {@link CardGroupRegistry#refreshAllGridViews}'s own
     * temporary logging.
     */
    private static final java.util.concurrent.ConcurrentHashMap<CardsGroup, java.util.concurrent.atomic.AtomicInteger>
            DIAGNOSTIC_FILTERED_LIST_REBUILD_COUNTS = new java.util.concurrent.ConcurrentHashMap<>();
    private static final java.util.concurrent.ConcurrentHashMap<CardsGroup, Set<Integer>>
            DIAGNOSTIC_CELL_INSTANCE_IDS_SEEN = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * TEMPORARY diagnostic aid — times every call to {@link #adjustGridViewHeight} and detects
     * bursts: several calls (for the same or different groups) landing within {@link
     * #DIAGNOSTIC_BURST_WINDOW_MILLIS} of each other. Complements {@link
     * CardGroupRegistry#refreshAllGridViews}'s own sweep-level timing by showing whether *this*
     * cell's own height-adjustment path is also contributing calls during the same window, or
     * whether the sweep is the whole story. Remove this field and its logging call site (in
     * {@link #adjustGridViewHeight}) once confirmed.
     */
    private static final java.util.concurrent.atomic.AtomicLong DIAGNOSTIC_LAST_HEIGHT_ADJUST_MILLIS =
            new java.util.concurrent.atomic.AtomicLong(0);
    private static final java.util.concurrent.atomic.AtomicInteger DIAGNOSTIC_HEIGHT_ADJUST_BURST_COUNT =
            new java.util.concurrent.atomic.AtomicInteger(0);
    private static final long DIAGNOSTIC_BURST_WINDOW_MILLIS = 300;

    private static final String ARCHETYPE_MARKER = "[ARCHETYPE]";

    /**
     * Maps each Deck to a sub-map keyed "main" / "extra" / "side".
     * Strong HashMap so GC never drops a Deck key mid-operation.
     */

    // Shared hover popup — one instance per CardTreeCell.
    // CardGridCell instances access it via CardTreeCell.this.
    final Popup hoverPopup = new Popup();
    final Label hoverLabel = new Label();
    /**
     * The VBox that wraps hoverLabel + warningsBox and carries the popup border.
     */
    final VBox hoverPopupBox = new VBox(0);
    /**
     * Maps each CardsGroup to the set of passCodes that belong to a
     * multi-artwork card whose collection is missing at least one artwork.
     * Populated by RealMainController when building the D&C / OuicheList tree.
     * WeakHashMap: entries are GC'd when the CardsGroup is no longer referenced.
     */

    // ── Static registries ──────────────────────────────────────────────────────
    // WeakHashMap: entries are GC'd when the CardsGroup itself is no longer referenced.


    /**
     * Maps each ThemeCollection to its "Cards" CardsGroup so pasteCardsIntoNavigationItem
     * can add through the ObservableList rather than the raw backing list.
     */

    /**
     * Maps each ThemeCollection to its "Cards not to add" CardsGroup.
     */

    /**
     * Container for per-warning labels shown below the main info in the hover
     * popup. Each applicable warning gets its own coloured Label added at
     * hover time, so multiple warnings can appear simultaneously.
     */
    final VBox warningsBox = new VBox(2);

    public CardTreeCell(DoubleProperty cardWidthProperty, DoubleProperty cardHeightProperty) {
        this.cardWidthProperty = cardWidthProperty;
        this.cardHeightProperty = cardHeightProperty;
        this.imageLoader = new CardImageLoader(cardWidthProperty, cardHeightProperty);
        getStyleClass().add("card-tree-cell");

        // One popup per CardTreeCell, shared across all CardGridCell instances
        // inside this tree cell. Mouse handlers are wired in CardGridCell().
        hoverLabel.setWrapText(true);
        hoverLabel.setMaxWidth(260);
        hoverLabel.setStyle(CardHoverPopup.LABEL_STYLE);

        warningsBox.setVisible(false);
        warningsBox.setManaged(false);
        warningsBox.setStyle("-fx-padding: 0 0 4 0;");

        // Wrap both labels in a styled VBox so they share one rounded border.
        hoverPopupBox.getChildren().addAll(hoverLabel, warningsBox);
        hoverPopupBox.setStyle(CardHoverPopup.POPUP_BOX_STYLE_DEFAULT);
        // Remove the border/background from the individual label now that the VBox carries it.
        hoverLabel.setStyle(
                "-fx-text-fill: white; " +
                        "-fx-font-size: 12; " +
                        "-fx-padding: 8 10 4 10;"
        );

        hoverPopup.getContent().add(hoverPopupBox);
        hoverPopup.setAutoFix(true);
        hoverPopup.setAutoHide(false);
    }

    /**
     * Returns whether the incomplete-card marking overlay is currently active.
     */
    public static boolean isIncompleteMarkingEnabled() {
        return incompleteMarkingEnabled;
    }

    /**
     * Enables or disables the incomplete-card marking overlay for My Collection.
     */
    public static void setIncompleteMarkingEnabled(boolean enabled) {
        incompleteMarkingEnabled = enabled;
    }

    /**
     * Returns whether the unsorted-card marking overlay is currently active.
     */
    public static boolean isUnsortedMarkingEnabled() {
        return unsortedMarkingEnabled;
    }

    /**
     * Enables or disables the unsorted-card marking overlay for My Collection.
     */
    public static void setUnsortedMarkingEnabled(boolean enabled) {
        unsortedMarkingEnabled = enabled;
    }
    /**
     * Returns whether the condition/rarity overlay is currently active.
     */
    public static boolean isShowConditionRarityOverlayEnabled() {
        return showConditionRarityOverlayEnabled;
    }

    /**
     * Returns {@code true} when at least one copy of {@code card} is present in
     * the user's owned collection, using the same {@link CardMatcher#cardsMatch}
     * identity check that {@code CardGridCell} uses to decide gray-rendering in
     * the OuicheList view.
     *
     * <p>Called by {@link Controller.OuicheListController#displayCompactOuicheList}
     * to filter owned cards out of the compact view when the "Hide owned cards"
     * toggle is active.
     *
     * @param card the card to look up; must not be {@code null}
     * @return {@code true} if the card is found in the owned collection
     */
    public static boolean isCardOwnedInCollection(Card card) {
        if (card == null) {
            return false;
        }
        OwnedCardsCollection ownedCollection = null;
        try {
            ownedCollection = OuicheList.getMyCardsCollection();
        } catch (Throwable ignored) {
        }
        if (ownedCollection == null || ownedCollection.getOwnedCollection() == null) {
            return false;
        }
        for (Box box : ownedCollection.getOwnedCollection()) {
            if (box == null) {
                continue;
            }
            if (box.getContent() != null) {
                for (CardsGroup group : box.getContent()) {
                    if (group == null || group.getCardList() == null) {
                        continue;
                    }
                    for (CardElement cardElement : group.getCardList()) {
                        if (cardElement == null || cardElement.getCard() == null) {
                            continue;
                        }
                        if (CardMatcher.cardsMatch(cardElement.getCard(), card)) {
                            return true;
                        }
                    }
                }
            }
            if (box.getSubBoxes() != null) {
                for (Box subBox : box.getSubBoxes()) {
                    if (subBox == null || subBox.getContent() == null) {
                        continue;
                    }
                    for (CardsGroup group : subBox.getContent()) {
                        if (group == null || group.getCardList() == null) {
                            continue;
                        }
                        for (CardElement cardElement : group.getCardList()) {
                            if (cardElement == null || cardElement.getCard() == null) {
                                continue;
                            }
                            if (CardMatcher.cardsMatch(cardElement.getCard(), card)) {
                                return true;
                            }
                        }
                    }
                }
            }
        }
        return false;
    }

    /**
     * Enables or disables the condition/rarity overlay on card grid cells.
     */
    public static void setShowConditionRarityOverlayEnabled(boolean enabled) {
        showConditionRarityOverlayEnabled = enabled;
    }
    /**
     * The StackPane wrapper inside every GridCell has Insets(5) padding on each side,
     * adding 2×5 = 10 px to both the rendered cell width and height beyond the bound
     * cardWidth / cardHeight properties.
     */

    /**
     * Creates a small styled action button for tree-cell title rows.
     */
    private static Button makeInlineActionButton(String text) {
        Button btn = new Button(text);
        btn.getStyleClass().addAll("inline-action-button", "btn-secondary");
        return btn;
    }

    /**
     * Same shape as {@link #makeInlineActionButton}, styled for destructive actions
     * (e.g. "Clear") — the same tertiary/destructive accent used everywhere else
     * (disable, cancel), rather than the separate hardcoded red this used to have.
     */
    private static Button makeInlineDestructiveActionButton(String text) {
        Button btn = new Button(text);
        btn.getStyleClass().addAll("inline-action-button", "btn-tertiary");
        return btn;
    }

    /**
     * Helper: determine whether the currently selected Tab is the first tab in the TabPane ancestor.
     * Uses the TreeView ancestor to find a TabPane and checks the selected index.
     * Returns true only when the selected tab index is 0.
     */
    private boolean isFirstTabSelected() {
        try {
            Node node = getTreeView();
            while (node != null && !(node instanceof TabPane)) {
                node = node.getParent();
            }
            if (node instanceof TabPane) {
                TabPane tp = (TabPane) node;
                SingleSelectionModel<Tab> sm = tp.getSelectionModel();
                if (sm != null) {
                    int idx = sm.getSelectedIndex();
                    return idx == 0;
                }
            }
        } catch (Exception ignored) {
        }
        return false;
    }


    /**
     * Removes the leading "* " dirty marker from a tab label if present.
     */
    private static String stripDirtyPrefix(String tabText) {
        if (tabText == null) return "";
        String trimmed = tabText.trim();
        return trimmed.startsWith("* ") ? trimmed.substring(2).trim() : trimmed;
    }

    static void showRenamePopup(Label labelAnchor, String seedName,
                                java.util.function.Consumer<String> onConfirm) {
        showRenamePopup(labelAnchor, seedName, 0, onConfirm);
    }

    /**
     * Shows a floating rename {@link Popup} anchored below {@code anchor}.
     *
     * <p>The popup is completely independent of the {@code TreeCell} lifecycle:
     * {@code updateItem} rebuilds cannot touch it, so there is no risk of the
     * editor being destroyed by a selection change or a view refresh triggered
     * between {@code MOUSE_PRESSED} and {@code MOUSE_RELEASED}.</p>
     *
     * <p>The popup is dismissed on ✓ / Enter (confirm), ✗ / Escape (cancel), or
     * when it auto-hides because the user clicks outside it.</p>
     *
     * @param seedName   the current (display) name to pre-fill the text field
     * @param onConfirm  called with the trimmed non-empty new name on confirm
     */

    static void showRenamePopup(Label labelAnchor, String seedName, double extraOffsetY,
                                java.util.function.Consumer<String> onConfirm) {
        Popup popup = new Popup();
        popup.setAutoHide(true);
        popup.setAutoFix(true);

        String seed = seedName == null ? "" : seedName.trim();
        if (seed.startsWith("* ")) seed = seed.substring(2).trim();

        // Match the text field width to the label so the popup feels "in place".
        double labelWidth = labelAnchor.getWidth();
        double tfWidth = Math.max(labelWidth, 180);

        TextField tf = new TextField(seed);
        tf.setPrefWidth(tfWidth);
        tf.setStyle(
                "-fx-background-color: #1a0428;" +
                        "-fx-text-fill: #cdfc04;" +
                        "-fx-border-color: #cdfc04;" +
                        "-fx-border-width: 1.5;" +
                        "-fx-border-radius: 4 0 0 4;" +
                        "-fx-background-radius: 4 0 0 4;" +
                        "-fx-font-size: 13px;" +
                        "-fx-padding: 4 8 4 8;"
        );

        Button confirmBtn = new Button("✓");
        confirmBtn.setStyle(
                "-fx-background-color: #1a0428;" +
                        "-fx-text-fill: #00cc44;" +
                        "-fx-border-color: #00cc44;" +
                        "-fx-border-width: 1.5;" +
                        "-fx-border-radius: 0;" +
                        "-fx-background-radius: 0;" +
                        "-fx-font-size: 13px;" +
                        "-fx-padding: 4 8 4 8;" +
                        "-fx-cursor: hand;"
        );
        Button cancelBtn = new Button("✗");
        cancelBtn.setStyle(
                "-fx-background-color: #1a0428;" +
                        "-fx-text-fill: #ff4040;" +
                        "-fx-border-color: #ff4040;" +
                        "-fx-border-width: 1.5;" +
                        "-fx-border-radius: 0 4 4 0;" +
                        "-fx-background-radius: 0 4 4 0;" +
                        "-fx-font-size: 13px;" +
                        "-fx-padding: 4 8 4 8;" +
                        "-fx-cursor: hand;"
        );

        HBox row = new HBox(0, tf, confirmBtn, cancelBtn);
        row.setStyle(
                "-fx-background-color: #1a0428;" +
                        "-fx-border-color: #cdfc04;" +
                        "-fx-border-width: 1.5;" +
                        "-fx-border-radius: 4;" +
                        "-fx-background-radius: 4;" +
                        "-fx-padding: 0;" +
                        "-fx-effect: dropshadow(gaussian, rgba(0,0,0,0.7), 8, 0, 0, 2);"
        );

        Runnable doConfirm = () -> {
            String newName = tf.getText() == null ? "" : tf.getText().trim();
            if (!newName.isEmpty()) {
                popup.hide();
                onConfirm.accept(newName);
            }
        };
        Runnable doCancel = () -> popup.hide();

        tf.setOnKeyPressed(e -> {
            if (e.getCode() == javafx.scene.input.KeyCode.ENTER) {
                e.consume();
                doConfirm.run();
            } else if (e.getCode() == javafx.scene.input.KeyCode.ESCAPE) {
                e.consume();
                doCancel.run();
            }
        });
        confirmBtn.setOnAction(e -> doConfirm.run());
        cancelBtn.setOnAction(e -> doCancel.run());

        popup.getContent().add(row);

        // Align the popup's top-left with the label's top-left so it sits
        // directly on top of the title it is replacing.
        Bounds screenBounds = labelAnchor.localToScreen(labelAnchor.getBoundsInLocal());
        if (screenBounds != null) {
            popup.show(labelAnchor.getScene().getWindow(),
                    screenBounds.getMinX() - 20,
                    screenBounds.getMinY() - 15 + extraOffsetY);
        } else {
            popup.show(labelAnchor.getScene().getWindow(), 100, 100);
        }

        tf.requestFocus();
        tf.selectAll();
    }

    // ── Inline-rename helpers ─────────────────────────────────────────────────

    /**
     * Shows a floating rename {@link Popup} overlaid on top of {@code labelAnchor}.
     *
     * <p>The popup is completely independent of the {@code TreeCell} lifecycle:
     * {@code updateItem} rebuilds cannot touch it, so there is no risk of the
     * editor being destroyed by a selection change or a view refresh triggered
     * between {@code MOUSE_PRESSED} and {@code MOUSE_RELEASED}.</p>
     *
     * @param labelAnchor the label whose position and width the popup should match
     * @param seedName    the current display name to pre-fill the text field
     * @param onConfirm   called with the trimmed non-empty new name on confirm
     */

    public static void shutdownImageLoadingExecutor() {
        CardImageLoader.shutdown();
    }

    private void updateCustomTriangle(boolean isExpanded) {
        String triangle = isExpanded ? "\u25BC" : "\u25B6";
        if (customTriangleLabel != null) customTriangleLabel.setText(triangle);
    }

    /**
     * Helper: determine whether the currently selected Tab is the My Collection tab.
     * Uses the TreeView ancestor to find a TabPane and checks the selected Tab text.
     * Returns true only when the selected tab's text equals "My Collection" (case-insensitive).
     */
    boolean isMyCollectionTabSelected() {
        try {
            Node node = getTreeView();
            while (node != null && !(node instanceof TabPane))
                node = node.getParent();
            if (node instanceof TabPane) {
                Tab sel = ((TabPane) node).getSelectionModel().getSelectedItem();
                if (sel != null) {
                    String cleanText = stripDirtyPrefix(sel.getText());
                    return cleanText.equalsIgnoreCase("My Collection");
                }
            }
        } catch (Exception ignored) {
        }
        return false;
    }



    /**
     * Helper: determine whether the currently selected Tab is the OuicheList tab.
     * Uses the TreeView ancestor to find a TabPane and checks the selected Tab text.
     * Returns true only when the selected tab's text equals "OuicheList" (case-insensitive).
     */
    boolean isOuicheListTabSelected() {
        try {
            Node node = getTreeView();
            while (node != null && !(node instanceof TabPane))
                node = node.getParent();
            if (node instanceof TabPane) {
                Tab sel = ((TabPane) node).getSelectionModel().getSelectedItem();
                if (sel != null) {
                    String cleanText = stripDirtyPrefix(sel.getText());
                    return cleanText.equalsIgnoreCase("OuicheList");
                }
            }
        } catch (Exception ignored) {
        }
        return false;
    }

    /**
     * Return a list of MenuItems representing sorting propositions for the given card.
     * Currently returns an empty list (no propositions). Later this method will compute
     * and return one or several actionable MenuItems.
     * <p>
     * Keep this method small and side-effect free; actions attached to returned MenuItems
     * can call into controller code to perform operations.
     */
    private List<MenuItem> getSortingPropositionsFor(Card card) {
        // Placeholder implementation: return empty list for now.
        // Later: compute proposals and return MenuItems with setOnAction handlers.
        return Collections.emptyList();
    }

    boolean isDecksAndCollectionsTabSelected() {
        try {
            Node node = getTreeView();
            while (node != null && !(node instanceof TabPane))
                node = node.getParent();
            if (node instanceof TabPane) {
                Tab sel = ((TabPane) node).getSelectionModel().getSelectedItem();
                if (sel != null) {
                    String cleanText = stripDirtyPrefix(sel.getText());
                    return cleanText.equalsIgnoreCase("Decks and Collections")
                            || cleanText.equalsIgnoreCase("Decks & Collections");
                }
            }
        } catch (Exception ignored) {
        }
        return false;
    }

    // ── OuicheList advancement stats helpers ──────────────────────────────────

    /**
     * Computes advancement stats for the given card list and returns a formatted
     * display string: {@code (missing/total - missingPrice€/totalPrice€ - pct%)}.
     * Returns an empty string if the list is null or empty.
     *
     * @param cardsList The list of card elements with ownership status.
     * @return The formatted advancement string, or {@code ""} if unavailable.
     */
    private String buildAdvancementLabel(List<CardElement> cardsList) {
        if (cardsList == null || cardsList.isEmpty()) {
            return "";
        }
        int totalCount = 0;
        int missingCount = 0;
        float missingPriceSum = 0f;
        float totalPriceSum = 0f;

        for (CardElement cardElement : cardsList) {
            if (cardElement == null || cardElement.getCard() == null) {
                continue;
            }
            totalCount++;
            boolean isMissing = cardElement.getOwnershipStatus() != OwnershipStatus.OWNED;
            float cardPrice = 0f;
            String rawPrice = cardElement.getCard().getPrice();
            if (rawPrice != null && !rawPrice.isEmpty()) {
                try {
                    cardPrice = PriceFormat.parse(rawPrice);
                } catch (NumberFormatException numberFormatException) {
                    logger.warn("Could not parse card price: {}", rawPrice);
                }
            }
            totalPriceSum += cardPrice;
            if (isMissing) {
                missingCount++;
                missingPriceSum += cardPrice;
            }
        }

        if (totalCount == 0) {
            return "";
        }
        int ownedCount = totalCount - missingCount;
        String ownedPct = PriceFormat.format1((ownedCount * 100f) / totalCount);
        String missingPriceFmt = PriceFormat.format2(missingPriceSum);
        String totalPriceFmt = PriceFormat.format2(totalPriceSum);
        return "(" + missingCount + "/" + totalCount
                + " - " + missingPriceFmt + "€/" + totalPriceFmt + "€"
                + " - " + ownedPct + "%)";
    }

    /**
     * Collects all {@link CardElement}s from a single {@link ThemeCollection}:
     * all cards in every linked deck followed by the collection's own cardsList.
     *
     * @param collection The ThemeCollection to collect cards from.
     * @return A flat list of all CardElements in the collection.
     */
    private List<CardElement> collectCardsFromCollection(
            ThemeCollection collection) {
        List<CardElement> allCards = new ArrayList<>();
        if (collection.getLinkedDecks() != null) {
            for (List<Deck> deckGroup : collection.getLinkedDecks()) {
                if (deckGroup == null) {
                    continue;
                }
                for (Deck deck : deckGroup) {
                    if (deck != null) {
                        allCards.addAll(deck.toList());
                    }
                }
            }
        }
        if (collection.getCardsList() != null) {
            allCards.addAll(collection.getCardsList());
        }
        return allCards;
    }

    /**
     * Builds an {@link HBox} title row with the item name on the left and the
     * advancement stats label pushed to the right via a flexible spring.
     * Used exclusively in the OuicheList detailed-mode tree.
     *
     * @param name  The display name (collection, deck, or section name).
     * @param stats The formatted stats string from {@link #buildAdvancementLabel}.
     * @return An HBox ready to be passed to {@link #setGraphic(Node)}.
     */
    private HBox buildOuicheListTitleRow(String name, String stats) {
        Label nameLabel = new Label(name);
        nameLabel.getStyleClass().add("tree-item-label");

        HBox spring = new HBox();
        HBox.setHgrow(spring, Priority.ALWAYS);

        Label statsLabel = new Label(stats);
        statsLabel.setStyle(
                "-fx-text-fill: #aaaaaa;"
                        + "-fx-font-size: 11px;"
                        + "-fx-padding: 0 4 0 0;");

        HBox titleRow = new HBox(6, nameLabel, spring, statsLabel);
        titleRow.setAlignment(Pos.CENTER_LEFT);
        return titleRow;
    }

    /**
     * A group's GridView is shared between the cells that render the group, so another cell can
     * take it away from this one, leaving this row without its cards.
     */
    private boolean hasLostItsGridView() {
        return cardGridView != null && cardGridView.getParent() != getGraphic();
    }

    @Override
    public void updateIndex(int index) {
        super.updateIndex(index);
        // TreeCell does not call updateItem again when its item is unchanged.
        if (lastRenderedGroup != null && hasLostItsGridView()) {
            updateItem(getItem(), isEmpty());
        }
    }

    @Override
    protected void layoutChildren() {
        super.layoutChildren();
        if (isVisible() && lastRenderedGroup != null && hasLostItsGridView()) {
            // Deferred: a graphic must not be replaced during a layout pass.
            Platform.runLater(() -> {
                if (isVisible() && lastRenderedGroup != null && hasLostItsGridView()) {
                    updateItem(getItem(), isEmpty());
                }
            });
        }
    }

    // ---------- Helpers for building proposals ----------

    @Override
    protected void updateItem(String itemName, boolean empty) {
        super.updateItem(itemName, empty);

        if (empty || itemName == null) {
            setText(null);
            setGraphic(null);
            getStyleClass().setAll("card-tree-cell");
            lastRenderedGroup = null;
            lastRenderedMissingSet = null;
            return;
        }

        TreeItem<String> treeItem = getTreeItem();
        if (treeItem instanceof DataTreeItem) {
            Object dataObject = ((DataTreeItem<?>) treeItem).getData();

            // Two possible data shapes:
            // 1) CardsGroup (normal)
            // 2) Map<String,Object> with "group" and "missing" keys (archetype group)
            CardsGroup group = null;
            Set<String> missingForThisGroup = null;

            if (dataObject instanceof CardsGroup) {
                group = (CardsGroup) dataObject;
            } else if (dataObject instanceof Map) {
                try {
                    @SuppressWarnings("unchecked")
                    Map<String, Object> map = (Map<String, Object>) dataObject;
                    Object groupValue = map.get("group");
                    Object missingValue = map.get("missing");
                    if (groupValue instanceof CardsGroup) {
                        group = (CardsGroup) groupValue;
                    }
                    if (missingValue instanceof Set) {
                        @SuppressWarnings("unchecked")
                        Set<String> castMissingSet = (Set<String>) missingValue;
                        missingForThisGroup = castMissingSet;
                    } else if (missingValue instanceof Collection) {
                        Set<String> collectedSet = new HashSet<>();
                        for (Object entry : (Collection<?>) missingValue) {
                            if (entry != null) {
                                collectedSet.add(entry.toString());
                            }
                        }
                        missingForThisGroup = collectedSet;
                    }
                } catch (Exception e) {
                    logger.debug("Failed to extract archetype map data", e);
                }
            }

            if (group != null) {
                CardGroupRegistry.repairStaleFilteredList(group);
                if (group == lastRenderedGroup && Objects.equals(missingForThisGroup, lastRenderedMissingSet)
                        && !hasLostItsGridView()) {
                    // Same group, same missing-set as last time this cell was actually
                    // rebuilt: the GridView already showing here is bound to this
                    // group's live ObservableList, so it already reflects whatever
                    // triggered this refresh. Nothing to rebuild.
                    logger.info("[PERF-DIAG] updateItem: skipped rebuild for group '{}' "
                                    + "(group identity {}, cell instance {})",
                            group.getName(), System.identityHashCode(group), System.identityHashCode(this));
                    return;
                }
                logger.info("[PERF-DIAG] updateItem: REBUILDING group '{}' (group identity {}, "
                                + "lastRenderedGroup identity {}, sameGroupIdentity={}, "
                                + "sameMissingSet={}, cell instance {})",
                        group.getName(), System.identityHashCode(group),
                        System.identityHashCode(lastRenderedGroup), group == lastRenderedGroup,
                        Objects.equals(missingForThisGroup, lastRenderedMissingSet),
                        System.identityHashCode(this));
                setText(null);
                setGraphic(null);
                getStyleClass().setAll("card-tree-cell");
                createCardsGroupCell(itemName, group, missingForThisGroup);
                lastRenderedGroup = group;
                lastRenderedMissingSet = missingForThisGroup;
                return;
            }

            lastRenderedGroup = null;
            lastRenderedMissingSet = null;
            setText(null);
            setGraphic(null);
            getStyleClass().setAll("card-tree-cell");

            if (dataObject instanceof CardElement) {
                buildCardElementCell((CardElement) dataObject);
            } else if (dataObject instanceof String && dataObject.equals("ROOT")) {
                Label label = new Label(itemName);
                label.getStyleClass().add("tree-root-label");
                setGraphic(label);

            } else if (dataObject instanceof ThemeCollection) {
                // ── Collection header row ──────────────────────────────────
                // Shown in the Decks & Collections and OuicheList tree.
                // Right-click: "Add Deck" + "Add Archetype"
                buildCollectionHeaderCell(itemName, (ThemeCollection) dataObject);

            } else if (dataObject instanceof Box) {
                // ── Box header — My Collection tab ────────────────────────
                buildBoxHeaderCell(itemName, (Box) dataObject);

            } else if (dataObject instanceof Deck) {
                // ── Deck header — Decks & Collections tab ─────────────────
                buildDeckHeaderCell(itemName, (Deck) dataObject);

            } else if ("ARCHETYPES_SECTION".equals(dataObject)) {
                // ── "Archetypes" section header ────────────────────────────
                // Right-click: "Add" (add a new archetype to this collection)
                buildArchetypesSectionHeaderCell(itemName);

            } else {
                // Default: plain label (section headers like "Decks", deck names, etc.)
                Label label = new Label(itemName);
                label.getStyleClass().add("tree-item-label");
                setGraphic(label);
            }
        } else {
            lastRenderedGroup = null;
            lastRenderedMissingSet = null;
            setText(null);
            setGraphic(null);
            getStyleClass().setAll("card-tree-cell");
            Label label = new Label(itemName);
            label.getStyleClass().add("tree-item-label");
            setGraphic(label);
        }
    }

    /**
     * Builds a leaf card-tile cell for a bare {@link CardElement} in the tree
     * (used for flat, non-grouped listings). Applies the same "needs sorting" /
     * "upgrade candidate" / "degraded copy" white or orange glow logic as the
     * mosaic grid cells, based on the missing-set / element-name metadata stored
     * in {@code cardGridView}'s userData by {@link #createCardsGroupCell}.
     */
    private void buildCardElementCell(CardElement cardElement) {
        HBox cardBox = new HBox(5);
        cardBox.setAlignment(Pos.CENTER_LEFT);

        ImageView imageView = new ImageView();
        imageView.setFitWidth(cardWidthProperty.get());
        imageView.setFitHeight(cardHeightProperty.get());
        imageView.setPreserveRatio(true);

        imageLoader.loadCardImage(cardElement, imageView);

        Label nameLabel = new Label(cardElement.getCard() == null ? "" : cardElement.getCard().getName_EN());
        nameLabel.setTextFill(javafx.scene.paint.Color.WHITE);

        cardBox.getChildren().addAll(imageView, nameLabel);

        // ----------------------------
        // Determine whether to apply the "unsorted" glow
        // ----------------------------
        boolean needsSorting = false;
        Set<String> missingSet = null;
        String elementNameFromUserData = null;
        try {
            // Retrieve userData from the GridView that was stored in createCardsGroupCell.
            Object userData = null;
            try {
                if (this.cardGridView != null) {
                    userData = this.cardGridView.getUserData();
                }
            } catch (Exception ignored) {
                userData = null;
            }

            if (userData instanceof Map) {
                @SuppressWarnings("unchecked")
                Map<String, Object> map = (Map<String, Object>) userData;
                Object missingSetValue = map.get("missingSet");
                if (missingSetValue instanceof Set) {
                    @SuppressWarnings("unchecked")
                    Set<String> castMissingSet = (Set<String>) missingSetValue;
                    missingSet = castMissingSet;
                } else if (missingSetValue instanceof Collection) {
                    Set<String> collectedSet = new HashSet<>();
                    for (Object entry : (Collection<?>) missingSetValue) {
                        if (entry != null) {
                            collectedSet.add(entry.toString());
                        }
                    }
                    missingSet = collectedSet;
                }
                Object elementNameValue = map.get("elementName");
                if (elementNameValue instanceof String) {
                    elementNameFromUserData = (String) elementNameValue;
                }
            } else if (userData instanceof Set) {
                @SuppressWarnings("unchecked")
                Set<String> castMissingSet = (Set<String>) userData;
                missingSet = castMissingSet;
            } else if (userData instanceof String) {
                elementNameFromUserData = (String) userData;
            }

            // If a missing set exists and indicates this card is missing, use that (archetype glow)
            if (missingSet != null && !missingSet.isEmpty()) {
                String konamiId = cardElement.getCard() == null ? null : cardElement.getCard().getKonamiId();
                String passCode = cardElement.getCard() == null ? null : cardElement.getCard().getPassCode();
                boolean missing = false;
                if (konamiId != null && missingSet.contains(konamiId)) {
                    missing = true;
                }
                if (!missing && passCode != null && missingSet.contains(passCode)) {
                    missing = true;
                }
                // fallback to legacy global set if needed (keeps previous behavior)
                if (!missing && (missingSet.isEmpty())) {
                    missing = CardGroupRegistry.LEGACY_GLOBAL_MISSING_SET.contains(konamiId)
                            || CardGroupRegistry.LEGACY_GLOBAL_MISSING_SET.contains(passCode);
                }
                needsSorting = missing;
            } else {
                // 2) No archetype missing-set -> sorting/upgrade check.
                // My Collection: check if needs sorting, then if upgrade.
                // D&C: already handled by isDegraded block below.
                String elementName = elementNameFromUserData;

                if (elementName != null && !elementName.trim().isEmpty() && isMyCollectionTabSelected()) {
                    try {
                        boolean genuinelyNeeded = Controller.CardSortingRules
                                .computeCardNeedsSorting(cardElement.getCard(), elementName);
                        if (genuinelyNeeded) {
                            needsSorting = true;
                        } else {
                            needsSorting = Controller.CardSortingRules
                                    .computeCardNeedsSortingWithUpgrade(cardElement, elementName);
                        }
                    } catch (Throwable t) {
                        needsSorting = false;
                    }
                } else {
                    needsSorting = false;
                }
            }
        } catch (Exception e) {
            logger.debug("Failed to compute/apply archetype/sorting decision", e);
            needsSorting = false;
        }

        // Degraded-in-deck check: orange glow when a better owned copy exists.
        // Only run on D&C tab (not My Collection) and only when not already glowing.
        boolean isDegraded = false;
        if (!needsSorting && elementNameFromUserData != null && !elementNameFromUserData.trim().isEmpty()
                && isDecksAndCollectionsTabSelected()) {
            try {
                isDegraded = Controller.CardQualityService
                        .isDegradedCopyInDeckOrCollection(cardElement, elementNameFromUserData);
            } catch (Throwable ignored) {
            }
        }

        // Apply glow if needed to the cardBox (keeps other visuals intact)
        if (needsSorting || isDegraded) {
            String glowColor = isDegraded ? "#EB9E34" : "#ffffff";
            double outerAlpha = isDegraded ? 0.35 : 0.22;
            DropShadow innerGlow = new DropShadow();
            innerGlow.setColor(javafx.scene.paint.Color.web(glowColor, 1.0));
            innerGlow.setOffsetX(0);
            innerGlow.setOffsetY(0);
            innerGlow.setRadius(4);
            innerGlow.setSpread(0.9);

            DropShadow outerGlow = new DropShadow();
            outerGlow.setColor(javafx.scene.paint.Color.web(glowColor, outerAlpha));
            outerGlow.setOffsetX(0);
            outerGlow.setOffsetY(0);
            outerGlow.setRadius(14);
            outerGlow.setSpread(0.12);

            outerGlow.setInput(innerGlow);
            cardBox.setEffect(outerGlow);
        } else {
            cardBox.setEffect(null);
        }

        setGraphic(cardBox);
    }

    /**
     * Builds the ThemeCollection header row shown in the Decks &amp; Collections and
     * OuicheList tree: plain label everywhere else, but on Decks &amp; Collections it
     * gets inline Rename/Save buttons and an "Add Deck" / "Add archetype" context
     * menu, and on OuicheList it shows the advancement stats row instead.
     */
    private void buildCollectionHeaderCell(String itemName, ThemeCollection themeCollection) {
        Label label = new Label(itemName);
        label.getStyleClass().add("tree-item-label");

        if (isDecksAndCollectionsTabSelected()) {
            HBox titleRow = new HBox(6, label);
            titleRow.setAlignment(Pos.CENTER_LEFT);
            HBox spring = new HBox();
            HBox.setHgrow(spring, Priority.ALWAYS);
            Button renameBtn = makeInlineActionButton("✎ Rename");
            Button saveBtn = makeInlineActionButton("💾 Save");
            titleRow.getChildren().addAll(spring, renameBtn, saveBtn);

            renameBtn.setOnAction(e -> showRenamePopup(label, label.getText(),
                    newName -> {
                        if (!DecksFolderUi.rename(themeCollection, newName)) {
                            return;
                        }
                        label.setText(newName);
                        UserInterfaceFunctions.markDirty(themeCollection);
                        UserInterfaceFunctions.triggerTabDirtyIndicatorUpdate();
                        UserInterfaceFunctions.refreshDecksAndCollectionsView();
                    }));

            saveBtn.setOnAction(e -> {
                try {
                    UserInterfaceFunctions.saveSingleDeckOrCollection(themeCollection);
                } catch (Exception ex) {
                    logger.error("Failed to save collection '{}'", themeCollection.getName(), ex);
                }
            });

            ContextMenu collectionContextMenu = NavigationContextMenuBuilder.styledContextMenu();
            MenuItem addDeckItem = NavigationContextMenuBuilder.makeItem("Add Deck");
            addDeckItem.setVisible(!themeCollection.isGlobal());
            collectionContextMenu.getItems().addAll(
                    addDeckItem,
                    NavigationContextMenuBuilder.makeItem("Add archetype")
            );
            titleRow.setOnContextMenuRequested(e -> {
                collectionContextMenu.show(titleRow, e.getScreenX(), e.getScreenY());
                e.consume();
            });
            setGraphic(titleRow);
        } else if (isOuicheListTabSelected()) {
            List<CardElement> collectionCards = collectCardsFromCollection(themeCollection);
            String stats = buildAdvancementLabel(collectionCards);
            setGraphic(buildOuicheListTitleRow(itemName, stats));
        } else {
            setGraphic(label);
        }
    }

    /**
     * Builds the Box header row shown in the My Collection tree: plain label
     * everywhere else, but on My Collection it gets an inline Rename button.
     */
    private void buildBoxHeaderCell(String itemName, Box box) {
        Label label = new Label(itemName);
        label.getStyleClass().add("tree-item-label");
        if (isMyCollectionTabSelected()) {
            HBox titleRow = new HBox(6, label);
            titleRow.setAlignment(Pos.CENTER_LEFT);
            HBox spring = new HBox();
            HBox.setHgrow(spring, Priority.ALWAYS);
            Button renameBtn = makeInlineActionButton("✎ Rename");
            titleRow.getChildren().addAll(spring, renameBtn);
            renameBtn.setOnAction(e -> showRenamePopup(label, label.getText(),
                    newName -> {
                        String raw = box.getName() == null ? "" : box.getName();
                        box.setName(CardNameUtils.rebuildDecoratedName(raw, newName, '='));
                        label.setText(newName);
                        UserInterfaceFunctions.markMyCollectionDirty();
                        UserInterfaceFunctions.triggerTabDirtyIndicatorUpdate();
                        UserInterfaceFunctions.refreshOwnedCollectionStructure();
                    }));
            setGraphic(titleRow);
        } else {
            setGraphic(label);
        }
    }

    /**
     * Builds the Deck header row shown in the Decks &amp; Collections tree: plain
     * label everywhere else, but on Decks &amp; Collections it gets inline
     * Sort/Rename/Save buttons, and on OuicheList it shows the advancement stats
     * row instead.
     */
    private void buildDeckHeaderCell(String itemName, Deck deck) {
        Label label = new Label(itemName);
        label.getStyleClass().add("tree-item-label");
        if (isDecksAndCollectionsTabSelected()) {
            HBox titleRow = new HBox(6, label);
            titleRow.setAlignment(Pos.CENTER_LEFT);
            HBox spring = new HBox();
            HBox.setHgrow(spring, Priority.ALWAYS);
            Button sortBtn = makeInlineActionButton("⇅ Sort");
            Button renameBtn = makeInlineActionButton("✎ Rename");
            Button saveBtn = makeInlineActionButton("💾 Save");
            Button clearBtn = makeInlineDestructiveActionButton("\uD83D\uDDD1 Clear");
            titleRow.getChildren().addAll(spring, sortBtn, renameBtn, saveBtn, clearBtn);

            // Sort: sorts Main Deck, Extra Deck and Side Deck using the
            // standard middle-pane ordering (CardElementSorter).
            sortBtn.setOnAction(e -> {
                boolean changed = false;
                for (String section : new String[]{"main", "extra", "side"}) {
                    CardsGroup sectionGroup = CardGroupRegistry.getDeckSectionGroup(deck, section);
                    if (sectionGroup == null) {
                        continue;
                    }
                    javafx.collections.ObservableList<CardElement> obs =
                            CardGroupRegistry.observableListFor(sectionGroup);
                    List<CardElement> sorted =
                            Utils.CardElementSorter.sorted(
                                    new ArrayList<>(obs));
                    obs.setAll(sorted);
                    changed = true;
                }
                if (changed) {
                    UserInterfaceFunctions.markDirty(deck);
                    UserInterfaceFunctions.triggerTabDirtyIndicatorUpdate();
                    UserInterfaceFunctions.refreshDecksAndCollectionsView();
                }
            });

            renameBtn.setOnAction(e -> showRenamePopup(label, label.getText(),
                    newName -> {
                        if (!DecksFolderUi.rename(deck, newName)) {
                            return;
                        }
                        label.setText(newName);
                        UserInterfaceFunctions.markDirty(deck);
                        UserInterfaceFunctions.triggerTabDirtyIndicatorUpdate();
                        UserInterfaceFunctions.refreshDecksAndCollectionsView();
                    }));
            saveBtn.setOnAction(e -> {
                try {
                    UserInterfaceFunctions.saveSingleDeckOrCollection(deck);
                } catch (Exception ex) {
                    logger.error("Failed to save deck '{}'", deck.getName(), ex);
                }
            });

            // Clear: empties Main Deck, Extra Deck and Side Deck (the same three
            // sections the Sort button above operates on), after confirmation
            // when the deck isn't already empty.
            clearBtn.setOnAction(e -> {
                if (!NavigationContextMenuBuilder.isDeckEmpty(deck)
                        && !NavigationContextMenuBuilder.confirmClear("deck")) {
                    return;
                }
                boolean changed = false;
                for (String section : new String[]{"main", "extra", "side"}) {
                    CardsGroup sectionGroup = CardGroupRegistry.getDeckSectionGroup(deck, section);
                    if (sectionGroup == null) {
                        continue;
                    }
                    javafx.collections.ObservableList<CardElement> obs =
                            CardGroupRegistry.observableListFor(sectionGroup);
                    if (obs.isEmpty()) {
                        continue;
                    }
                    List<CardElement> removedElements = new ArrayList<>(obs);
                    Map<CardElement, Integer> originalIndices = new IdentityHashMap<>();
                    for (int index = 0; index < removedElements.size(); index++) {
                        originalIndices.put(removedElements.get(index), index);
                    }
                    obs.clear();
                    CardGroupRegistry.notifyOuicheListOfGroupRemovals(sectionGroup, removedElements, originalIndices);
                    changed = true;
                }
                if (changed) {
                    UserInterfaceFunctions.markDirty(deck);
                    UserInterfaceFunctions.triggerTabDirtyIndicatorUpdate();
                    UserInterfaceFunctions.refreshDecksAndCollectionsView();
                }
            });
            setGraphic(titleRow);
        } else if (isOuicheListTabSelected()) {
            String stats = buildAdvancementLabel(deck.toList());
            setGraphic(buildOuicheListTitleRow(itemName, stats));
        } else {
            setGraphic(label);
        }
    }

    /**
     * Builds the "Archetypes" section header row. On Decks &amp; Collections it gets
     * an "Add" context-menu item for adding a new archetype to this collection.
     */
    private void buildArchetypesSectionHeaderCell(String itemName) {
        Label label = new Label(itemName);
        label.getStyleClass().add("tree-item-label");
        setGraphic(label);

        if (isDecksAndCollectionsTabSelected()) {
            ContextMenu archetypesSectionContextMenu = NavigationContextMenuBuilder.styledContextMenu();
            archetypesSectionContextMenu.getItems().add(
                    NavigationContextMenuBuilder.makeItem("Add")
            );
            label.setOnContextMenuRequested(e -> {
                archetypesSectionContextMenu.show(label, e.getScreenX(), e.getScreenY());
                e.consume();
            });
        }
    }

    /**
     * Inner-class helper: returns true when the grid view this cell belongs
     * to renders cards from an archetype group.
     * Reads the "isArchetype" flag stored in the GridView's userData map by
     * createCardsGroupCell().
     */
    boolean isInArchetypeGroup() {
        try {
            // CardGridCell (inner class) calls this through the outer CardTreeCell instance.
            // We access cardGridView which is a field of the outer CardTreeCell.
            if (cardGridView == null) return false;
            Object ud = cardGridView.getUserData();
            if (ud instanceof Map) {
                Object ia = ((Map<?, ?>) ud).get("isArchetype");
                return ia instanceof Boolean && (Boolean) ia;
            }
        } catch (Exception ignored) {
        }
        return false;
    }

    /**
     * Find the location string for a CardElement inside the given OwnedCardsCollection.
     * Returned format: "BoxName/GroupName@index" where BoxName and GroupName are sanitized
     * (remove '=' and '-') and index is the position inside the group's list.
     * <p>
     * This method is robust: it first tries to locate the exact same CardElement instance
     * (identity). If that fails (for example because the UI and the collection use different
     * object instances), it attempts to find the best matching CardElement by comparing:
     * - card identity (passCode / printCode / konamiId)
     * - CardElement metadata (specificArtwork, artwork, isOwned, dontRemove, isInDeck)
     * <p>
     * If multiple candidates remain, the first matching candidate is returned. Returns null
     * only if no matching element is found in the provided collection.
     */
    private String findElementLocation(CardElement target, OwnedCardsCollection owned) {
        if (target == null || owned == null || owned.getOwnedCollection() == null) return null;

        // Helper to compare two Card objects (same logic as cardsMatch)
        java.util.function.BiPredicate<Card, Card> sameCard =
                (a, b) -> {
                    if (a == null || b == null) return false;
                    if (a.getPassCode() != null && b.getPassCode() != null && a.getPassCode().equals(b.getPassCode()))
                        return true;
                    if (a.getPrintCode() != null && b.getPrintCode() != null && a.getPrintCode().equals(b.getPrintCode()))
                        return true;
                    if (a.getKonamiId() != null && b.getKonamiId() != null && a.getKonamiId().equals(b.getKonamiId()))
                        return true;
                    return false;
                };

        // Helper to compare CardElement metadata for a stronger match when identity differs
        java.util.function.BiPredicate<CardElement, CardElement> elementMetadataEquals = (a, b) -> {
            if (a == null || b == null) return false;
            boolean specificArtworkA = a.getSpecificArtwork() == null ? false : a.getSpecificArtwork();
            boolean specificArtworkB = b.getSpecificArtwork() == null ? false : b.getSpecificArtwork();
            if (specificArtworkA != specificArtworkB) return false;
            if (a.getArtwork() != b.getArtwork()) return false;
            boolean ownedA = a.getOwnershipStatus() == null ? false : a.getOwned();
            boolean ownedB = b.getOwnershipStatus() == null ? false : b.getOwned();
            if (ownedA != ownedB) return false;
            boolean isInDeckA = a.getIsInDeck() == null ? false : a.getIsInDeck();
            boolean isInDeckB = b.getIsInDeck() == null ? false : b.getIsInDeck();
            if (isInDeckA != isInDeckB) return false;
            boolean dontRemoveA = a.getDontRemove() == null ? false : a.getDontRemove();
            boolean dontRemoveB = b.getDontRemove() == null ? false : b.getDontRemove();
            if (dontRemoveA != dontRemoveB) return false;
            return true;
        };

        // 1) Try identity search first (fast and exact)
        for (Box box : owned.getOwnedCollection()) {
            if (box == null || box.getContent() == null) continue;
            String boxLabel = CardNameUtils.sanitize(box.getName());
            for (CardsGroup cardsGroup : box.getContent()) {
                if (cardsGroup == null) continue;
                List<CardElement> list = cardsGroup.getCardList();
                if (list == null) continue;
                for (int i = 0; i < list.size(); i++) {
                    CardElement cardElement = list.get(i);
                    if (cardElement == target) {
                        String groupLabel = CardNameUtils.sanitize(cardsGroup.getName());
                        return boxLabel + "/" + groupLabel + "@" + i;
                    }
                }
            }
        }

        // 2) If identity search failed, try to find by card identity + metadata
        Card targetCard = target.getCard();
        if (targetCard == null) return null;

        // Collect candidates that match by card identity
        List<FoundCandidate> candidates = new ArrayList<>();
        for (Box box : owned.getOwnedCollection()) {
            if (box == null || box.getContent() == null) continue;
            String boxLabel = CardNameUtils.sanitize(box.getName());
            for (CardsGroup cardsGroup : box.getContent()) {
                if (cardsGroup == null) continue;
                List<CardElement> list = cardsGroup.getCardList();
                if (list == null) continue;
                for (int i = 0; i < list.size(); i++) {
                    CardElement cardElement = list.get(i);
                    if (cardElement == null || cardElement.getCard() == null) continue;
                    if (sameCard.test(cardElement.getCard(), targetCard)) {
                        String groupLabel = CardNameUtils.sanitize(cardsGroup.getName());
                        candidates.add(new FoundCandidate(boxLabel, groupLabel, i, cardElement));
                    }
                }
            }
        }

        if (candidates.isEmpty()) return null;

        // 3) Prefer candidates that match metadata exactly
        for (FoundCandidate candidate : candidates) {
            if (elementMetadataEquals.test(candidate.element, target)) {
                return candidate.box + "/" + candidate.group + "@" + candidate.index;
            }
        }

        // 4) If none matched metadata exactly, return the first candidate that is not the same instance
        // (we already checked identity earlier, but keep defensive check)
        for (FoundCandidate candidate : candidates) {
            if (candidate.element != target) {
                return candidate.box + "/" + candidate.group + "@" + candidate.index;
            }
        }

        // 5) As a last resort, return the first candidate's location
        FoundCandidate candidate = candidates.get(0);
        return candidate.box + "/" + candidate.group + "@" + candidate.index;
    }

    // Small helper holder used by findElementLocation
    private static class FoundCandidate {
        final String box;
        final String group;
        final int index;
        final CardElement element;

        FoundCandidate(String box, String group, int index, CardElement element) {
            this.box = box;
            this.group = group;
            this.index = index;
            this.element = element;
        }
    }

    /**
     * Correct preferred height: uses the ACTUAL rendered row span
     * (cardHeight + 2×padding + verticalSpacing).
     */
    /**
     * Collects all Card objects from the entire TreeView in display order
     * (depth-first traversal, collecting only from CardsGroup nodes).
     * Enables SHIFT+click range selection that spans multiple groups/lists.
     */
    public static List<Card> collectAllCardsInTreeOrder(TreeItem<String> rootItem) {
        List<Card> allCards = new ArrayList<>();
        if (rootItem == null) return allCards;
        collectCardsRecursive(rootItem, allCards);
        return allCards;
    }

    /**
     * Collects all CardElement objects from the entire TreeView in display order.
     * Enables SHIFT+click range selection spanning multiple groups.
     */
    public static List<CardElement> collectAllElementsInTreeOrder(TreeItem<String> rootItem) {
        List<CardElement> allElements = new ArrayList<>();
        if (rootItem == null) return allElements;
        collectElementsRecursive(rootItem, allElements);
        return allElements;
    }

    private static void collectElementsRecursive(TreeItem<String> treeItem, List<CardElement> result) {
        if (treeItem == null) return;
        if (treeItem instanceof DataTreeItem) {
            Object data = ((DataTreeItem<?>) treeItem).getData();
            CardsGroup cardsGroup = null;
            if (data instanceof CardsGroup) {
                cardsGroup = (CardsGroup) data;
            } else if (data instanceof Map) {
                Object groupObj = ((Map<?, ?>) data).get("group");
                if (groupObj instanceof CardsGroup) cardsGroup = (CardsGroup) groupObj;
            }
            if (cardsGroup != null) {
                List<CardElement> cardList = cardsGroup.getCardList();
                if (cardList != null) result.addAll(cardList);
                return;
            }
        }
        for (TreeItem<String> child : treeItem.getChildren()) {
            collectElementsRecursive(child, result);
        }
    }

    public static void collectCardsRecursive(TreeItem<String> treeItem, List<Card> result) {
        if (treeItem == null) return;

        if (treeItem instanceof DataTreeItem) {
            Object data = ((DataTreeItem<?>) treeItem).getData();
            CardsGroup cardsGroup = null;
            if (data instanceof CardsGroup) {
                cardsGroup = (CardsGroup) data;
            } else if (data instanceof Map) {
                Object groupObj = ((Map<?, ?>) data).get("group");
                if (groupObj instanceof CardsGroup) {
                    cardsGroup = (CardsGroup) groupObj;
                }
            }
            if (cardsGroup != null) {
                List<CardElement> cardList = cardsGroup.getCardList();
                if (cardList != null) {
                    for (CardElement cardElement : cardList) {
                        if (cardElement != null && cardElement.getCard() != null) {
                            result.add(cardElement.getCard());
                        }
                    }
                }
                return; // Leaf group node — don't recurse into visual children
            }
        }
        for (TreeItem<String> child : treeItem.getChildren()) {
            collectCardsRecursive(child, result);
        }
    }

    /**
     * Returns true when this cell's TreeView has been tagged as the archetypes
     * tree view (via {@code getProperties().put("tabType", "ARCHETYPES")}).
     */
    private boolean isInArchetypesTreeView() {
        try {
            TreeView<?> tv = getTreeView();
            return tv != null && "ARCHETYPES".equals(tv.getProperties().get("tabType"));
        } catch (Exception ignored) {
        }
        return false;
    }



    /**
     * Build menu items for Decks and Collections proposals.
     * Each MenuItem label follows the requested format:
     * - CollectionName
     * - CollectionName/DeckName/Main Deck (or Extra/Side)
     */
    // ── Drop execution helpers (called from drag-drop handlers) ────────────────

    /**
     * After a RIGHT-pane drag-drop into a My Collection group, opens a
     * {@link CardEditPopup} for every newly-added element that has no printCode.
     *
     * <p>Popups are opened in reverse order so the <em>first</em> element's popup
     * ends up on top (the last {@code show()} call wins z-order).</p>
     *
     * @param newlyAddedElements the {@link CardElement}s just inserted, as returned by
     *                           {@link CardGroupRegistry#dropInsertIntoGroup(CardsGroup, int, List, List, List)}'s
     *                           output parameter — passed directly rather than re-derived,
     *                           since the drop's insertion position (a specific card, an
     *                           empty group, etc.) means the new elements are not reliably
     *                           at the tail of the group's list
     * @param sceneNode          any node currently in the scene, used to resolve the owner window
     */
    void openEditPopupsForNoPrintCode(
            List<CardElement> newlyAddedElements,
            Node sceneNode) {
        if (newlyAddedElements == null || newlyAddedElements.isEmpty()) return;

        // Resolve the window before any potential refresh.
        javafx.stage.Window ownerWindow = null;
        try {
            if (sceneNode != null && sceneNode.getScene() != null)
                ownerWindow = sceneNode.getScene().getWindow();
        } catch (Exception ignored) {
        }
        // Also try the CardTreeCell itself as a fallback.
        if (ownerWindow == null) {
            try {
                if (getScene() != null) ownerWindow = getScene().getWindow();
            } catch (Exception ignored) {
            }
        }
        final javafx.stage.Window finalOwner = ownerWindow;

        // Collect the elements that need a popup (no printCode), preserving order.
        List<CardElement> noPrintElements = new ArrayList<>();
        for (CardElement el : newlyAddedElements) {
            Card c = (el != null) ? el.getCard() : null;
            if (c != null && (c.getPrintCode() == null || c.getPrintCode().isBlank())) {
                noPrintElements.add(el);
            }
        }
        if (noPrintElements.isEmpty()) return;

        // Open in reverse order so the first element's popup is on top.
        for (int i = noPrintElements.size() - 1; i >= 0; i--) {
            CardElement el = noPrintElements.get(i);
            // finalOwner (not the recycled sceneNode) anchors the popup so it is
            // reliably owned by, and stacked above, the main window.
            Controller.MenuActionHandler.handleEditCardOwnedBy(el, finalOwner);
        }
    }

    /**
     * Create the visual cell for a CardsGroup.
     * <p>
     * If this group belongs to an archetype, the provided missingForThisGroup set is used.
     * If this group belongs to the "My Cards Collection" tree, compute a "to-sort" set
     * (cards that contain "Trap" in name_EN or "Piège" in name_FR) and set it as the GridView userData.
     */
    private void createCardsGroupCell(String itemName, CardsGroup group, Set<String> missingForThisGroup) {
        long createCardsGroupCellStartNanos = Utils.PerfLog.start();
        int cardCountForLogging = group.getCardList() == null ? 0 : group.getCardList().size();
        String rawGroupName = group.getName() == null ? "" : group.getName();
        boolean isArchetype;
        String displayName = rawGroupName;
        if (rawGroupName.startsWith(ARCHETYPE_MARKER)) {
            isArchetype = true;
            displayName = rawGroupName.substring(ARCHETYPE_MARKER.length());
        } else {
            isArchetype = false;
        }
        displayName = OwnedCardsCollection.extractName(displayName, '-');

        HBox hbox = buildGroupHeaderRow(group, displayName, isArchetype);

        VBox vBox = new VBox();
        vBox.getStyleClass().add("card-group-vbox");
        vBox.getChildren().add(hbox);

        // ── Card items: shared setup for both display modes ──────────────────────
        javafx.collections.ObservableList<CardElement> groupItems = CardGroupRegistry.observableListFor(group);
        javafx.collections.transformation.FilteredList<CardElement> filteredItems = null;
        java.lang.ref.WeakReference<javafx.collections.transformation.FilteredList<CardElement>> existingFilteredListRef =
                CardGroupRegistry.GROUP_FILTERED_LISTS.get(group);
        if (existingFilteredListRef != null) {
            javafx.collections.transformation.FilteredList<CardElement> existingFilteredList =
                    existingFilteredListRef.get();
            if (existingFilteredList != null && existingFilteredList.getSource() == groupItems) {
                filteredItems = existingFilteredList;
            }
        }
        if (filteredItems == null) {
            // No live FilteredList for this group yet — create one. A FilteredList
            // registers itself as a permanent listener on its source list and has no way
            // to detach itself, so creating a fresh one here on every rebuild (instead of
            // reusing the one above) would leave every discarded one still listening —
            // still paying its own predicate cost on every future add/remove to this
            // group — for as long as the group itself is reachable.
            filteredItems = new javafx.collections.transformation.FilteredList<>(groupItems);
            CardGroupRegistry.GROUP_FILTERED_LISTS.put(group, new java.lang.ref.WeakReference<>(filteredItems));
        }

        // TEMPORARY diagnostic (see DIAGNOSTIC_FILTERED_LIST_REBUILD_COUNTS javadoc): confirm
        // the reuse path above is actually taken at runtime, and track cell-instance churn.
        int rebuildCountForThisGroup = DIAGNOSTIC_FILTERED_LIST_REBUILD_COUNTS
                .computeIfAbsent(group, ignoredGroup -> new java.util.concurrent.atomic.AtomicInteger(0))
                .incrementAndGet();
        Set<Integer> cellInstanceIdsForThisGroup = DIAGNOSTIC_CELL_INSTANCE_IDS_SEEN
                .computeIfAbsent(group, ignoredGroup -> java.util.concurrent.ConcurrentHashMap.newKeySet());
        boolean isNewCellInstanceForThisGroup =
                cellInstanceIdsForThisGroup.add(System.identityHashCode(this));
        logger.info("[PERF-DIAG] createCardsGroupCell: rebuild #{} for group '{}' "
                        + "(group identity {}, cell instance {}, new cell instance for this group: {}, "
                        + "distinct cell instances seen for this group: {}, reused existing FilteredList: {})",
                rebuildCountForThisGroup, group.getName(), System.identityHashCode(group),
                System.identityHashCode(this), isNewCellInstanceForThisGroup, cellInstanceIdsForThisGroup.size(),
                existingFilteredListRef != null && existingFilteredListRef.get() == filteredItems);

        filteredItems.setPredicate(CardGroupRegistry.buildCombinedPredicate(CardGroupRegistry.activeMiddleFilter));

        boolean useListMode = isOuicheListTabSelected()
                && Controller.OuicheListController.isDetailedListMode();

        if (useListMode) {
            // ── List mode (OuicheList tab only) ──────────────────────────────────
            // One bordered row per card.  MISSING → white border.
            // OWNED_SUBSTANDARD → red border + required condition / rarity.
            // OWNED → grayed (hideOwned filter already removes them when active).
            VBox listBox = buildListModeGroupContent(filteredItems);
            vBox.getChildren().add(listBox);
        } else {
            // ── Mosaic (grid) mode — default for all tabs ────────────────────────
            GridView<CardElement> grid = buildMosaicModeGroupContent(
                    group, filteredItems, isArchetype, displayName, missingForThisGroup);
            vBox.getChildren().add(grid);
            VBox.setVgrow(grid, Priority.ALWAYS);
        } // end mosaic branch

        setGraphic(vBox);

        // For Decks & Collections tab only; different menu per group type.
        wireGroupHeaderContextMenu(hbox, isArchetype);

        Utils.PerfLog.stage(logger, "createCardsGroupCell: rebuilt group '" + rawGroupName
                + "' (" + cardCountForLogging + " cards)", createCardsGroupCellStartNanos);
    }

    /**
     * Builds the group-title row: the collapse/expand triangle, the display-name
     * label, and (context-dependent) an inline "Rename" button on the My Collection
     * tab or a "Sort" button for the "Cards"/"Cards not to add" groups on the
     * Decks &amp; Collections tab.
     */
    private HBox buildGroupHeaderRow(CardsGroup group, String displayName, boolean isArchetype) {
        HBox hbox = new HBox();
        hbox.getStyleClass().add("card-group-hbox");
        hbox.setSpacing(5);

        customTriangleLabel = new Label();
        customTriangleLabel.getStyleClass().add("custom-triangle-label");
        customTriangleLabel.setMinWidth(15);
        customTriangleLabel.setAlignment(Pos.CENTER);

        Label label = new Label(displayName);
        label.getStyleClass().add("card-group-label");

        hbox.getChildren().addAll(customTriangleLabel, label);

        // ── Rename button for CardsGroup titles in the My Collection tab ──────
        if (!isArchetype && isMyCollectionTabSelected()) {
            HBox spring = new HBox();
            HBox.setHgrow(spring, Priority.ALWAYS);
            Button renameBtn = makeInlineActionButton("✎ Rename");
            final CardsGroup capturedGroup = group;
            renameBtn.setOnAction(e -> showRenamePopup(label, label.getText(), 4,
                    newName -> {
                        String raw = capturedGroup.getName() == null ? "" : capturedGroup.getName();
                        capturedGroup.setName(CardNameUtils.rebuildDecoratedName(raw, newName, '-'));
                        label.setText(newName);
                        UserInterfaceFunctions.markMyCollectionDirty();
                        UserInterfaceFunctions.triggerTabDirtyIndicatorUpdate();
                        UserInterfaceFunctions.refreshOwnedCollectionStructure();
                    }));
            hbox.getChildren().addAll(spring, renameBtn);
        }

        // ── Sort button for "Cards" and "Cards not to add" in the D&C tab ─────
        // Placed to the far right of the group title; only shown for those two
        // group names — not for archetype groups (read-only) or deck sections
        // (sorted via the Deck header Sort button instead).
        if (!isArchetype
                && isDecksAndCollectionsTabSelected()
                && ("Cards".equals(displayName) || "Cards not to add".equals(displayName))) {
            HBox sortSpring = new HBox();
            HBox.setHgrow(sortSpring, Priority.ALWAYS);
            Button sortBtn = makeInlineActionButton("⇅ Sort");
            Button clearBtn = makeInlineDestructiveActionButton("\uD83D\uDDD1 Clear");
            final CardsGroup capturedGroup = group;
            sortBtn.setOnAction(e -> {
                javafx.collections.ObservableList<CardElement> obs =
                        CardGroupRegistry.observableListFor(capturedGroup);
                List<CardElement> sorted =
                        Utils.CardElementSorter.sorted(
                                new ArrayList<>(obs));
                obs.setAll(sorted);
                CardGroupRegistry.markDirtyAndRefreshForGroup(capturedGroup);
            });

            // Clear: empties this group's card list (Cards / Cards not to add),
            // after confirmation when it isn't already empty.
            clearBtn.setOnAction(e -> {
                if (!NavigationContextMenuBuilder.isCategoryEmpty(capturedGroup)
                        && !NavigationContextMenuBuilder.confirmClear("list")) {
                    return;
                }
                javafx.collections.ObservableList<CardElement> obs =
                        CardGroupRegistry.observableListFor(capturedGroup);
                if (obs.isEmpty()) {
                    return;
                }
                List<CardElement> removedElements = new ArrayList<>(obs);
                Map<CardElement, Integer> originalIndices = new IdentityHashMap<>();
                for (int index = 0; index < removedElements.size(); index++) {
                    originalIndices.put(removedElements.get(index), index);
                }
                obs.clear();
                CardGroupRegistry.notifyOuicheListOfGroupRemovals(capturedGroup, removedElements, originalIndices);
                CardGroupRegistry.markDirtyAndRefreshForGroup(capturedGroup);
            });

            hbox.getChildren().addAll(sortSpring, sortBtn, clearBtn);
        }

        return hbox;
    }

    /**
     * Builds the OuicheList detailed-list-mode content: one bordered row per card
     * (white border = missing, red border = owned but substandard condition/rarity,
     * grayed = fully owned), wired to the collapse/expand triangle.
     */
    private VBox buildListModeGroupContent(
            javafx.collections.transformation.FilteredList<CardElement> filteredItems) {
        VBox listBox = new VBox(4);
        listBox.setPadding(new Insets(5));
        listBox.setStyle("-fx-background-color: #121216;");

        for (CardElement cardElement : filteredItems) {
            if (cardElement == null || cardElement.getCard() == null) {
                continue;
            }

            OwnershipStatus status = cardElement.getOwnershipStatus();
            boolean isOwned = status == OwnershipStatus.OWNED;
            boolean isSubstandard = status == OwnershipStatus.OWNED_SUBSTANDARD;

            String borderColor = isSubstandard ? "#FF3333" : "white";

            HBox row = new HBox(8);
            row.setPadding(new Insets(4, 6, 4, 6));
            row.setAlignment(Pos.CENTER_LEFT);
            row.setStyle(
                    "-fx-border-color: " + borderColor + "; "
                            + "-fx-border-width: 1; "
                            + "-fx-border-radius: 4; "
                            + "-fx-background-radius: 4; "
                            + "-fx-background-color: #08080A;");

            // Thumbnail
            ImageView img = new ImageView();
            img.setFitWidth(40.0);
            img.setFitHeight(58.0);
            img.setPreserveRatio(true);

            imageLoader.loadCardImage(cardElement, img);

            // Grayscale for fully-owned cards
            if (isOwned) {
                ColorAdjust grayscale = new ColorAdjust();
                grayscale.setSaturation(-0.7);
                grayscale.setBrightness(-0.5);
                img.setEffect(grayscale);
            }

            // Names + quality requirements
            VBox namesBox = new VBox(2);
            HBox.setHgrow(namesBox, Priority.ALWAYS);
            namesBox.setAlignment(Pos.CENTER_LEFT);

            String nameEN = cardElement.getCard().getName_EN();
            String nameFR = cardElement.getCard().getName_FR();
            String displayNameText = (nameEN != null && !nameEN.isEmpty()) ? nameEN
                    : (nameFR != null ? nameFR : "");
            Label nameLabel = new Label(displayNameText);
            nameLabel.setStyle("-fx-text-fill: "
                    + (isOwned ? "#888888" : "white")
                    + "; -fx-font-size: 12;");
            nameLabel.setWrapText(true);
            namesBox.getChildren().add(nameLabel);

            if (isSubstandard) {
                CardCondition condition = cardElement.getCondition();
                CardRarity rarity = cardElement.getRarity();
                if (condition != null) {
                    Label condLabel = new Label(
                            "Required condition: " + condition.getDisplayName());
                    condLabel.setStyle("-fx-text-fill: #EB9E34; -fx-font-size: 11;");
                    namesBox.getChildren().add(condLabel);
                }
                if (rarity != null) {
                    Label rarLabel = new Label(
                            "Required rarity: " + rarity.getDisplayName());
                    rarLabel.setStyle("-fx-text-fill: #EB9E34; -fx-font-size: 11;");
                    namesBox.getChildren().add(rarLabel);
                }
            }

            row.getChildren().addAll(img, namesBox);
            listBox.getChildren().add(row);
        }

        this.cardGridView = null;
        customTriangleLabel.setOnMouseClicked(event -> {
            boolean isExpanded = !listBox.isVisible();
            listBox.setVisible(isExpanded);
            listBox.setManaged(isExpanded);
            updateCustomTriangle(isExpanded);
            event.consume();
        });
        listBox.setVisible(true);
        listBox.setManaged(true);
        updateCustomTriangle(true);

        return listBox;
    }

    /**
     * Builds the mosaic (grid) mode content — the default display for all tabs.
     * Wires the GridView's userData (missing-set/artwork/element-name metadata used
     * by {@link CardGridCell#updateItem}), the height-adjustment listeners, the
     * collapse/expand triangle, and the between-card drop target for the gaps the
     * per-cell drop target ({@link CardGridCell}) doesn't cover.
     */
    private GridView<CardElement> buildMosaicModeGroupContent(
            CardsGroup group,
            javafx.collections.transformation.FilteredList<CardElement> filteredItems,
            boolean isArchetype,
            String displayName,
            Set<String> missingForThisGroup) {
        // Reuse an existing live GridView for this group instead of creating a fresh one on
        // every rebuild. A GridView, like FilteredList a few lines up, registers itself as a
        // permanent listener on whatever items list it's given via setItems() and has no way
        // to detach itself -- so creating a fresh one here on every rebuild, all pointed at the
        // same reused filteredItems, would leave every discarded GridView still listening
        // (and still reachable, since its own listener closure keeps it alive) for as long as
        // the group's FilteredList is reachable. That's exactly why observableList.add() got
        // progressively slower over a scanning session: every add had to notify every GridView
        // ever built for that group, not just the one currently on screen.
        GridView<CardElement> reusedGrid = null;
        java.lang.ref.WeakReference<GridView<CardElement>> existingGridRef =
                CardGroupRegistry.GROUP_GRID_VIEWS.get(group);
        String gridReuseOutcome;
        if (existingGridRef == null) {
            gridReuseOutcome = "no registry entry";
        } else {
            GridView<CardElement> existingGrid = existingGridRef.get();
            if (existingGrid == null) {
                gridReuseOutcome = "registry entry GC'd";
            } else if (existingGrid.getItems() != filteredItems) {
                gridReuseOutcome = "registry entry points at a different FilteredList";
            } else {
                reusedGrid = existingGrid;
                gridReuseOutcome = "reused";
                // A reused grid may still be parented under a previous rebuild's now-discarded
                // VBox -- JavaFX throws if a Node already has a parent when added to a new one.
                javafx.scene.Parent oldParent = reusedGrid.getParent();
                if (oldParent instanceof javafx.scene.layout.Pane oldParentPane) {
                    oldParentPane.getChildren().remove(reusedGrid);
                }
            }
        }
        // TEMPORARY diagnostic, paired with the createCardsGroupCell log a few lines up: unlike
        // the FilteredList reuse check there, this one had no visibility into whether it's
        // actually succeeding at runtime, or -- if not -- which of its three failure modes is
        // responsible. Remove alongside the other [PERF-DIAG] instrumentation once that's
        // confirmed.
        logger.info("[PERF-DIAG] buildMosaicModeGroupContent: GridView reuse for group '{}' "
                        + "(group identity {}): {}",
                group.getName(), System.identityHashCode(group), gridReuseOutcome);
        // Effectively-final for the lambdas captured further down this method (drag handlers,
        // the triangle click handler) -- assigned exactly once, here.
        final GridView<CardElement> grid = reusedGrid != null ? reusedGrid : new GridView<>();
        if (!grid.getStyleClass().contains("card-grid-view")) {
            grid.getStyleClass().add("card-grid-view");
        }
        // Resetting the cell factory forces ControlsFX to discard and reconstruct every
        // existing GridCell for this GridView -- even when the GridView object, its
        // FilteredList, and every item in it are all unchanged. That used to happen on every
        // single call, which is the main reason a group could get its CardGridCells rebuilt
        // far more often than its actual card count changed.
        //
        // It's only actually needed when a DIFFERENT CardTreeCell instance now owns this row:
        // a full displayDecksAndCollections() rebuild (still happens for structural changes and
        // the Deck-owner fallback -- see
        // DecksCollectionsController#refreshDecksAndCollectionsContentForAffectedOwners)
        // discards the whole TreeView and hands this group's GridView to a brand-new
        // CardTreeCell. Without resetting the factory in that case, existing CardGridCells
        // would keep referencing the orphaned old CardTreeCell as their `outer` -- and since an
        // orphaned cell's getTreeView() returns null, every outer.isXxxTabSelected() check would
        // silently start returning false, breaking glow computation and context-menu selection
        // for every card in that group without an exception ever being thrown.
        //
        // The common case now -- a plain card-level edit refreshed in place by the scoped path
        // above -- reuses both the GridView AND the same CardTreeCell instance that already
        // owns it, so this correctly skips the reset.
        if (grid.getProperties().get("ownerCardTreeCell") != this) {
            grid.setCellFactory(gridView -> new CardGridCell(this));
            grid.getProperties().put("ownerCardTreeCell", this);
        }
        CardGroupRegistry.GROUP_GRID_VIEWS.put(group, new java.lang.ref.WeakReference<>(grid));
        grid.setItems(filteredItems);
        grid.cellWidthProperty().bind(cardWidthProperty);
        grid.cellHeightProperty().bind(cardHeightProperty);
        grid.setHorizontalCellSpacing(6);
        grid.setVerticalCellSpacing(6);
        grid.setPadding(new Insets(5));
        grid.prefWidthProperty().bind(getTreeView().widthProperty().subtract(50));

        /*
         * Store a Map as userData so the renderer has both pieces of information:
         *  - "missingSet" : Set<String> (may be empty or null)
         *  - "elementName": String (displayName)
         *
         * This preserves the archetype missing-set behavior (used by Decks & Collections / Archetypes)
         * while also providing the element name for My Collection compute logic.
         */
        Set<String> missingArtworkSet = CardGroupRegistry.MISSING_ARTWORK_SETS.get(group);

        Map<String, Object> userData = new HashMap<>();
        userData.put("missingSet", missingForThisGroup == null ? Collections.emptySet() : missingForThisGroup);
        userData.put("elementName", displayName);
        userData.put("isArchetype", isArchetype);
        userData.put("missingArtworkSet", missingArtworkSet == null ? Collections.emptySet() : missingArtworkSet);
        userData.put("hideOwnedCards", Controller.OuicheListController.isHideOwnedCardsEnabled());
        grid.setUserData(userData);

        this.cardGridView = grid;

        // Initial call: best-effort using prefWidth (grid not yet laid out)
        adjustGridViewHeight(group);
        // Deferred correction: re-runs after the first layout pass when grid.getWidth() is valid
        Platform.runLater(() -> adjustGridViewHeight(group));

        // Listeners: deferred so grid.getWidth() reflects the new size after layout.
        // Detach the previous rebuild's pair first — covers the common case where this same
        // instance is simply being rebuilt for a new group. Wrapping in WeakChangeListener
        // covers the other case: TreeView creating more CardTreeCell instances than it ends
        // up needing (seen during initial population) and discarding the extras without ever
        // calling this method on them again, which would otherwise leave their listener pair
        // permanently attached to the shared cardWidthProperty / treeView.widthProperty() —
        // a leaked listener fires (and reschedules an adjustGridViewHeight call) on every
        // future width-affecting change for the rest of the session, not just once.
        if (attachedCardWidthWeakListener != null) {
            cardWidthProperty.removeListener(attachedCardWidthWeakListener);
        }
        if (attachedTreeWidthWeakListener != null) {
            getTreeView().widthProperty().removeListener(attachedTreeWidthWeakListener);
        }
        // Either property changing can change how many columns fit and therefore every
        // currently-rendered group's row count, not just this cell's own group — so both
        // listeners route through the shared, single-flight sweep in CardGroupRegistry instead
        // of each independently scheduling its own Platform.runLater and recomputing just its
        // own group. See CardGroupRegistry#scheduleWidthTriggeredHeightResync for why that
        // collapses what used to be one dispatch per currently-realized cell into one dispatch
        // (and one pass over every live group) per pulse.
        cardWidthRebuildListener = (obs, oldVal, newVal) -> CardGroupRegistry.scheduleWidthTriggeredHeightResync();
        treeWidthRebuildListener = (obs, oldVal, newVal) -> CardGroupRegistry.scheduleWidthTriggeredHeightResync();
        attachedCardWidthWeakListener = new javafx.beans.value.WeakChangeListener<>(cardWidthRebuildListener);
        attachedTreeWidthWeakListener = new javafx.beans.value.WeakChangeListener<>(treeWidthRebuildListener);
        cardWidthProperty.addListener(attachedCardWidthWeakListener);
        getTreeView().widthProperty().addListener(attachedTreeWidthWeakListener);

        customTriangleLabel.setOnMouseClicked(event -> {
            boolean isExpanded = !grid.isVisible();
            grid.setVisible(isExpanded);
            grid.setManaged(isExpanded);
            updateCustomTriangle(isExpanded);
            event.consume();
        });
        grid.setVisible(true);
        grid.setManaged(true);
        updateCustomTriangle(true);

        // ── GridView drop target: between-card gaps ───────────────────────────────
        // The wrapper inside each CardGridCell consumes card-level events; the
        // GridView only receives events that land in gaps between or below cards.
        grid.setOnDragOver(event -> {
            if (!isArchetype
                    && event.getDragboard().hasString()
                    && Controller.DragDropManager.getDragSourcePane() != null) {
                event.acceptTransferModes(javafx.scene.input.TransferMode.MOVE);
            }
            event.consume();
        });

        grid.setOnDragDropped(event -> {
            if (isArchetype) {
                event.setDropCompleted(false);
                event.consume();
                return;
            }

            // wrapper.setOnDragDropped fires first (child before parent).
            // If it handled the drop it sets CardGroupRegistry.dropHandledByCell = true.
            // Consume the flag immediately so it never persists past this point.
            if (CardGroupRegistry.dropHandledByCell) {
                CardGroupRegistry.dropHandledByCell = false; // always reset so next drag starts clean
                event.setDropCompleted(true);
                event.consume();
                return;
            }

            int insertionIndex = GridViewSizer.computeGapInsertionIndex(
                    grid, group, event.getX(), event.getY());
            if (insertionIndex < 0) {
                // Click is outside the card rows — treat as append
                insertionIndex = group.getCardList() == null ? 0 : group.getCardList().size();
            }

            String srcPane = Controller.DragDropManager.getDragSourcePane();
            if (srcPane == null) {
                event.setDropCompleted(false);
                event.consume();
                return;
            }

            boolean isMiddle = "MIDDLE".equals(srcPane);

            // OuicheList tab groups are an ephemeral, deep-copied mirror of the real Decks &
            // Collections model (see CardGroupRegistry.resolveRealGroupForOuicheListGroup).
            // Redirect the drop to the real counterpart group so the mutation lands on the
            // real model; the existing notify pipeline below then re-syncs the OuicheList's
            // own display automatically.
            CardsGroup realGroup = CardGroupRegistry.resolveRealGroupForOuicheListGroup(group);
            CardsGroup effectiveGroup = realGroup != null ? realGroup : group;

            // Capture move context so OuicheList notifications can be fired after
            // D&C rebuilds are queued (ensuring correct runLater ordering), mirroring
            // CardGridCell's wrapper.setOnDragDropped handling of the same gesture.
            Set<CardsGroup> moveSourceGroups = null;
            List<CardElement> movedElements = null;
            Map<CardElement, CardsGroup> originalGroupByElement = null;
            Map<CardElement, Integer> originalIndices = Map.of();

            if (isMiddle) {
                List<CardElement> srcElements =
                        new ArrayList<>(Controller.DragDropManager.getDraggedElements());
                if (realGroup != null) {
                    List<CardElement> realSrcElements = new ArrayList<>();
                    for (CardElement ephemeralElement : srcElements) {
                        CardElement realElement =
                                CardGroupRegistry.resolveRealElementForOuicheListElement(ephemeralElement);
                        if (realElement != null) {
                            realSrcElements.add(realElement);
                        }
                    }
                    if (realSrcElements.isEmpty()) {
                        event.setDropCompleted(false);
                        event.consume();
                        return;
                    }
                    srcElements = realSrcElements;
                }
                // Capture each element's ORIGINAL group before dropInsertIntoGroup relocates
                // it -- the OuicheList removal notifications below are fired once per source
                // group, and each such call must only be given the subset of elements that
                // actually came from that particular group (see the filtering a few lines
                // down), not the whole multi-select batch regardless of origin.
                originalGroupByElement = new HashMap<>();
                for (CardElement srcElement : srcElements) {
                    CardsGroup originGroup = CardGroupRegistry.findGroupForCardElement(srcElement);
                    if (originGroup != null) {
                        originalGroupByElement.put(srcElement, originGroup);
                    }
                }
                originalIndices = CardGroupRegistry.captureOriginalIndices(srcElements);
                Set<CardsGroup> srcGroups =
                        CardGroupRegistry.dropInsertIntoGroup(effectiveGroup, insertionIndex, srcElements, null);
                moveSourceGroups = srcGroups;
                movedElements = srcElements;
                // effectiveGroup (the destination) is marked dirty unconditionally below. For a
                // same-group reorder, dropInsertIntoGroup reports effectiveGroup itself as a
                // modified source group, so it is skipped here to avoid marking it dirty twice
                // and queuing two full Decks & Collections rebuilds for a single drop.
                for (CardsGroup sourceGroup : srcGroups) {
                    if (sourceGroup != effectiveGroup) {
                        CardGroupRegistry.markDirtyAndRefreshForGroup(sourceGroup);
                    }
                }
            } else {
                List<Card> srcCards =
                        new ArrayList<>(Controller.DragDropManager.getDraggedCards());
                List<CardElement> newlyAddedElements = new ArrayList<>();
                CardGroupRegistry.dropInsertIntoGroup(
                        effectiveGroup, insertionIndex, null, srcCards, newlyAddedElements);
                // My Collection only: open edit popup for cards dropped without a printCode.
                if (isMyCollectionTabSelected()) {
                    openEditPopupsForNoPrintCode(newlyAddedElements, this);
                }
            }
            CardGroupRegistry.markDirtyAndRefreshForGroup(effectiveGroup);

            // OuicheList MOVE notifications: fired AFTER markDirtyAndRefreshForGroup so
            // the D&C rebuild is already queued before the OuicheList rebuild is queued.
            // A move across groups = removal from source + addition to target.
            // A pure intra-group reorder (every element's source group is this same
            // target group) repositions the matching slot instead.
            if (moveSourceGroups != null && movedElements != null) {
                final List<CardElement> capturedMoved = movedElements;
                final Map<CardElement, CardsGroup> capturedOriginalGroups =
                        originalGroupByElement != null ? originalGroupByElement : Map.of();
                final Map<CardElement, Integer> capturedOriginalIndices = originalIndices;
                final CardsGroup capturedEffectiveGroup = effectiveGroup;
                boolean anyCrossGroup = moveSourceGroups.stream()
                        .anyMatch(sourceGroup -> sourceGroup != capturedEffectiveGroup);
                if (anyCrossGroup) {
                    for (CardsGroup sourceGroup : moveSourceGroups) {
                        if (sourceGroup != capturedEffectiveGroup) {
                            // Only notify with the elements that actually originated from
                            // THIS source group -- a multi-select drag can span several
                            // source groups at once, and passing the whole batch to each
                            // one would make onDeckCardRemoved hunt for value-matching
                            // slots that were never really in that group.
                            List<CardElement> elementsFromThisSource = new ArrayList<>();
                            for (CardElement movedElement : capturedMoved) {
                                if (sourceGroup.equals(capturedOriginalGroups.get(movedElement))) {
                                    elementsFromThisSource.add(movedElement);
                                }
                            }
                            if (!elementsFromThisSource.isEmpty()) {
                                CardGroupRegistry.notifyOuicheListOfGroupRemovals(
                                        sourceGroup, elementsFromThisSource, capturedOriginalIndices);
                            }
                        }
                    }
                    CardGroupRegistry.notifyOuicheListOfGroupAdditions(capturedEffectiveGroup, capturedMoved);
                } else if (moveSourceGroups.size() == 1 && moveSourceGroups.contains(capturedEffectiveGroup)) {
                    CardGroupRegistry.notifyOuicheListOfGroupReorder(
                            capturedEffectiveGroup, capturedMoved, capturedOriginalIndices);
                }
            }
            event.setDropCompleted(true);
            event.consume();
        });

        return grid;
    }

    /**
     * Wires the group-title right-click menu: only active on Decks &amp; Collections,
     * and only offers anything for archetype group headers ("Remove").
     */
    private void wireGroupHeaderContextMenu(HBox hbox, boolean isArchetype) {
        hbox.setOnContextMenuRequested(event -> {
            if (!isDecksAndCollectionsTabSelected()) {
                event.consume();
                return;
            }

            ContextMenu headerContextMenu;

            if (isArchetype) {
                // Archetype group header  →  "Remove" (red + trash icon)
                headerContextMenu = NavigationContextMenuBuilder.styledContextMenu();
                headerContextMenu.getItems().add(NavigationContextMenuBuilder.makeRemoveItem());
            } else {
                // Regular group header (Cards, Main Deck, etc.) — no menu for now
                event.consume();
                return;
            }

            headerContextMenu.show(hbox, event.getScreenX(), event.getScreenY());
            event.consume();
        });
    }


    private void adjustGridViewHeight(CardsGroup group) {
        if (cardGridView == null) return;
        // TEMPORARY diagnostic (see DIAGNOSTIC_LAST_HEIGHT_ADJUST_MILLIS javadoc): time this
        // call and detect whether it's landing inside a burst of other nearby calls.
        long adjustGridViewHeightStartNanos = Utils.PerfLog.start();
        long nowMillis = System.currentTimeMillis();
        long previousCallMillis = DIAGNOSTIC_LAST_HEIGHT_ADJUST_MILLIS.getAndSet(nowMillis);
        int burstCount;
        if (previousCallMillis != 0 && nowMillis - previousCallMillis <= DIAGNOSTIC_BURST_WINDOW_MILLIS) {
            burstCount = DIAGNOSTIC_HEIGHT_ADJUST_BURST_COUNT.incrementAndGet();
        } else {
            burstCount = DIAGNOSTIC_HEIGHT_ADJUST_BURST_COUNT.updateAndGet(ignored -> 1);
        }
        // Use the filtered count when a filter is active so the row height is correct.
        int numItems;
        java.lang.ref.WeakReference<javafx.collections.transformation.FilteredList<CardElement>> flRef =
                CardGroupRegistry.GROUP_FILTERED_LISTS.get(group);
        javafx.collections.transformation.FilteredList<CardElement> fl =
                flRef != null ? flRef.get() : null;
        if (fl != null) {
            numItems = fl.size();
        } else {
            numItems = group.getCardList() == null ? 0 : group.getCardList().size();
        }
        GridViewSizer.adjustGridViewHeight(cardGridView, numItems);
        logger.debug("Adjusted grid view height to {} for {} items",
                cardGridView.getPrefHeight(), numItems);
        logger.info("[PERF-DIAG] adjustGridViewHeight: group '{}' burst position #{} "
                        + "(gap since previous call: {} ms) — this call itself",
                group.getName(), burstCount, previousCallMillis == 0 ? -1 : nowMillis - previousCallMillis);
        Utils.PerfLog.stage(logger, "adjustGridViewHeight: total", adjustGridViewHeightStartNanos);
    }
    // CardGridCell is implemented in View/CardGridCell.java — instantiated via new CardGridCell(this)

    /**
     * @return the total number of {@link CardGridCell} instances ever constructed (temporary
     * diagnostic — see {@link CardGridCell#instancesCreatedCount()}'s own javadoc). Re-exposed
     * here, publicly, since {@link CardGridCell} itself is package-private — this lets callers
     * outside this package (e.g. {@link Controller.CardScannerCoordinator}'s periodic
     * memory-diagnostics log) read the count.
     */
    public static long cardGridCellInstancesCreatedCount() {
        return CardGridCell.instancesCreatedCount();
    }
}