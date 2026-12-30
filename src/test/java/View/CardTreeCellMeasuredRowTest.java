package View;

import Model.CardsLists.Card;
import Model.CardsLists.CardElement;
import Model.CardsLists.CardsGroup;
import javafx.application.Platform;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.TreeView;
import javafx.scene.layout.Pane;
import org.controlsfx.control.GridView;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CardTreeCellMeasuredRowTest {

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

    private static int cardCount(CardTreeCell cell) {
        GridView<?> grid = findGrid(cell.getGraphic());
        return grid.getItems() == null ? 0 : grid.getItems().size();
    }

    @Test
    @DisplayName("A row built to be measured gets its cards when its cell is shown")
    void measuredRowGetsItsCardsWhenShown() throws InterruptedException, ExecutionException {
        FutureTask<Void> scenario = new FutureTask<>(() -> {
            Card card = new Card();
            card.setName_EN("Card");
            CardsGroup group = new CardsGroup("Group", new ArrayList<>(List.of(new CardElement(card))));
            DataTreeItem<Object> root = new DataTreeItem<>("ROOT", "ROOT");
            root.getChildren().add(new DataTreeItem<>("Group", group));
            TreeView<String> treeView = new TreeView<>(root);
            treeView.setShowRoot(false);
            root.setExpanded(true);

            Pane measuringParent = new Pane();
            measuringParent.setVisible(false);
            CardTreeCell cell = new CardTreeCell(new SimpleDoubleProperty(100), new SimpleDoubleProperty(146));
            measuringParent.getChildren().add(cell);
            cell.updateTreeView(treeView);
            cell.updateIndex(0);
            assertEquals(0, cardCount(cell));

            measuringParent.setVisible(true);
            cell.updateIndex(0);

            assertEquals(1, cardCount(cell));
            return null;
        });
        Platform.runLater(scenario);
        scenario.get();
    }
}
