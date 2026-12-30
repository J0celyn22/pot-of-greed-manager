package View;

import javafx.beans.value.ObservableValue;
import javafx.geometry.Insets;
import javafx.scene.Parent;
import javafx.scene.control.TreeCell;
import javafx.scene.control.TreeView;
import org.controlsfx.control.GridView;

/**
 * Handles the card rows that a tree builds only to measure them.
 *
 * <p>The tree measures rows that are not on screen with a cell that is never shown. Such a cell
 * must not load cards, nor take the grid that a group shares between its cells.</p>
 */
final class OffScreenCardGroup {

    static final String MEASURE_ONLY_KEY = "cardGroupBuiltToBeMeasured";

    private OffScreenCardGroup() {
    }

    /**
     * Tells whether {@code cell} only serves to measure a row: the tree keeps such a cell under a
     * hidden parent. A cell with no parent is not one.
     */
    static boolean isMeasuringCell(TreeCell<?> cell) {
        Parent parent = cell.getParent();
        return parent != null && !parent.isVisible();
    }

    /**
     * Returns an empty grid with the height that the real grid of {@code cardCount} cards takes.
     */
    static <T> GridView<T> emptyGrid(TreeView<?> treeView, ObservableValue<Number> cardWidth,
                                     ObservableValue<Number> cardHeight, int cardCount) {
        GridView<T> grid = new GridView<>();
        grid.getStyleClass().add("card-grid-view");
        grid.cellWidthProperty().set(cardWidth.getValue().doubleValue());
        grid.cellHeightProperty().set(cardHeight.getValue().doubleValue());
        grid.setHorizontalCellSpacing(6);
        grid.setVerticalCellSpacing(6);
        grid.setPadding(new Insets(5));
        grid.setPrefWidth(treeView.getWidth() - 50);
        @SuppressWarnings("unchecked")
        GridView<Model.CardsLists.CardElement> sized = (GridView<Model.CardsLists.CardElement>) grid;
        GridViewSizer.adjustGridViewHeight(sized, cardCount);
        return grid;
    }
}
