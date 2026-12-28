package Controller;

import Model.CardsLists.CardElement;
import Model.CardsLists.CardsGroup;
import View.DataTreeItem;
import View.GridViewSizer;
import javafx.application.Platform;
import javafx.geometry.Bounds;
import javafx.scene.Node;
import javafx.scene.control.IndexedCell;
import javafx.scene.control.TreeItem;
import javafx.scene.control.TreeView;
import javafx.scene.control.skin.VirtualFlow;
import org.controlsfx.control.GridView;

import java.lang.ref.WeakReference;

/**
 * Scroll position of the My Collection tree. The view stays where it is, and only moves by the
 * distance needed to show a card that has just been added out of sight.
 */
final class MyCollectionScroller {

    private static final int MAXIMUM_PASSES = 5;

    private MyCollectionScroller() {
    }

    /**
     * @return the current position of {@code treeView}, or {@code null} when nothing is rendered yet
     */
    static Position capture(TreeView<String> treeView) {
        VirtualFlow<?> virtualFlow = findVirtualFlow(treeView);
        if (virtualFlow == null) {
            return null;
        }
        IndexedCell<?> firstCell = virtualFlow.getFirstVisibleCell();
        if (firstCell == null
                || !(treeView.getTreeItem(firstCell.getIndex()) instanceof DataTreeItem<?> treeItem)) {
            return null;
        }
        return new Position(treeItem.getData(), firstCell.getLayoutY());
    }

    /**
     * Puts a rebuilt tree back at {@code position}. Does nothing when the row is gone. The rows of
     * a new tree take their final height over several pulses, so the position is applied again
     * until it holds.
     */
    static void restore(TreeView<String> treeView, Position position) {
        if (position != null) {
            restore(treeView, position, MAXIMUM_PASSES);
        }
    }

    private static void restore(TreeView<String> treeView, Position position, int passes) {
        TreeItem<String> target = NavigationHelper.findTreeItemByData(treeView.getRoot(), position.data());
        if (target == null) {
            return;
        }
        layoutNow(treeView);
        VirtualFlow<?> virtualFlow = findVirtualFlow(treeView);
        if (virtualFlow != null) {
            int row = treeView.getRow(target);
            if (virtualFlow.getVisibleCell(row) == null) {
                treeView.scrollTo(row);
                layoutNow(treeView);
            }
            IndexedCell<?> cell = virtualFlow.getVisibleCell(row);
            if (cell != null) {
                virtualFlow.scrollPixels(cell.getLayoutY() - position.offset());
            }
        }
        if (passes > 1) {
            Platform.runLater(() -> restore(treeView, position, passes - 1));
        }
    }

    /**
     * Shows {@code element} of {@code group}: nothing moves when its card is already in the
     * viewport. Scrolling realizes rows whose height is only settled on a later pulse, so the
     * card position is checked again until it needs no correction.
     */
    static void reveal(TreeView<String> treeView, CardsGroup group, CardElement element) {
        reveal(treeView, group, element, MAXIMUM_PASSES);
    }

    private static void reveal(TreeView<String> treeView, CardsGroup group, CardElement element, int passes) {
        TreeItem<String> target = NavigationHelper.findTreeItemByData(treeView.getRoot(), group);
        if (target == null || element == null) {
            return;
        }
        for (TreeItem<String> ancestor = target.getParent(); ancestor != null; ancestor = ancestor.getParent()) {
            ancestor.setExpanded(true);
        }
        layoutNow(treeView);
        VirtualFlow<?> virtualFlow = findVirtualFlow(treeView);
        if (virtualFlow == null) {
            return;
        }
        int row = treeView.getRow(target);
        boolean corrected = false;
        IndexedCell<?> cell = virtualFlow.getVisibleCell(row);
        if (cell == null) {
            treeView.scrollTo(row);
            layoutNow(treeView);
            corrected = true;
        }
        WeakReference<GridView<CardElement>> gridReference = CardGroupRegistry.GROUP_GRID_VIEWS.get(group);
        GridView<CardElement> grid = gridReference == null ? null : gridReference.get();
        int index = grid == null || grid.getScene() == null ? -1 : grid.getItems().indexOf(element);
        if (index >= 0) {
            int cardRow = index / GridViewSizer.computeGridColumns(grid);
            double rowSpan = GridViewSizer.computeRowSpan(grid);
            double cardTop = grid.localToScene(0, grid.getPadding().getTop() + cardRow * rowSpan).getY();
            Bounds viewport = virtualFlow.localToScene(virtualFlow.getBoundsInLocal());
            double distance = scrollDistance(cardTop, cardTop + rowSpan, viewport.getMinY(), viewport.getMaxY());
            if (Math.abs(distance) >= 1) {
                virtualFlow.scrollPixels(distance);
                corrected = true;
            }
        } else {
            corrected = true;
        }
        if (corrected && passes > 1) {
            Platform.runLater(() -> reveal(treeView, group, element, passes - 1));
        }
    }

    /**
     * @return the pixels to scroll (positive is downwards) so that the card fits in the viewport,
     * {@code 0} when it already does. A card taller than the viewport is aligned on its top.
     */
    static double scrollDistance(double cardTop, double cardBottom, double viewportTop, double viewportBottom) {
        if (cardTop < viewportTop) {
            return cardTop - viewportTop;
        }
        if (cardBottom > viewportBottom) {
            return Math.min(cardBottom - viewportBottom, cardTop - viewportTop);
        }
        return 0;
    }

    private static void layoutNow(TreeView<String> treeView) {
        treeView.applyCss();
        treeView.layout();
    }

    private static VirtualFlow<?> findVirtualFlow(TreeView<String> treeView) {
        if (treeView == null) {
            return null;
        }
        for (Node node : treeView.lookupAll(".virtual-flow")) {
            if (node instanceof VirtualFlow<?> virtualFlow && node.getParent() == treeView) {
                return virtualFlow;
            }
        }
        return null;
    }

    /**
     * The row at the top of the viewport: its model object and its offset from the top, in pixels.
     */
    record Position(Object data, double offset) {
    }
}
