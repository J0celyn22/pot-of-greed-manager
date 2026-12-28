package View;

import Model.CardsLists.Card;
import Model.CardsLists.CardElement;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import org.controlsfx.control.GridView;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;

import static org.junit.jupiter.api.Assertions.assertEquals;

class GridViewSizerWidthChangeTest {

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

    private static <T> T onFxThread(java.util.concurrent.Callable<T> action)
            throws InterruptedException, ExecutionException {
        FutureTask<T> task = new FutureTask<>(action);
        Platform.runLater(task);
        return task.get();
    }

    @Test
    @DisplayName("A grid that becomes narrower grows to keep every row visible")
    void heightFollowsWidth() throws InterruptedException, ExecutionException {
        GridView<CardElement> grid = onFxThread(() -> {
            ObservableList<CardElement> cards = FXCollections.observableArrayList();
            for (int i = 0; i < 20; i++) {
                cards.add(new CardElement(new Card()));
            }
            GridView<CardElement> created = new GridView<>(cards);
            created.setCellWidth(100);
            created.setCellHeight(146);
            GridViewSizer.keepHeightInStepWithWidth(created);
            created.resize(1000, 500);
            return created;
        });
        onFxThread(() -> {
            grid.resize(500, 500);
            return null;
        });

        double height = onFxThread(grid::getPrefHeight);

        assertEquals(onFxThread(() -> GridViewSizer.computeGridPrefHeight(grid, 20)), height, 0.001);
    }
}
