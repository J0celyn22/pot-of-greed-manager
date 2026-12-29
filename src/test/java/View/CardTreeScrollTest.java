package View;

import Model.CardsLists.Card;
import Model.CardsLists.CardElement;
import Model.CardsLists.CardsGroup;
import javafx.application.Platform;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.geometry.Bounds;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.TreeView;
import javafx.scene.control.skin.VirtualFlow;
import javafx.scene.layout.StackPane;
import javafx.stage.Stage;
import org.controlsfx.control.GridCell;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CardTreeScrollTest {

    private final List<CardsGroup> groups = new ArrayList<>();
    private StackPane container;

    @BeforeAll
    static void startFxToolkit() throws InterruptedException {
        CountDownLatch toolkitReady = new CountDownLatch(1);
        try {
            Platform.startup(toolkitReady::countDown);
        } catch (IllegalStateException alreadyStarted) {
            toolkitReady.countDown();
        }
        toolkitReady.await();
        Platform.setImplicitExit(false);
    }

    private static <T> T onFxThread(Callable<T> action) throws Exception {
        FutureTask<T> task = new FutureTask<>(action);
        Platform.runLater(task);
        T result = task.get();
        // Lets the layout pulses, and the work they trigger, run before the next step.
        Thread.sleep(300);
        return result;
    }

    private TreeView<String> buildTree() {
        DataTreeItem<Object> root = new DataTreeItem<>("ROOT", "ROOT");
        root.setExpanded(true);
        for (CardsGroup group : groups) {
            root.getChildren().add(new DataTreeItem<>(group.getName(), group));
        }
        TreeView<String> treeView = new TreeView<>(root);
        treeView.setShowRoot(false);
        treeView.setCellFactory(param ->
                new CardTreeCell(new SimpleDoubleProperty(100), new SimpleDoubleProperty(146)));
        container.getChildren().setAll(treeView);
        return treeView;
    }

    private TreeView<String> showTree() throws Exception {
        for (int i = 0; i < 8; i++) {
            List<CardElement> cards = new ArrayList<>();
            for (int j = 0; j < 40; j++) {
                cards.add(new CardElement(new Card()));
            }
            groups.add(new CardsGroup("Group" + i, cards));
        }
        return onFxThread(() -> {
            container = new StackPane();
            Stage stage = new Stage();
            stage.setScene(new Scene(container, 700, 500));
            stage.show();
            return buildTree();
        });
    }

    private static VirtualFlow<?> flowOf(TreeView<String> treeView) {
        return (VirtualFlow<?>) treeView.lookup(".virtual-flow");
    }

    private static Bounds cardBounds(TreeView<String> treeView, CardElement element) {
        for (Node node : treeView.lookupAll(".grid-cell")) {
            if (node instanceof GridCell<?> cell && cell.isVisible() && cell.getItem() == element) {
                return cell.localToScene(cell.getBoundsInLocal());
            }
        }
        return null;
    }

    @Test
    @DisplayName("A rebuilt tree shows the same position as the one it replaces")
    void positionSurvivesARebuild() throws Exception {
        TreeView<String> treeView = showTree();
        onFxThread(() -> {
            flowOf(treeView).scrollPixels(1700);
            return null;
        });
        CardTreeScroll.Position before = onFxThread(() -> CardTreeScroll.capture(treeView));

        TreeView<String> rebuilt = onFxThread(() -> {
            TreeView<String> replacement = buildTree();
            CardTreeScroll.restore(replacement, before, null, null);
            return replacement;
        });
        CardTreeScroll.Position after = onFxThread(() -> CardTreeScroll.capture(rebuilt));

        assertNotNull(before);
        assertEquals(before.anchor(), after.anchor());
        assertEquals(before.offset(), after.offset(), 1.0);
    }

    @Test
    @DisplayName("A card added out of view is revealed, a card already in view does not move anything")
    void revealsTheAddedCardOnlyWhenNeeded() throws Exception {
        TreeView<String> treeView = showTree();
        CardsGroup group = groups.get(3);
        CardElement added = group.getCardList().get(group.getCardList().size() - 1);

        onFxThread(() -> {
            CardTreeScroll.restore(treeView, CardTreeScroll.capture(treeView), group, added);
            return null;
        });
        Bounds card = onFxThread(() -> cardBounds(treeView, added));
        Bounds view = onFxThread(() -> flowOf(treeView).localToScene(flowOf(treeView).getBoundsInLocal()));
        assertNotNull(card);
        assertTrue(card.getMinY() >= view.getMinY() - 1 && card.getMaxY() <= view.getMaxY() + 1,
                "card " + card + " is outside the view " + view);

        onFxThread(() -> {
            CardTreeScroll.restore(treeView, CardTreeScroll.capture(treeView), group, added);
            return null;
        });
        assertEquals(card.getMinY(), onFxThread(() -> cardBounds(treeView, added)).getMinY(), 1.0);
    }
}
