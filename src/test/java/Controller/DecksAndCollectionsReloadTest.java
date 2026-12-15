package Controller;

import Model.CardsLists.Deck;
import Model.CardsLists.DecksAndCollectionsList;
import Model.CardsLists.ThemeCollection;
import javafx.application.Platform;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The Load button of the Decks and Collections tab reloads the folder from disk, even when something is already
 * loaded ({@code decks-and-collections.md}, "Points to validate", 3, {@code [S4-89]}); the confirmation before
 * discarding unsaved changes is decided from {@link DecksAndCollectionsReload#hasUnsavedChanges()}.
 *
 * <p>Partitions. State before: nothing loaded / loaded and unchanged / loaded with unsaved changes. Disk since the
 * load: unchanged / a Deck added, a Collection removed, a file edited / another folder chosen with Browse. Folder:
 * valid / not configured / missing. Unsaved marks: none / on Decks / on Collections. Result: the list reflects the
 * disk, the marks are cleared, and on failure the previous list and marks are kept.</p>
 */
class DecksAndCollectionsReloadTest {

    @TempDir
    Path folder;

    private File savedFolderPath;
    private DecksAndCollectionsList savedList;
    private boolean savedLoadedFlag;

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

    private static List<String> deckNames(DecksAndCollectionsList list) {
        List<String> names = new ArrayList<>();
        for (Deck deck : list.getDecks()) {
            names.add(deck.getName());
        }
        names.sort(String::compareTo);
        return names;
    }

    private static List<String> collectionNames(DecksAndCollectionsList list) {
        List<String> names = new ArrayList<>();
        for (ThemeCollection collection : list.getCollections()) {
            names.add(collection.getName());
        }
        names.sort(String::compareTo);
        return names;
    }

    @BeforeEach
    void rememberStaticState() {
        savedFolderPath = CollectionFileIO.folderPath;
        savedList = CollectionStateTracker.getDecksList();
        savedLoadedFlag = CollectionFileIO.isDecksAndCollectionLoaded();
        CollectionStateTracker.clearAllDirtyDecksAndCollections();
        CollectionFileIO.folderPath = folder.toFile();
        CollectionStateTracker.setDecksList(null);
        CollectionFileIO.setDecksAndCollectionLoaded(false);
    }

    @AfterEach
    void restoreStaticState() {
        CollectionStateTracker.clearAllDirtyDecksAndCollections();
        CollectionFileIO.folderPath = savedFolderPath;
        CollectionStateTracker.setDecksList(savedList);
        CollectionFileIO.setDecksAndCollectionLoaded(savedLoadedFlag);
    }

    private void write(Path directory, String fileName, String... lines) throws IOException {
        Files.write(directory.resolve(fileName), List.of(lines));
    }

    @Test
    @DisplayName("Nothing loaded yet: Load reads the folder and marks it loaded")
    void reload_nothingLoaded_loads() throws Exception {
        write(folder, "Solo.ydk", "#main");

        DecksAndCollectionsReload.reload();

        assertEquals(List.of("Solo"), deckNames(CollectionStateTracker.getDecksList()));
        assertTrue(CollectionFileIO.isDecksAndCollectionLoaded());
    }

    @Test
    @DisplayName("Already loaded, disk changed since: Load shows a Deck added, a Collection removed and a file edited")
    void reload_loadedThenDiskChanged_reflectsDisk() throws Exception {
        write(folder, "Solo.ydk", "#main", "111");
        write(folder, "Gone.ytc", "222");
        DecksAndCollectionsReload.reload();
        DecksAndCollectionsList first = CollectionStateTracker.getDecksList();

        write(folder, "Added.ydk", "#main");
        write(folder, "Solo.ydk", "#main", "111", "333");
        Files.delete(folder.resolve("Gone.ytc"));
        DecksAndCollectionsReload.reload();

        DecksAndCollectionsList second = CollectionStateTracker.getDecksList();
        assertNotSame(first, second);
        assertEquals(List.of("Added", "Solo"), deckNames(second));
        assertTrue(second.getCollections().isEmpty());
        assertEquals(2, second.getDecks().stream().filter(deck -> "Solo".equals(deck.getName()))
                .findFirst().orElseThrow().getMainDeck().size());
    }

    @Test
    @DisplayName("Already loaded and unchanged on disk: Load gives an equivalent list")
    void reload_unchangedDisk_sameContent() throws Exception {
        write(folder, "Hero.ytc", "111", "#Linked decks", "Main");
        write(folder, "Main.ydk", "#main");
        write(folder, "Solo.ydk", "#main");
        DecksAndCollectionsReload.reload();
        List<String> collectionsBefore = collectionNames(CollectionStateTracker.getDecksList());
        List<String> decksBefore = deckNames(CollectionStateTracker.getDecksList());

        DecksAndCollectionsReload.reload();

        assertEquals(collectionsBefore, collectionNames(CollectionStateTracker.getDecksList()));
        assertEquals(decksBefore, deckNames(CollectionStateTracker.getDecksList()));
    }

    @Test
    @DisplayName("Unsaved changes: they are reported before the reload, discarded by it, and the marks are cleared")
    void reload_withUnsavedChanges_discardsThem() throws Exception {
        write(folder, "Solo.ydk", "#main");
        write(folder, "Hero.ytc", "111");
        DecksAndCollectionsReload.reload();
        assertFalse(DecksAndCollectionsReload.hasUnsavedChanges());
        DecksAndCollectionsList list = CollectionStateTracker.getDecksList();
        list.getDecks().get(0).setName("Renamed in memory");
        CollectionStateTracker.markDirty(list.getDecks().get(0));
        CollectionStateTracker.markDirty(list.getCollections().get(0));
        assertTrue(DecksAndCollectionsReload.hasUnsavedChanges());

        DecksAndCollectionsReload.reload();

        assertFalse(DecksAndCollectionsReload.hasUnsavedChanges());
        assertEquals(List.of("Solo"), deckNames(CollectionStateTracker.getDecksList()));
    }

    @Test
    @DisplayName("Unsaved marks on a Collection only, or on a Deck only, are both reported")
    void hasUnsavedChanges_eachKindOfMark() throws Exception {
        write(folder, "Solo.ydk", "#main");
        write(folder, "Hero.ytc", "111");
        DecksAndCollectionsReload.reload();
        DecksAndCollectionsList list = CollectionStateTracker.getDecksList();

        CollectionStateTracker.markDirty(list.getCollections().get(0));
        assertTrue(DecksAndCollectionsReload.hasUnsavedChanges());
        CollectionStateTracker.clearAllDirtyDecksAndCollections();
        CollectionStateTracker.markDirty(list.getDecks().get(0));
        assertTrue(DecksAndCollectionsReload.hasUnsavedChanges());
    }

    @Test
    @DisplayName("Browse to another folder then Load: the new folder is read")
    void reload_afterChoosingAnotherFolder_readsIt(@TempDir Path otherFolder) throws Exception {
        write(folder, "Old.ydk", "#main");
        DecksAndCollectionsReload.reload();
        write(otherFolder, "Fresh.ydk", "#main");

        CollectionFileIO.folderPath = otherFolder.toFile();
        DecksAndCollectionsReload.reload();

        assertEquals(List.of("Fresh"), deckNames(CollectionStateTracker.getDecksList()));
    }

    @Test
    @DisplayName("No folder configured: Load fails and keeps the list and the unsaved marks")
    void reload_noFolder_changesNothing() throws Exception {
        write(folder, "Solo.ydk", "#main");
        DecksAndCollectionsReload.reload();
        DecksAndCollectionsList before = CollectionStateTracker.getDecksList();
        CollectionStateTracker.markDirty(before.getDecks().get(0));
        CollectionFileIO.folderPath = null;

        assertThrows(IllegalStateException.class, DecksAndCollectionsReload::reload);

        assertSame(before, CollectionStateTracker.getDecksList());
        assertTrue(DecksAndCollectionsReload.hasUnsavedChanges());
    }

    @Test
    @DisplayName("Folder that does not exist: Load fails and keeps the list and the unsaved marks")
    void reload_missingFolder_changesNothing() throws Exception {
        write(folder, "Solo.ydk", "#main");
        DecksAndCollectionsReload.reload();
        DecksAndCollectionsList before = CollectionStateTracker.getDecksList();
        CollectionStateTracker.markDirty(before.getDecks().get(0));
        CollectionFileIO.folderPath = folder.resolve("missing").toFile();

        assertThrows(Exception.class, DecksAndCollectionsReload::reload);

        assertSame(before, CollectionStateTracker.getDecksList());
        assertTrue(DecksAndCollectionsReload.hasUnsavedChanges());
    }

    @Test
    @DisplayName("The selection is cleared by a reload, as it refers to elements of the former list")
    void reload_clearsTheSelection() throws Exception {
        write(folder, "Solo.ydk", "#main");
        DecksAndCollectionsReload.reload();
        SelectionManager.selectElement(new Model.CardsLists.CardElement(new Model.CardsLists.Card()));

        DecksAndCollectionsReload.reload();

        assertTrue(SelectionManager.getSelectedMiddleElements().isEmpty());
    }
}
