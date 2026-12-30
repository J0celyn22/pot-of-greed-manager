package View;

import javafx.application.Platform;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.ObservableValue;
import javafx.scene.control.TreeView;
import javafx.scene.control.skin.VirtualFlow;

/**
 * Keeps the row heights remembered by a card tree valid.
 *
 * <p>The tree's {@link VirtualFlow} measures rows that are off screen and remembers their heights
 * until the number of rows changes. A card row's height depends on the width of the tree, the size
 * of the cards and the number of cards shown, so a remembered height can become wrong. It is then
 * corrected only when the row is scrolled into view, which moves the view far from where it was.
 * The first display is the worst case: the tree has no width yet, so every grid is measured with a
 * single column.</p>
 */
public final class CardTreeRowSizes {

    private static final String FOLLOWED_KEY = "cardTreeRowSizesFollowed";

    private CardTreeRowSizes() {
    }

    /**
     * Discards the remembered row heights of {@code treeView} each time its width or the card width
     * changes. Calling it again for the same tree does nothing.
     */
    static void follow(TreeView<String> treeView, ObservableValue<Number> cardWidth) {
        if (treeView == null || treeView.getProperties().containsKey(FOLLOWED_KEY)) {
            return;
        }
        boolean[] pending = new boolean[1];
        ChangeListener<Number> listener = (observable, oldValue, newValue) -> {
            if (pending[0]) {
                return;
            }
            pending[0] = true;
            // Deferred: the flow and the grids take their new size during the next layout.
            Platform.runLater(() -> {
                pending[0] = false;
                discard(treeView);
            });
        };
        // The tree holds the listener, so it lives exactly as long as the tree.
        treeView.getProperties().put(FOLLOWED_KEY, listener);
        treeView.widthProperty().addListener(listener);
        CardTreeDiagnostics.install(treeView);
        cardWidth.addListener(new javafx.beans.value.WeakChangeListener<>(listener));
    }

    /**
     * Makes {@code treeView} measure its rows again, keeping the row at the top of the view.
     */
    static void discard(TreeView<String> treeView) {
        if (!(treeView.lookup(".virtual-flow") instanceof VirtualFlow<?> virtualFlow)) {
            return;
        }
        int rowCount = virtualFlow.getCellCount();
        if (rowCount == 0) {
            return;
        }
        // The flow forgets its heights only when the row count changes.
        virtualFlow.setCellCount(rowCount + 1);
        virtualFlow.setCellCount(rowCount);
        treeView.requestLayout();
    }
}
