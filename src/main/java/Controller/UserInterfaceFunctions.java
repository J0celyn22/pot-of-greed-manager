package Controller;

import Model.CardsLists.DecksAndCollectionsList;
import javafx.scene.control.TextField;
import javafx.scene.media.Media;
import javafx.scene.media.MediaPlayer;
import javafx.stage.DirectoryChooser;
import javafx.stage.FileChooser;
import javafx.stage.Stage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Class containing all functions called by the user interface.
 */
public class UserInterfaceFunctions {
    //private static String dateTime = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss"));
    //private static final String outputPath = ".\\Output\\"/* + dateTime + "\\"*/;
    //private static final String outputPathLists = outputPath + "Lists\\";

    public static DecksAndCollectionsList getDecksList() {
        return CollectionStateTracker.getDecksList();
    }

    private static final Logger logger = LoggerFactory.getLogger(UserInterfaceFunctions.class);
    // ── Pending UI-action state ─────────────────────────────────────────────────
    // Delegates to PendingUiActionState; kept here so existing call sites are unaffected.

    public static void setPendingDecksFullRebuild() {
        PendingUiActionState.setPendingDecksFullRebuild();
    }

    public static void setPendingDecksExpandTarget(Object target) {
        PendingUiActionState.setPendingDecksExpandTarget(target);
    }

    public static Object getAndClearPendingDecksExpandTarget() {
        return PendingUiActionState.getAndClearPendingDecksExpandTarget();
    }

    public static boolean getAndClearPendingDecksFullRebuild() {
        return PendingUiActionState.getAndClearPendingDecksFullRebuild();
    }

    public static void setPendingDecksScrollTarget(Object target) {
        PendingUiActionState.setPendingDecksScrollTarget(target);
    }

    public static Object getAndClearPendingDecksScrollTarget() {
        return PendingUiActionState.getAndClearPendingDecksScrollTarget();
    }

    public static void setPendingDecksRenameTarget(Object target) {
        PendingUiActionState.setPendingDecksRenameTarget(target);
    }

    public static void setPendingRenameTarget(Object target) {
        PendingUiActionState.setPendingRenameTarget(target);
    }

    public static Object getAndClearPendingDecksRenameTarget() {
        return PendingUiActionState.getAndClearPendingDecksRenameTarget();
    }

    public static void setPendingDecksCreateCollectionData(Object[] data) {
        PendingUiActionState.setPendingDecksCreateCollectionData(data);
    }

    public static Object[] getAndClearPendingDecksCreateCollectionData() {
        return PendingUiActionState.getAndClearPendingDecksCreateCollectionData();
    }

    // ── Dirty tracking ────────────────────────────────────────────────────────────
    // Delegates to CollectionStateTracker; kept here so existing call sites are unaffected.

    public static void markDirty(Object deckOrCollection) {
        CollectionStateTracker.markDirty(deckOrCollection);
    }

    public static void markMyCollectionDirty() {
        CollectionStateTracker.markMyCollectionDirty();
    }

    public static boolean isDirty(Object deckOrCollection) {
        return CollectionStateTracker.isDirty(deckOrCollection);
    }

    public static boolean isMyCollectionDirty() {
        return CollectionStateTracker.isMyCollectionDirty();
    }

    public static boolean isAnyDeckOrCollectionDirty() {
        return CollectionStateTracker.isAnyDeckOrCollectionDirty();
    }

    public static void clearDirty(Object obj) {
        CollectionStateTracker.clearDirty(obj);
    }

    public static void clearAllDirtyDecksAndCollections() {
        CollectionStateTracker.clearAllDirtyDecksAndCollections();
    }

    public static void clearMyCollectionDirty() {
        CollectionStateTracker.clearMyCollectionDirty();
    }

    public static void markOuicheListDirty() {
        CollectionStateTracker.markOuicheListDirty();
    }

    public static boolean isOuicheListDirty() {
        return CollectionStateTracker.isOuicheListDirty();
    }

    public static void clearOuicheListDirty() {
        CollectionStateTracker.clearOuicheListDirty();
    }

    // ── Save methods ──────────────────────────────────────────────────────────────

    private static void ensureCardPagesGenerated() {
        CollectionStateTracker.ensureCardPagesGenerated();
    }

    /**
     * Clears the card-pages-generated flag so that the next export action
     * triggers a fresh full-database HTML export pass.
     * Call this whenever {@link Model.FilePaths#outputPath} changes.
     */
    public static void resetCardPagesGenerated() {
        CollectionStateTracker.resetCardPagesGenerated();
    }

    /**
     * Marks every deck and collection in the currently loaded Decks and Collections List as dirty.
     */
    public static void markAllDecksAndCollectionsDirty() {
        CollectionStateTracker.markAllDecksAndCollectionsDirty();
    }

    // ── Persistence (My Collection / Decks / Collections) ───────────────────────
    // Delegates to CollectionPersistenceService; kept here so existing call sites are unaffected.

    public static void saveMyCollection() throws Exception {
        CollectionPersistenceService.saveMyCollection();
    }

    public static void saveAllDecksAndCollections() throws Exception {
        CollectionPersistenceService.saveAllDecksAndCollections();
    }

    public static void registerTabDirtyIndicatorUpdater(Runnable updater) {
        ViewRefreshCoordinator.registerTabDirtyIndicatorUpdater(updater);
    }

    // Setter and getter for decksList.
    public static void setDecksList(DecksAndCollectionsList list) {
        CollectionStateTracker.setDecksList(list);
    }

    /**
     * Returns the status of whether the Ouiche list is loaded.
     *
     * @return true if the Ouiche list is loaded, false otherwise.
     */
    public static Boolean getOuicheListIsLoaded() {
        return CollectionFileIO.isOuicheListLoaded();
    }

    /**
     * Reads the default file and folder paths from a file named "default_folders.txt".
     * The file is expected to contain two lines, the first line being the path to the
     * collection save file, and the second line being the path to the folder containing
     * all the decks.
     * <p>
     * If the file does not exist or there is an error reading the file, the default paths
     * are not changed.
     */
    public static void readPathsFromFile() {
        CollectionFileIO.readPathsFromFile();
    }

    /**
     * @param filePath The path to the collection save file.
     * @param folderPath The path to the folder containing all the decks.
     * @param thirdPartyListPath The path to the third party list.
     */
    public static void savePathsToFile(File filePath, File folderPath, File thirdPartyListPath) {
        CollectionFileIO.savePathsToFile(filePath, folderPath, thirdPartyListPath);
    }
    /**
     * Generates the detailed ouiche list in both list and mosaic formats.
     * <p>
     * If the collection and decks and collections have not been loaded yet,
     * they are loaded first. The detailed ouiche list is then saved to
     * files in the directory specified by {@code outputPathLists}, both as
     * a list and as a mosaic. Additionally, the available cards are saved
     * as a list and a mosaic, both with and without the "Complete" tag.
     * <p>
     * If there is an error writing to the file, it is logged and otherwise ignored.
     */
    public static void generateOuicheListFunction() {
        OuicheListGenerationService.generateOuicheListFunction();
    }

    /**
     * Generate archetypes lists from the list of all cards, and generate HTML files
     * from these lists.
     * <p>
     * The archetypes lists are generated from the list of all cards, which is also
     * automatically generated. Then, the HTML files are generated from these lists.
     * The HTML files are saved in a directory named "Archetypes" in the output
     * directory.
     * <p>
     * If there is an error writing to the file, it is not handled. You can log an
     * error message or handle it as needed.
     * @throws Exception
     */
    public static void generateArchetypesListsFunction() throws Exception {
        OuicheListGenerationService.generateArchetypesListsFunction();
    }

    // ── File browse/load/export ──────────────────────────────────────────────────
    // Delegates to CollectionFileIO; kept here so existing call sites are unaffected.

    public static void browseCollectionFile(FileChooser fileChooser, Stage primaryStage, TextField collectionFileField) {
        CollectionFileIO.browseCollectionFile(fileChooser, primaryStage, collectionFileField);
    }

    public static void loadCollectionFile() throws Exception {
        CollectionFileIO.loadCollectionFile();
    }

    public static void exportCollectionFile() throws Exception {
        CollectionFileIO.exportCollectionFile();
    }

    public static void browseDecksAndCollectionsDirectory(DirectoryChooser folderChooser, Stage primaryStage, TextField decksAndCollectionDirectoryField) {
        CollectionFileIO.browseDecksAndCollectionsDirectory(folderChooser, primaryStage, decksAndCollectionDirectoryField);
    }

    public static void loadDecksAndCollectionsDirectory() throws Exception {
        CollectionFileIO.loadDecksAndCollectionsDirectory();
    }

    public static void exportDecksAndCollectionsDirectory() throws Exception {
        CollectionFileIO.exportDecksAndCollectionsDirectory();
    }

    public static void browseThirdPartyAvailableCards(FileChooser fileChooser, Stage primaryStage, TextField thirdPartyAvailableCardsField) {
        CollectionFileIO.browseThirdPartyAvailableCards(fileChooser, primaryStage, thirdPartyAvailableCardsField);
    }

    public static void browseOuicheList(FileChooser fileChooser, Stage primaryStage, TextField ouicheListField) {
        CollectionFileIO.browseOuicheList(fileChooser, primaryStage, ouicheListField);
    }

    public static void loadThirdPartyAvailableCards() throws Exception {
        CollectionFileIO.loadThirdPartyAvailableCards();
    }

    public static void loadOuicheList() throws Exception {
        CollectionFileIO.loadOuicheList();
    }

    /**
     * Generates a list of third-party cards needed by comparing the OuicheList
     * with a third-party available cards list. If the third-party list or the OuicheList
     * is not already loaded, it attempts to load them from previously selected files.
     *
     * @throws Exception If an error occurs during loading the third-party or OuicheList files.
     */
    public static void generateThirdPartyList() throws Exception {
        OuicheListGenerationService.generateThirdPartyList();
    }

    /**
     * Saves the list of third-party cards needed to the file "3rdPartyList.txt" in the
     * directory specified by outputPath.
     *
     * @throws IOException If the file could not be created.
     */
    public static void saveThirdPartyList() throws IOException {
        OuicheListGenerationService.saveThirdPartyList();
    }

    /**
     * Generates the OuicheList by calling {@link #generateOuicheListFunction()} and
     * plays a laugh sound when finished.
     *
     * @throws RuntimeException If an exception occurs during generation.
     */
    public static void generateOuicheList() {
        OuicheListGenerationService.generateOuicheList();
    }

    /**
     * Saves the OuicheList to the file "OuicheListDetailed.txt" in the
     * directory specified by outputPath.
     *
     * @throws IOException If the file could not be created.
     */
    public static void saveOuicheList() throws IOException {
        OuicheListGenerationService.saveOuicheList();
    }

    /**
     * Generates the OuicheList by calling {@link #generateOuicheListTypeFunction()} and
     * plays a laugh sound when finished.
     *
     * @throws RuntimeException If an exception occurs during generation.
     */
    public static void generateOuicheListType() {
        OuicheListGenerationService.generateOuicheListType();
    }

    /**
     * Generates the OuicheList by calling
     * {@link Model.CardsLists.OuicheList#createOuicheList(Model.CardsLists.OwnedCardsCollection, DecksAndCollectionsList)}
     * and generates several sublists of the OuicheList based on the different types of cards.
     *
     * @throws RuntimeException if an exception occurs during generation.
     */
    public static void generateOuicheListTypeFunction() {
        OuicheListGenerationService.generateOuicheListTypeFunction();
    }
    // ── View-refresh coordination ────────────────────────────────────────────────
    // Delegates to ViewRefreshCoordinator; kept here so existing call sites are unaffected.

    /**
     * Plays the Pot of Greed's laugh sound effect.
     * <p>
     * The sound effect is loaded from the file "PotOfGreedLaugh.mp3" in the resources
     * directory. If the file does not exist, the method does nothing.
     */
    public static void playLaughSound() {
        playSoundEffect("PotOfGreedLaugh.mp3");
    }

    /**
     * Plays the sound effect used by the camera scanner when a detected card has more than one
     * artwork, cueing the user to pick one from the artwork gallery before it moves on to
     * whatever card is detected next.
     * <p>
     * The sound effect is loaded from the file "Millennium.mp3" in the resources directory. If
     * the file does not exist, the method does nothing.
     */
    public static void playMillenniumSound() {
        playSoundEffect("Millennium.mp3");
    }

    /**
     * Shared by {@link #playLaughSound()} and {@link #playMillenniumSound()}: loads {@code
     * fileName} from the resources directory — falling back the same way {@code
     * playLaughSound()} always has, from the project-root-relative path (running from an IDE) to
     * the working-directory-relative one (running from a packaged build) — and plays it.
     *
     * @param fileName the resource file's name, e.g. "PotOfGreedLaugh.mp3"
     */
    private static void playSoundEffect(String fileName) {
        String audioFilePath = "." + File.separator + "src" + File.separator + "main"
                + File.separator + "resources" + File.separator + fileName;
        if (!new File(audioFilePath).exists()) {
            audioFilePath = "resources" + File.separator + fileName;
        }
        Media media = new Media(new File(audioFilePath).toURI().toString());
        MediaPlayer mediaPlayer = new MediaPlayer(media);

        // Play the audio
        mediaPlayer.play();
    }

    public static void registerOwnedCollectionRefresher(Runnable refresher) {
        ViewRefreshCoordinator.registerOwnedCollectionRefresher(refresher);
    }

    public static void registerOuicheListRefresher(Runnable refresher) {
        ViewRefreshCoordinator.registerOuicheListRefresher(refresher);
    }

    public static void unregisterOuicheListRefresher(Runnable refresher) {
        ViewRefreshCoordinator.unregisterOuicheListRefresher(refresher);
    }

    public static void refreshOuicheListView() {
        ViewRefreshCoordinator.refreshOuicheListView();
    }

    /**
     * To be called instead of {@link #refreshOuicheListView()} after a modification of My Collection or of the
     * Decks and Collections. A followed list refreshes, once synchronised, only what changed; refreshing it here
     * as well would redraw every grid a first time, before the change reached the list.
     */
    public static void refreshOuicheListViewAfterEdit() {
        if (Model.CardsLists.OuicheList.isTracking()) {
            Model.CardsLists.OuicheList.requestSynchronisation();
        } else {
            refreshOuicheListView();
        }
    }

    /**
     * Scoped counterpart to {@link #refreshOuicheListView()}: refreshes only the OuicheList
     * grids for the {@link CardGroupRegistry} owners in {@code affectedOwners},
     * instead of rebuilding/sweeping the whole OuicheList tab. See
     * {@link CardGroupRegistry#refreshGridViewsForAffectedGroups} for what counts as
     * an owner and {@link OuicheListController#refreshOuicheListContentForAffectedGroups}
     * for the fallback to a full refresh when tree membership changed.
     *
     * @param affectedOwners the owners whose OuicheList slot was just filled; {@code null} or
     *                       empty means nothing was filled and this is a no-op
     */
    public static void refreshOuicheListViewForAffectedGroups(Set<Object> affectedOwners) {
        ViewRefreshCoordinator.refreshOuicheListViewForAffectedGroups(affectedOwners);
    }

    public static void registerOuicheListAffectedGroupsRefresher(Consumer<Set<Object>> refresher) {
        ViewRefreshCoordinator.registerOuicheListAffectedGroupsRefresher(refresher);
    }

    public static void triggerTabDirtyIndicatorUpdate() {
        ViewRefreshCoordinator.triggerTabDirtyIndicatorUpdate();
    }

    /**
     * Updates only the tab dirty-indicator, skipping the archetype-glow refresh
     * sweep. See {@link ViewRefreshCoordinator#updateTabDirtyIndicatorOnly()} for
     * when this is safe to use instead of {@link #triggerTabDirtyIndicatorUpdate()}.
     */
    public static void updateTabDirtyIndicatorOnly() {
        ViewRefreshCoordinator.updateTabDirtyIndicatorOnly();
    }

    public static void registerDecksTreeRefresher(Runnable refresher) {
        ViewRefreshCoordinator.registerDecksTreeRefresher(refresher);
    }

    public static void unregisterDecksTreeRefresher(Runnable refresher) {
        ViewRefreshCoordinator.unregisterDecksTreeRefresher(refresher);
    }

    public static void registerArchetypesRefresher(Runnable refresher) {
        ViewRefreshCoordinator.registerArchetypesRefresher(refresher);
    }

    public static void unregisterArchetypesRefresher(Runnable refresher) {
        ViewRefreshCoordinator.unregisterArchetypesRefresher(refresher);
    }

    public static void refreshArchetypesView() {
        ViewRefreshCoordinator.refreshArchetypesView();
    }

    public static void registerDecksCollectionsRefresher(Runnable refresher) {
        ViewRefreshCoordinator.registerDecksCollectionsRefresher(refresher);
    }

    public static void registerDecksAffectedOwnersRefresher(Consumer<Set<Object>> refresher) {
        ViewRefreshCoordinator.registerDecksAffectedOwnersRefresher(refresher);
    }

    public static void refreshDecksAndCollectionsViewForAffectedOwners(Set<Object> affectedOwners) {
        ViewRefreshCoordinator.refreshDecksAndCollectionsViewForAffectedOwners(affectedOwners);
    }

    public static void refreshDecksAndCollectionsView() {
        ViewRefreshCoordinator.refreshDecksAndCollectionsView();
    }

    public static void unregisterOwnedCollectionRefresher(Runnable refresher) {
        ViewRefreshCoordinator.unregisterOwnedCollectionRefresher(refresher);
    }

    public static void refreshOwnedCollectionView() {
        ViewRefreshCoordinator.refreshOwnedCollectionView();
    }

    public static Object getAndClearPendingRenameTarget() {
        return PendingUiActionState.getAndClearPendingRenameTarget();
    }

    public static void registerOwnedCollectionStructureRefresher(Runnable refresher) {
        ViewRefreshCoordinator.registerOwnedCollectionStructureRefresher(refresher);
    }

    public static void refreshOwnedCollectionStructure() {
        ViewRefreshCoordinator.refreshOwnedCollectionStructure();
    }

    public static void triggerDecksStructureRefresh() {
        ViewRefreshCoordinator.triggerDecksStructureRefresh();
    }

    /**
     * Saves a single {@link Model.CardsLists.Deck} or {@link Model.CardsLists.ThemeCollection}
     * (plus any dirty linked decks when saving a collection) to disk, then clears their dirty
     * flags and updates the tab title indicator.
     * <p>
     * Unlike {@link #saveAllDecksAndCollections()}, this method always writes the target object
     * regardless of its current dirty state, making it suitable for an explicit per-item Save button.
     * </p>
     *
     * @param obj the {@code Deck} or {@code ThemeCollection} to save
     * @throws Exception if the underlying file-write fails
     */
    public static void saveSingleDeckOrCollection(Object obj) throws Exception {
        CollectionPersistenceService.saveSingleDeckOrCollection(obj);
    }
}