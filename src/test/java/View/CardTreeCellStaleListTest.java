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

import static org.junit.jupiter.api.Assertions.assertEquals;

class CardTreeCellStaleListTest {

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

    private static CardElement newElement() {
        return new CardElement(new Card());
    }

    private static CardTreeCell renderFirstRow(TreeView<String> treeView) {
        CardTreeCell cell = new CardTreeCell(new SimpleDoubleProperty(100), new SimpleDoubleProperty(146));
        cell.updateTreeView(treeView);
        cell.updateIndex(0);
        return cell;
    }

    @Test
    @DisplayName("A refresh shows the cards written directly into the group's model list")
    void refreshShowsCardsAddedToTheModelList() throws InterruptedException, ExecutionException {
        FutureTask<Integer> scenario = new FutureTask<>(() -> {
            CardsGroup group = new CardsGroup("Group", new ArrayList<>(List.of(newElement())));
            DataTreeItem<Object> root = new DataTreeItem<>("ROOT", "ROOT");
            root.getChildren().add(new DataTreeItem<>("Group", group));
            TreeView<String> treeView = new TreeView<>(root);
            treeView.setShowRoot(false);
            root.setExpanded(true);
            renderFirstRow(treeView);

            group.getCardList().add(newElement());
            group.getCardList().add(newElement());

            return findGrid(renderFirstRow(treeView).getGraphic()).getItems().size();
        });
        Platform.runLater(scenario);

        assertEquals(3, scenario.get());
    }
}
