package Controller;

import Model.CardsLists.DecksAndCollectionsList;
import Model.CardsLists.OuicheList;
import Model.CardsLists.OuicheListMobileExporter;
import Model.FilePaths;
import javafx.scene.control.Alert;
import javafx.scene.control.TextArea;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Instant;
import java.time.LocalDate;

/**
 * The "OuicheList mobile" action: recomputes the OuicheList, then writes the file the
 * Android app imports (contract: {@code docs/spec/mobile-export.md}).
 *
 * <p>The recomputation replaces the OuicheList held in static state, which is only ever
 * touched from the JavaFX thread (view refreshes and incremental updates). The action
 * therefore runs on the JavaFX thread like the existing Generate buttons; the elapsed
 * time is logged so that the cost on a real collection can be read.
 */
public final class OuicheListMobileExportService {

    private static final Logger logger = LoggerFactory.getLogger(OuicheListMobileExportService.class);

    private OuicheListMobileExportService() {
        /* static utility */
    }

    /**
     * Runs the export and tells the user the outcome: the file written and the number of
     * entries, a warning when wanted cards had no passcode, or the error.
     */
    public static void exportWithFeedback() {
        try {
            Path target = todayFile();
            OuicheListMobileExporter.MobileExport export = recomputeAndWrite(target);
            showResult(export, target);
        } catch (Exception exception) {
            logger.error("OuicheList mobile export failed", exception);
            showError(exception);
        }
    }

    /**
     * Loads My Collection and Decks and Collections when they are not loaded yet, recomputes
     * the detailed and compact OuicheList, refreshes the OuicheList view, then writes
     * {@code target}. The OuicheList is not marked as modified: nothing in it changed.
     *
     * @param target the file to write
     * @return what was written
     * @throws Exception when loading, computing or writing fails
     */
    static OuicheListMobileExporter.MobileExport recomputeAndWrite(Path target) throws Exception {
        long startNanos = System.nanoTime();

        if (!CollectionFileIO.isMyCollectionLoaded()) {
            CollectionFileIO.loadCollectionFile();
        }
        if (!CollectionFileIO.isDecksAndCollectionLoaded()) {
            CollectionFileIO.loadDecksAndCollectionsDirectory();
        }

        DecksAndCollectionsList decksList = CollectionStateTracker.getDecksList();
        OuicheList.createDetailedOuicheList(OuicheList.getMyCardsCollection(), decksList);
        OuicheList.createOuicheList(OuicheList.getMyCardsCollection(), decksList);
        CollectionFileIO.setDetailedOuicheListLoaded(true);
        ViewRefreshCoordinator.refreshOuicheListView();

        long computedNanos = System.nanoTime();
        OuicheListMobileExporter.MobileExport export = OuicheListMobileExporter.write(target, Instant.now());
        long writtenNanos = System.nanoTime();

        logger.info("OuicheList mobile export: recompute {} ms, write {} ms",
                (computedNanos - startNanos) / 1_000_000, (writtenNanos - computedNanos) / 1_000_000);
        return export;
    }

    private static Path todayFile() {
        return Paths.get(FilePaths.outputPath,
                OuicheListMobileExporter.defaultFileName(LocalDate.now()));
    }

    private static void showResult(OuicheListMobileExporter.MobileExport export, Path target) {
        StringBuilder message = new StringBuilder();
        message.append(export.entryCount()).append(" entries written to:\n").append(target);
        Alert.AlertType alertType = Alert.AlertType.INFORMATION;
        if (export.skippedWithoutPasscode() > 0) {
            alertType = Alert.AlertType.WARNING;
            message.append("\n\n").append(export.skippedWithoutPasscode())
                    .append(" wanted cards were not exported because they have no passcode.");
        }
        Alert alert = new Alert(alertType);
        alert.setTitle("OuicheList mobile");
        alert.setHeaderText("OuicheList mobile exported");
        alert.setContentText(message.toString());
        if (!export.skippedCards().isEmpty()) {
            alert.getDialogPane().setExpandableContent(skippedCardsArea(export));
        }
        alert.show();
    }

    /**
     * The cards left out, one line each, with the reason and where they are wanted.
     */
    private static TextArea skippedCardsArea(OuicheListMobileExporter.MobileExport export) {
        StringBuilder details = new StringBuilder();
        for (OuicheListMobileExporter.SkippedCard skippedCard : export.skippedCards()) {
            details.append(skippedCard.describe()).append('\n');
        }
        TextArea area = new TextArea(details.toString());
        area.setEditable(false);
        area.setWrapText(false);
        area.setPrefRowCount(12);
        return area;
    }

    private static void showError(Exception exception) {
        Alert alert = new Alert(Alert.AlertType.ERROR);
        alert.setTitle("OuicheList mobile");
        alert.setHeaderText("The OuicheList mobile file could not be written.");
        alert.setContentText(String.valueOf(exception.getMessage()));
        alert.show();
    }
}
