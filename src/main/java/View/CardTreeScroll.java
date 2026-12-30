package View;

import Model.CardsLists.CardElement;
import Model.CardsLists.Deck;
import Model.CardsLists.ThemeCollection;
import javafx.application.Platform;
import javafx.geometry.Bounds;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.IndexedCell;
import javafx.scene.control.TreeCell;
import javafx.scene.control.TreeItem;
import javafx.scene.control.TreeView;
import javafx.scene.control.skin.VirtualFlow;
import org.controlsfx.control.GridCell;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Scroll position handling for the card trees: keeps the user's view in place across a refresh or
 * a rebuild, and reveals a newly added card with the smallest possible move.
 */
public final class CardTreeScroll {

    private static final Logger logger = LoggerFactory.getLogger(CardTreeScroll.class);

    private CardTreeScroll() {
    }

    /**
     * @return the current position of {@code treeView}, or {@code null} when nothing is rendered yet
     */
    public static Position capture(TreeView<String> treeView) {
        VirtualFlow<?> virtualFlow = findVirtualFlow(treeView);
        if (virtualFlow == null) {
            return null;
        }
        IndexedCell<?> firstCell = virtualFlow.getFirstVisibleCell();
        if (!(firstCell instanceof TreeCell<?> treeCell)
                || !(treeCell.getTreeItem() instanceof DataTreeItem<?> item)) {
            return null;
        }
        return new Position(item.getData(), pathOf(item), firstCell.getIndex(), firstCell.getLayoutY());
    }

    /**
     * Gives a rebuilt tree the view of the tree it replaces: the same rows open or closed, then,
     * when {@code position} is given, the same scroll position.
     *
     * @param previousTree the replaced tree
     * @param treeView     the new tree, already installed in the scene
     * @param position     the position captured on {@code previousTree}, may be {@code null}
     */
    public static void carryOver(TreeView<String> previousTree, TreeView<String> treeView,
                                 Position position) {
        Map<List<Object>, Boolean> expandedByPath = new HashMap<>();
        forEachBranch(previousTree.getRoot(),
                item -> expandedByPath.put(pathOf(item), item.isExpanded()));
        forEachBranch(treeView.getRoot(), item -> {
            Boolean expanded = expandedByPath.get(pathOf(item));
            if (expanded != null) {
                item.setExpanded(expanded);
            }
        });
        if (position != null) {
            restore(treeView, position, null, null);
        }
    }

    private static void forEachBranch(TreeItem<String> item, Consumer<TreeItem<String>> action) {
        if (item == null || item.getChildren().isEmpty()) {
            return;
        }
        action.accept(item);
        for (TreeItem<String> child : item.getChildren()) {
            forEachBranch(child, action);
        }
    }

    /**
     * Decks and collections are model objects that survive a rebuild, so they identify their own
     * row. Every other row is identified by its label, under its parents.
     */
    private static List<Object> pathOf(TreeItem<String> item) {
        List<Object> path = new ArrayList<>();
        for (TreeItem<String> current = item; current != null; current = current.getParent()) {
            if (current instanceof DataTreeItem<?> dataItem
                    && (dataItem.getData() instanceof Deck
                    || dataItem.getData() instanceof ThemeCollection)) {
                path.add(dataItem.getData());
            } else {
                path.add(current.getValue());
            }
        }
        return path;
    }

    /**
     * The row matching {@code position}: the same object under the same parents, else the same
     * object, else the same path, else the row now at the same index.
     */
    private static int rowOf(TreeView<String> treeView, Position position) {
        int sameObjectRow = -1;
        int samePathRow = -1;
        for (int row = 0; row < treeView.getExpandedItemCount(); row++) {
            TreeItem<String> item = treeView.getTreeItem(row);
            // Header rows carry a text marker shared by every collection: it identifies nothing.
            boolean sameObject = item instanceof DataTreeItem<?> dataItem
                    && !(position.anchor() instanceof String)
                    && dataItem.getData() == position.anchor();
            boolean samePath = pathOf(item).equals(position.path());
            if (sameObject && samePath) {
                return row;
            }
            if (sameObject && sameObjectRow < 0) {
                sameObjectRow = row;
            }
            if (samePath && samePathRow < 0) {
                samePathRow = row;
            }
        }
        if (sameObjectRow >= 0) {
            return sameObjectRow;
        }
        if (samePathRow >= 0) {
            return samePathRow;
        }
        return Math.min(position.row(), treeView.getExpandedItemCount() - 1);
    }

    private static void scrollToPosition(TreeView<String> treeView, VirtualFlow<?> virtualFlow,
                                         Position position) {
        int row = rowOf(treeView, position);
        if (row < 0) {
            return;
        }
        virtualFlow.scrollToTop(row);
        layoutNow(treeView);
        TreeCell<?> cell = renderedCell(treeView, row);
        if (cell != null) {
            virtualFlow.scrollPixels(cell.getLayoutY() - position.offset());
            layoutNow(treeView);
        }
    }

    /**
     * Puts {@code treeView} back at {@code position} and, when {@code addedGroup} is given, reveals
     * the added card. Applied at once to avoid a visible jump, then again after the next layout
     * pulse because the card grids can still change height during that pulse.
     *
     * @param position   the position captured before the refresh, may be {@code null}
     * @param addedGroup the model object of the row that received a card, may be {@code null}
     * @param addedCard  the added card, or {@code null} to reveal the end of the row
     */
    public static void restore(TreeView<String> treeView, Position position,
                               Object addedGroup, CardElement addedCard) {
        // The change may have altered the height of rows that are off screen.
        layoutNow(treeView);
        CardTreeRowSizes.discard(treeView);
        apply(treeView, position, addedGroup, addedCard);
        Scene scene = treeView.getScene();
        if (scene == null) {
            return;
        }
        Runnable[] listener = new Runnable[1];
        listener[0] = () -> {
            scene.removePostLayoutPulseListener(listener[0]);
            apply(treeView, position, addedGroup, addedCard);
            logger.info("[SCROLL-DIAG] before the refresh: {}, after: {}, card to reveal: {}",
                    position, capture(treeView), addedCard != null);
        };
        scene.addPostLayoutPulseListener(listener[0]);
        Platform.requestNextPulse();
    }

    private static void apply(TreeView<String> treeView, Position position,
                              Object addedGroup, CardElement addedCard) {
        layoutNow(treeView);
        VirtualFlow<?> virtualFlow = findVirtualFlow(treeView);
        if (virtualFlow == null) {
            return;
        }
        if (position != null) {
            scrollToPosition(treeView, virtualFlow, position);
        }
        if (addedGroup != null) {
            reveal(treeView, virtualFlow, addedGroup, addedCard);
        }
    }

    /**
     * The row at the top of the viewport and its pixel offset from the top of the viewport. The row
     * is described by its model object, its path from the root and its index, so that it can be
     * found again in a rebuilt tree.
     */
    public record Position(Object anchor, List<Object> path, int row, double offset) {
    }

    private static void reveal(TreeView<String> treeView, VirtualFlow<?> virtualFlow,
                               Object addedGroup, CardElement addedCard) {
        int row = rowOf(treeView, addedGroup);
        if (row < 0) {
            return;
        }
        boolean belowViewport = false;
        TreeCell<?> cell = renderedCell(treeView, row);
        if (cell == null) {
            IndexedCell<?> lastCell = virtualFlow.getLastVisibleCell();
            belowViewport = lastCell != null && row > lastCell.getIndex();
            virtualFlow.scrollToTop(row);
            layoutNow(treeView);
            cell = renderedCell(treeView, row);
            if (cell == null) {
                return;
            }
        }

        Bounds view = virtualFlow.localToScene(virtualFlow.getBoundsInLocal());
        Bounds cellBounds = cell.localToScene(cell.getBoundsInLocal());
        double targetTop = cellBounds.getMaxY();
        double targetBottom = cellBounds.getMaxY();
        for (Node node : cell.lookupAll(".grid-cell")) {
            if (addedCard != null && node instanceof GridCell<?> gridCell && gridCell.getItem() == addedCard) {
                Bounds cardBounds = node.localToScene(node.getBoundsInLocal());
                targetTop = cardBounds.getMinY();
                targetBottom = cardBounds.getMaxY();
                break;
            }
        }

        if (belowViewport || targetBottom > view.getMaxY()) {
            virtualFlow.scrollPixels(targetBottom - view.getMaxY());
        } else if (targetTop < view.getMinY()) {
            virtualFlow.scrollPixels(targetTop - view.getMinY());
        }
    }

    private static void layoutNow(TreeView<String> treeView) {
        if (treeView.getParent() != null) {
            treeView.getParent().applyCss();
            treeView.getParent().layout();
        }
    }

    private static int rowOf(TreeView<String> treeView, Object data) {
        for (int row = 0; row < treeView.getExpandedItemCount(); row++) {
            TreeItem<String> item = treeView.getTreeItem(row);
            if (item instanceof DataTreeItem<?> dataItem && dataItem.getData() == data) {
                return row;
            }
        }
        return -1;
    }

    private static TreeCell<?> renderedCell(TreeView<String> treeView, int row) {
        for (Node node : treeView.lookupAll(".card-tree-cell")) {
            if (node instanceof TreeCell<?> cell && cell.isVisible() && !cell.isEmpty()
                    && cell.getIndex() == row) {
                return cell;
            }
        }
        return null;
    }

    private static VirtualFlow<?> findVirtualFlow(TreeView<String> treeView) {
        if (treeView == null) {
            return null;
        }
        return treeView.lookup(".virtual-flow") instanceof VirtualFlow<?> virtualFlow ? virtualFlow : null;
    }
}
