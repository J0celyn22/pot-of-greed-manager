package View;

import javafx.application.Platform;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.IndexedCell;
import javafx.scene.control.TreeView;
import javafx.scene.control.skin.VirtualFlow;
import org.controlsfx.control.GridView;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Keeps the grids of a card tree on their first row.
 *
 * <p>A card grid is as tall as all its rows, so it has nothing to scroll. It nevertheless has its
 * own virtual flow, which can stay scrolled: the first rows of cards are then gone and the last
 * ones sit in their place, with empty space below.</p>
 */
final class CardGridTopGuard {

    private static final Logger logger = LoggerFactory.getLogger(CardGridTopGuard.class);

    private CardGridTopGuard() {
    }

    /**
     * Checks the grids of {@code treeView} after each layout, for as long as it is in a scene.
     */
    static void follow(TreeView<String> treeView) {
        Runnable check = () -> correct(treeView);
        Scene currentScene = treeView.getScene();
        if (currentScene != null) {
            currentScene.addPostLayoutPulseListener(check);
        }
        treeView.sceneProperty().addListener((observable, oldScene, newScene) -> {
            if (oldScene != null) {
                oldScene.removePostLayoutPulseListener(check);
            }
            if (newScene != null) {
                newScene.addPostLayoutPulseListener(check);
            }
        });
    }

    /**
     * Brings every grid shown under {@code node} back to its first row.
     */
    static void correct(Node node) {
        if (!node.isVisible()) {
            return;
        }
        if (node instanceof GridView<?> grid) {
            correctGrid(grid);
            return;
        }
        if (node instanceof Parent parent) {
            for (Node child : parent.getChildrenUnmodifiable()) {
                correct(child);
            }
        }
    }

    private static void correctGrid(GridView<?> grid) {
        if (!(grid.lookup(".virtual-flow") instanceof VirtualFlow<?> flow)) {
            return;
        }
        IndexedCell<?> firstCell = flow.getFirstVisibleCell();
        if (firstCell == null || (firstCell.getIndex() == 0 && firstCell.getLayoutY() > -1)) {
            return;
        }
        logger.info("[SCROLL-DIAG] grid scrolled inside, corrected: first row {} of {} at y={}, "
                        + "position {}, grid height {}, pref {}, items {}",
                firstCell.getIndex(), flow.getCellCount(), firstCell.getLayoutY(), flow.getPosition(),
                grid.getHeight(), grid.getPrefHeight(), grid.getItems().size());
        // Deferred: a layout cannot be changed from the listener that follows it.
        Platform.runLater(() -> {
            flow.scrollToTop(0);
            flow.requestLayout();
        });
    }
}
