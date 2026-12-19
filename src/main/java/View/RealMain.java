package View;

import javafx.animation.PauseTransition;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.geometry.Rectangle2D;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.image.Image;
import javafx.stage.Screen;
import javafx.stage.Stage;
import javafx.util.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.net.URL;

public class RealMain extends Application {

    private static final Logger logger = LoggerFactory.getLogger(RealMain.class);

    private static final String WINDOW_TITLE = "Pot of Greed Manager";
    private static final double NOTICE_DURATION_SECONDS = 15.0;

    public static void main(String[] args) {
        launch(args);
    }

    /**
     * Resolves a resource path, trying the classpath first (works in JAR),
     * then falling back to a relative file path (works in IntelliJ dev runs).
     */
    private URL resolveResource(String classpathPath, String fallbackFilePath) {
        URL url = getClass().getResource(classpathPath);
        if (url != null) {
            return url;
        }
        try {
            File file = new File(fallbackFilePath);
            if (file.exists()) {
                return file.toURI().toURL();
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    @Override
    public void start(Stage primaryStage) throws IOException {
        primaryStage.setTitle(WINDOW_TITLE);

        // Load icon
        URL iconUrl = resolveResource("/WokOfGreedSpirit.jpg", "src/main/resources/WokOfGreedSpirit.jpg");
        if (iconUrl != null) {
            primaryStage.getIcons().add(new Image(iconUrl.toExternalForm()));
        }

        // Load FXML
        URL fxmlUrl = resolveResource("/main_layout.fxml", "src/main/resources/main_layout.fxml");
        if (fxmlUrl == null) {
            throw new IOException("Cannot find main_layout.fxml (tried classpath and filesystem)");
        }
        FXMLLoader loader = new FXMLLoader(fxmlUrl);
        Parent root = loader.load();

        final Controller.RealMainController controller = loader.getController();

        Scene scene = new Scene(root);

        // Load CSS
        URL cssUrl = resolveResource("/styles.css", "src/main/resources/styles.css");
        if (cssUrl != null) {
            scene.getStylesheets().add(cssUrl.toExternalForm());
            logger.info("Loaded stylesheet: {}", cssUrl.toExternalForm());
        } else {
            logger.warn("Could not find styles.css");
        }

        primaryStage.setScene(scene);

        primaryStage.setOnCloseRequest(event -> {
            try {
                if (controller != null) controller.dispose();
            } catch (Throwable t) {
            }
        });

        Rectangle2D screenBounds = Screen.getPrimary().getVisualBounds();
        primaryStage.setX(screenBounds.getMinX());
        primaryStage.setY(screenBounds.getMinY());
        primaryStage.setWidth(screenBounds.getWidth());
        primaryStage.setHeight(screenBounds.getHeight());

        primaryStage.show();

        startCardDatabaseUpdate(primaryStage);

        Platform.runLater(() -> {
            try {
                scene.getRoot().applyCss();
                scene.getRoot().layout();
            } catch (Exception ignored) {
            }
        });
    }

    /**
     * Starts the card database update on a background thread (the database was loaded by the controller's
     * initialisation, which {@code loader.load()} has just run) and shows its progress in the window title.
     */
    private void startCardDatabaseUpdate(Stage primaryStage) {
        Model.Database.DataBaseUpdate.startInBackground(new Model.Database.DataBaseUpdate.UpdateNotice() {
            @Override
            public void progress(String text) {
                Platform.runLater(() -> primaryStage.setTitle(WINDOW_TITLE + " - " + text));
            }

            @Override
            public void finished(String text) {
                Platform.runLater(() -> {
                    if (text.isEmpty()) {
                        primaryStage.setTitle(WINDOW_TITLE);
                        return;
                    }
                    primaryStage.setTitle(WINDOW_TITLE + " - " + text);
                    PauseTransition pause = new PauseTransition(Duration.seconds(NOTICE_DURATION_SECONDS));
                    pause.setOnFinished(event -> primaryStage.setTitle(WINDOW_TITLE));
                    pause.play();
                });
            }
        });
    }

    @Override
    public void stop() throws Exception {
        super.stop();
        try {
            CardTreeCell.shutdownImageLoadingExecutor();
        } catch (Exception ignored) {
        }
    }
}