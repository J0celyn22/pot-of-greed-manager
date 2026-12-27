package Controller;

import Model.CardsLists.OuicheList;
import Model.CardsLists.OuicheListIO;
import Model.CardsLists.SavedOuicheListFreshness;
import javafx.application.Platform;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static Model.FilePaths.outputPath;

/**
 * Uses the saved OuicheList ({@code OuicheListDetailed.txt}, written by the Save button) instead of a regeneration when
 * the OuicheList tab opens, if it is still current ({@code ouichelist.md}, point 4, {@code [S4-79]}), and marks the
 * list as modified when an incremental update changes it ({@code [S4-21]}, {@code [S4-80]} "Ask on closing").
 */
public final class SavedOuicheListLoader {

    /**
     * File name of the saved detailed OuicheList, in the output folder.
     */
    static final String SAVED_FILE_NAME = "OuicheListDetailed.txt";
    private static final Logger logger = LoggerFactory.getLogger(SavedOuicheListLoader.class);

    private SavedOuicheListLoader() {
        /* static utility */
    }

    /**
     * Makes every incremental update of the OuicheList mark it as modified, so that the Unsaved Changes dialog
     * offers to save it on closing. Call once.
     */
    public static void registerChangeTracking() {
        AtomicBoolean pending = new AtomicBoolean();
        OuicheList.setSynchronisationScheduler(() -> {
            if (pending.compareAndSet(false, true)) {
                Platform.runLater(() -> {
                    pending.set(false);
                    if (!OuicheList.synchronise()) {
                        return;
                    }
                    if (OuicheList.isStructureChangedByLastSynchronisation()) {
                        UserInterfaceFunctions.refreshOuicheListView();
                    } else {
                        UserInterfaceFunctions.refreshOuicheListViewForAffectedGroups(
                                CardGroupRegistry.ownerKeys(OuicheList.getSectionsChangedByLastSynchronisation()));
                    }
                });
            }
        });
        OuicheList.setChangeListener(() -> {
            CollectionStateTracker.markOuicheListDirty();
            ViewRefreshCoordinator.triggerTabDirtyIndicatorUpdate();
        });
    }

    /**
     * Loads the saved OuicheList when no source changed after it. My Collection and the Decks and Collections
     * are loaded first when they are not (the list is only valid next to them). Nothing is replaced when the
     * saved list cannot be used; the caller then generates the list.
     *
     * @return {@code true} when the in-memory OuicheList now comes from the saved file
     */
    public static boolean loadIfUsable() {
        try {
            if (CollectionFileIO.filePath == null || CollectionFileIO.folderPath == null) {
                return false;
            }
            Path savedFile = Path.of(outputPath, SAVED_FILE_NAME);
            List<Path> sources = new ArrayList<>();
            sources.add(CollectionFileIO.filePath.toPath());
            sources.add(CollectionFileIO.folderPath.toPath());
            // The date rule cannot see modifications that are not saved yet.
            if (CollectionStateTracker.isMyCollectionDirty()
                    || CollectionStateTracker.isAnyDeckOrCollectionDirty()
                    || !SavedOuicheListFreshness.isUsable(savedFile, sources)) {
                return false;
            }
            if (!CollectionFileIO.isMyCollectionLoaded()) {
                CollectionFileIO.loadCollectionFile();
            }
            if (!CollectionFileIO.isDecksAndCollectionLoaded()) {
                CollectionFileIO.loadDecksAndCollectionsDirectory();
            }
            long startNanos = System.nanoTime();
            if (!OuicheListIO.loadSavedOuicheList(savedFile.toString())) {
                return false;
            }
            OuicheList.startTracking(OuicheList.getMyCardsCollection(), CollectionStateTracker.getDecksList());
            CollectionStateTracker.ensureCardPagesGenerated();
            CollectionFileIO.setDetailedOuicheListLoaded(true);
            logger.info("OuicheList loaded from {} in {} ms", savedFile,
                    (System.nanoTime() - startNanos) / 1_000_000);
            return true;
        } catch (Exception exception) {
            logger.warn("Saved OuicheList cannot be used, it will be generated", exception);
            return false;
        }
    }
}
