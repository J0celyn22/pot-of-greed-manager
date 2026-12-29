package View;

import Model.CardsLists.Card;
import Model.CardsLists.CardElement;
import Model.CardsLists.CardsGroup;
import javafx.application.Platform;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.TreeView;
import org.controlsfx.control.GridView;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;

import static org.junit.jupiter.api.Assertions.assertNotNull;

class CardTreeCellSharedGridTest {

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

    private static GridView<?> findGrid(Node node) {
        if (node instanceof GridView<?> grid) {
            return grid;
        }
        if (node instanceof Parent parent) {
            for (Node child : parent.getChildrenUnmodifiable()) {
                GridView<?> grid = findGrid(child);
                if (grid != null) {
                    return grid;
                }
            }
        }
        return null;
    }

    @Test
    @DisplayName("A cell shows its group's cards again after another cell rendered the same group")
    void cellRebuildsWhenItsGridWasTakenByAnotherCell() throws InterruptedException, ExecutionException {
        FutureTask<Void> scenario = new FutureTask<>(() -> {
            Card card = new Card();
            card.setName_EN("Card");
            CardsGroup group = new CardsGroup("Group", new ArrayList<>(List.of(new CardElement(card))));
            DataTreeItem<Object> root = new DataTreeItem<>("ROOT", "ROOT");
            root.getChildren().add(new DataTreeItem<>("Group", group));
            TreeView<String> treeView = new TreeView<>(root);
            treeView.setShowRoot(false);
            root.setExpanded(true);

            CardTreeCell shownCell = new CardTreeCell(new SimpleDoubleProperty(100), new SimpleDoubleProperty(146));
            shownCell.updateTreeView(treeView);
            shownCell.updateIndex(0);
            CardTreeCell otherCell = new CardTreeCell(new SimpleDoubleProperty(100), new SimpleDoubleProperty(146));
            otherCell.updateTreeView(treeView);
            otherCell.updateIndex(0);

            shownCell.updateIndex(0);

            assertNotNull(findGrid(shownCell.getGraphic()));
            return null;
        });
        Platform.runLater(scenario);
        scenario.get();
    }

    @Test
    @DisplayName("A visible cell takes its cards back at the next layout, without being updated")
    void cellRecoversItsGridAtTheNextLayout() throws InterruptedException, ExecutionException {
        FutureTask<CardTreeCell> scenario = new FutureTask<>(() -> {
            Card card = new Card();
            card.setName_EN("Card");
            CardsGroup group = new CardsGroup("Group", new ArrayList<>(List.of(new CardElement(card))));
            DataTreeItem<Object> root = new DataTreeItem<>("ROOT", "ROOT");
            root.getChildren().add(new DataTreeItem<>("Group", group));
            TreeView<String> treeView = new TreeView<>(root);
            treeView.setShowRoot(false);
            root.setExpanded(true);

            CardTreeCell shownCell = new CardTreeCell(new SimpleDoubleProperty(100), new SimpleDoubleProperty(146));
            shownCell.updateTreeView(treeView);
            shownCell.updateIndex(0);
            CardTreeCell otherCell = new CardTreeCell(new SimpleDoubleProperty(100), new SimpleDoubleProperty(146));
            otherCell.updateTreeView(treeView);
            otherCell.updateIndex(0);

            shownCell.requestLayout();
            shownCell.layout();
            return shownCell;
        });
        Platform.runLater(scenario);
        CardTreeCell robbedCell = scenario.get();
        FutureTask<Object> check = new FutureTask<>(() -> findGrid(robbedCell.getGraphic()));
        Platform.runLater(check);
        assertNotNull(check.get());
    }
}
