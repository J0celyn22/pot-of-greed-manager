package View;

import javafx.animation.PauseTransition;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.TreeCell;
import javafx.scene.control.TreeView;
import javafx.scene.control.skin.VirtualFlow;
import javafx.scene.image.ImageView;
import javafx.scene.input.DragEvent;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.ScrollEvent;
import javafx.util.Duration;
import org.controlsfx.control.GridCell;
import org.controlsfx.control.GridView;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * TEMPORARY diagnostic aid for the missing cards and the scroll jump: each time a card tree
 * comes to rest after a scroll, a click or a drop, logs what its visible rows really show.
 */
final class CardTreeDiagnostics {

    private static final Logger logger = LoggerFactory.getLogger(CardTreeDiagnostics.class);

    private CardTreeDiagnostics() {
    }

    static void install(TreeView<String> treeView) {
        String[] reason = {""};
        PauseTransition settle = new PauseTransition(Duration.millis(400));
        settle.setOnFinished(finished -> logger.info("[SCROLL-DIAG] after {}: {}", reason[0], describe(treeView)));
        treeView.addEventFilter(ScrollEvent.SCROLL, event -> {
            reason[0] = "wheel " + (event.getDeltaY() > 0 ? "up" : "down");
            settle.playFromStart();
        });
        treeView.addEventFilter(MouseEvent.MOUSE_RELEASED, event -> {
            reason[0] = "mouse release";
            settle.playFromStart();
        });
        treeView.addEventFilter(DragEvent.DRAG_DROPPED, event -> {
            // Logged at once too: this is the view before the drop changes it.
            logger.info("[SCROLL-DIAG] before drop: {}", describe(treeView));
            reason[0] = "drop";
            settle.playFromStart();
        });
    }

    static String describe(TreeView<String> treeView) {
        if (!(treeView.lookup(".virtual-flow") instanceof VirtualFlow<?> virtualFlow)) {
            return "no virtual flow";
        }
        StringBuilder text = new StringBuilder(String.format("tree %d rows %d position %.4f height %.0f",
                System.identityHashCode(treeView) % 10000, virtualFlow.getCellCount(),
                virtualFlow.getPosition(), treeView.getHeight()));
        List<Node> cells = new ArrayList<>();
        collect(virtualFlow, TreeCell.class, cells);
        cells.sort(Comparator.comparingDouble(Node::getLayoutY));
        for (Node node : cells) {
            TreeCell<?> cell = (TreeCell<?>) node;
            if (cell.isEmpty() || cell.getLayoutY() + cell.getHeight() < 0
                    || cell.getLayoutY() > virtualFlow.getHeight()) {
                continue;
            }
            text.append(String.format("%n    row %d y=%.0f h=%.0f '%s'", cell.getIndex(), cell.getLayoutY(),
                    cell.getHeight(), cell.getTreeItem() == null ? null : cell.getTreeItem().getValue()));
            if (cell.getGraphic() != null
                    && cell.getGraphic().getProperties().containsKey(OffScreenCardGroup.MEASURE_ONLY_KEY)) {
                text.append(" MEASURE-ONLY");
            }
            List<Node> grids = new ArrayList<>();
            collect(cell, GridView.class, grids);
            for (Node gridNode : grids) {
                describeGrid((GridView<?>) gridNode, text);
            }
        }
        return text.toString();
    }

    private static void describeGrid(GridView<?> grid, StringBuilder text) {
        List<Node> gridCells = new ArrayList<>();
        collect(grid, GridCell.class, gridCells);
        int filled = 0;
        int withoutImage = 0;
        for (Node node : gridCells) {
            if (((GridCell<?>) node).getItem() == null) {
                continue;
            }
            filled++;
            List<Node> images = new ArrayList<>();
            collect(node, ImageView.class, images);
            if (images.stream().noneMatch(image -> ((ImageView) image).getImage() != null)) {
                withoutImage++;
            }
        }
        double innerPosition = grid.lookup(".virtual-flow") instanceof VirtualFlow<?> inner
                ? inner.getPosition() : -1;
        text.append(String.format(" | grid h=%.0f pref=%.0f w=%.0f items=%d shown=%d noImage=%d inner=%.3f",
                grid.getHeight(), grid.getPrefHeight(), grid.getWidth(), grid.getItems().size(),
                filled, withoutImage, innerPosition));
    }

    private static void collect(Node node, Class<?> type, List<Node> found) {
        if (!node.isVisible()) {
            return;
        }
        if (type.isInstance(node)) {
            found.add(node);
        }
        if (node instanceof Parent parent) {
            for (Node child : parent.getChildrenUnmodifiable()) {
                collect(child, type, found);
            }
        }
    }
}
