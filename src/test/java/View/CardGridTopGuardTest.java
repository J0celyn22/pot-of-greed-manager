package View;

import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.control.skin.VirtualFlow;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import org.controlsfx.control.GridView;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CardGridTopGuardTest {

    @BeforeAll
    static void startToolkit() throws InterruptedException {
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
        return task.get();
    }

    @Test
    @DisplayName("A grid left scrolled inside is brought back to its first row")
    void scrolledGridReturnsToItsFirstRow() throws Exception {
        GridView<Integer> grid = onFxThread(() -> {
            GridView<Integer> view = new GridView<>();
            for (int item = 0; item < 21; item++) {
                view.getItems().add(item);
            }
            view.setCellWidth(100);
            view.setCellHeight(146);
            view.setPrefSize(1090, 169);
            view.setMinHeight(0);
            Stage stage = new Stage();
            stage.setScene(new Scene(new VBox(view), 1100, 800));
            stage.show();
            return view;
        });
        Thread.sleep(300);
        VirtualFlow<?> flow = onFxThread(() -> (VirtualFlow<?>) grid.lookup(".virtual-flow"));
        onFxThread(() -> {
            flow.setPosition(1.0);
            return null;
        });
        Thread.sleep(300);

        onFxThread(() -> {
            CardGridTopGuard.correct(grid);
            return null;
        });
        Thread.sleep(300);

        assertEquals(0, (int) onFxThread(() -> flow.getFirstVisibleCell().getIndex()));
    }
}
