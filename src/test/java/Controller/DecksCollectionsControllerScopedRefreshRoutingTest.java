package Controller;

import Model.CardsLists.*;
import View.DataTreeItem;
import View.SharedCollectionTab.TabType;
import javafx.application.Platform;
import javafx.scene.control.TreeItem;
import javafx.scene.control.TreeView;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Partition tests for {@link DecksCollectionsController#refreshDecksAndCollectionsContentForAffectedOwners},
 * the scoped-refresh path built mid-investigation to stop every card-level edit from forcing a
 * full {@link DecksCollectionsController#displayDecksAndCollections()} rebuild. Each branch is
 * distinct and worth covering on its own:
 *
 * <ul>
 *   <li>{@link ThemeCollection} owner, tree already displayed, owner found as a top-level item
 *       -- scoped path only ({@link #themeCollectionOwner_treeAlreadyDisplayed_foundAtTopLevel_usesScopedPathOnly}).</li>
 *   <li>{@link Deck} owner -- currently <b>always</b> falls back to a full rebuild. This is a
 *       known, deliberate, documented gap (see the method's own javadoc), not a bug --
 *       {@link #deckOwner_alwaysFallsBackToFullRebuild} asserts this current behavior explicitly,
 *       so it fails loudly the day someone scopes this case too, rather than silently starting to
 *       pass differently.</li>
 *   <li>Tree not yet displayed ({@code decksAndCollectionsTreeView == null}) -- falls back
 *       ({@link #treeNotYetDisplayed_fallsBackToFullRebuild}).</li>
 *   <li>Owner not found as an existing top-level tree item -- falls back
 *       ({@link #ownerNotFoundAsTopLevelItem_fallsBackToFullRebuild}).</li>
 * </ul>
 *
 * <h2>How the fixtures are built, and why</h2>
 * {@link DecksCollectionsController#displayDecksAndCollections()} itself needs a real
 * {@code SharedCollectionTab} (for its content pane) and {@code RealMainController} (to wire the
 * finished tree back) -- heavy UI objects with their own resource loading. None of that is
 * actually exercised by the branch logic under test here: every test either never lets {@code
 * displayDecksAndCollections()} run for real (it is stubbed via {@link Mockito#spy} before being
 * called, so its real body -- and therefore {@code decksTab}/{@code coordinator} -- is never
 * touched), or needs a tree that is already "displayed" going in. For the latter, this suite
 * builds the tree the exact same way {@code displayDecksAndCollections()} does --
 * {@link DecksCollectionsController#createThemeCollectionTreeItem} wrapped in a {@link
 * DataTreeItem} root and a plain {@link TreeView} -- and installs it via reflection onto the
 * otherwise-untouched private {@code decksAndCollectionsTreeView} field, since the class exposes
 * no public setter (only {@link DecksCollectionsController#getDecksAndCollectionsTreeView()}).
 * This is the one place in this suite reflection is used, and only to reach a field this method
 * itself would otherwise have set via a full rebuild -- not to bypass any logic under test.
 *
 * <p>{@link Mockito#spy} on a real, already-constructed instance copies its current field state
 * (including a tree installed this way) into the spy, so stubbing {@code
 * displayDecksAndCollections()} on the spy and then calling {@code
 * refreshDecksAndCollectionsContentForAffectedOwners} on that same spy still operates on the
 * exact tree built above -- and because the executing object's runtime type is the spy, {@code
 * refreshDecksAndCollectionsContentForAffectedOwners}'s own internal {@code
 * this.displayDecksAndCollections()} call is intercepted too, letting {@link
 * Mockito#verify} count it.
 */
class DecksCollectionsControllerScopedRefreshRoutingTest {

    private DecksAndCollectionsList originalDecksList;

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

    private static Card card(String name) {
        Card newCard = new Card();
        newCard.setName_EN(name);
        return newCard;
    }

    private static Deck deck(String name) {
        Deck newDeck = new Deck();
        newDeck.setName(name);
        return newDeck;
    }

    private static ThemeCollection themeCollection(String name) {
        ThemeCollection collection = new ThemeCollection();
        collection.setName(name);
        return collection;
    }

    /**
     * {@code coordinator}/{@code cardWidthProperty}/{@code cardHeightProperty}/{@code decksTab}
     * are only ever dereferenced inside {@code displayDecksAndCollections()}'s real body -- see
     * class javadoc for why every test here either never lets that run for real, or doesn't need
     * it to.
     */
    private static DecksCollectionsController newController() {
        return new DecksCollectionsController(null, null, null, null);
    }

    private static void installTreeView(DecksCollectionsController controller, TreeView<String> treeView)
            throws Exception {
        Field field = DecksCollectionsController.class.getDeclaredField("decksAndCollectionsTreeView");
        field.setAccessible(true);
        field.set(controller, treeView);
    }

    private static TreeView<String> emptyDisplayedTree() {
        DataTreeItem<Object> root = new DataTreeItem<>("Decks and Collections", "ROOT");
        root.setExpanded(true);
        return new TreeView<>(root);
    }

    @SuppressWarnings("unchecked")
    private static DataTreeItem<Object> topLevelItemFor(DecksCollectionsController controller, Object owner) {
        TreeItem<String> root = controller.getDecksAndCollectionsTreeView().getRoot();
        for (TreeItem<String> child : root.getChildren()) {
            if (child instanceof DataTreeItem<?> dataChild && dataChild.getData() == owner) {
                return (DataTreeItem<Object>) dataChild;
            }
        }
        return null;
    }

    private static TreeItem<String> findSectionByLabel(DataTreeItem<Object> parent, String label) {
        for (TreeItem<String> child : parent.getChildren()) {
            if (label.equals(child.getValue())) {
                return child;
            }
        }
        return null;
    }

    private static TreeItem<String> findSectionByData(DataTreeItem<Object> parent, Object data) {
        for (TreeItem<String> child : parent.getChildren()) {
            if (child instanceof DataTreeItem<?> dataChild && data.equals(dataChild.getData())) {
                return child;
            }
        }
        return null;
    }

    @BeforeEach
    void setUp() {
        originalDecksList = UserInterfaceFunctions.getDecksList();
        CardGroupRegistryTestSupport.resetRegistries();
        DecksCollectionsController.setHideArchetypesEnabled(false);
    }

    @AfterEach
    void tearDown() {
        UserInterfaceFunctions.setDecksList(originalDecksList);
        CardGroupRegistryTestSupport.resetRegistries();
    }

    // =========================================================================
    // Tree not yet displayed -- falls back.
    // =========================================================================

    @Test
    void treeNotYetDisplayed_fallsBackToFullRebuild() throws Exception {
        DecksCollectionsController controller = newController();
        DecksCollectionsController spyController = Mockito.spy(controller);
        Mockito.doNothing().when(spyController).displayDecksAndCollections();

        spyController.refreshDecksAndCollectionsContentForAffectedOwners(
                Set.of(themeCollection("SomeCollection")));

        Mockito.verify(spyController, Mockito.times(1)).displayDecksAndCollections();
    }

    // =========================================================================
    // Deck owner -- currently always falls back (known, documented gap).
    // =========================================================================

    @Test
    void deckOwner_alwaysFallsBackToFullRebuild() throws Exception {
        DecksCollectionsController controller = newController();
        installTreeView(controller, emptyDisplayedTree());

        DecksCollectionsController spyController = Mockito.spy(controller);
        Mockito.doNothing().when(spyController).displayDecksAndCollections();

        spyController.refreshDecksAndCollectionsContentForAffectedOwners(
                Set.of(deck("StandaloneDeck")));

        Mockito.verify(spyController, Mockito.times(1)).displayDecksAndCollections();
    }

    // =========================================================================
    // Owner not found as an existing top-level tree item -- falls back.
    // =========================================================================

    @Test
    void ownerNotFoundAsTopLevelItem_fallsBackToFullRebuild() throws Exception {
        DecksCollectionsController controller = newController();
        ThemeCollection renderedCollection = themeCollection("RenderedCollection");
        DataTreeItem<Object> root = new DataTreeItem<>("Decks and Collections", "ROOT");
        root.getChildren().add(controller.createThemeCollectionTreeItem(renderedCollection, TabType.DECKS));
        installTreeView(controller, new TreeView<>(root));

        DecksCollectionsController spyController = Mockito.spy(controller);
        Mockito.doNothing().when(spyController).displayDecksAndCollections();

        spyController.refreshDecksAndCollectionsContentForAffectedOwners(
                Set.of(themeCollection("NeverRendered")));

        Mockito.verify(spyController, Mockito.times(1)).displayDecksAndCollections();
    }

    // =========================================================================
    // ThemeCollection owner, tree already displayed, owner found at top level --
    // scoped path only: displayDecksAndCollections() must NOT be called, and the
    // reactively-wired sections must stay the exact same TreeItem instances.
    // =========================================================================

    @Test
    void themeCollectionOwner_treeAlreadyDisplayed_foundAtTopLevel_usesScopedPathOnly() throws Exception {
        DecksCollectionsController controller = newController();
        ThemeCollection collection = themeCollection("TestCollection");
        collection.setCardsList(new ArrayList<>(List.of(new CardElement(card("Existing Card")))));
        // Forces a real Archetypes section to be built (see createThemeCollectionTreeItem's
        // reflection-based archetypes lookup) instead of silently no-op'ing because no card
        // database is loaded in this test JVM.
        collection.setArchetypes(new ArrayList<>(List.of("Blue-Eyes")));

        DataTreeItem<Object> root = new DataTreeItem<>("Decks and Collections", "ROOT");
        DataTreeItem<Object> collectionItem =
                controller.createThemeCollectionTreeItem(collection, TabType.DECKS);
        root.getChildren().add(collectionItem);
        installTreeView(controller, new TreeView<>(root));

        assertSame(collectionItem, topLevelItemFor(controller, collection),
                "test setup: the collection must be findable as a top-level tree item");
        TreeItem<String> cardsSectionBefore = findSectionByLabel(collectionItem, "Cards");
        TreeItem<String> archetypesSectionBefore = findSectionByData(collectionItem, "ARCHETYPES_SECTION");
        assertNotNull(cardsSectionBefore, "test setup: Cards section must be present");
        assertNotNull(archetypesSectionBefore, "test setup: Archetypes section must be present");

        DecksCollectionsController spyController = Mockito.spy(controller);
        Mockito.doNothing().when(spyController).displayDecksAndCollections();

        spyController.refreshDecksAndCollectionsContentForAffectedOwners(Set.of(collection));

        Mockito.verify(spyController, Mockito.never()).displayDecksAndCollections();
        assertSame(cardsSectionBefore, findSectionByLabel(collectionItem, "Cards"),
                "the Cards section is already reactively wired -- the scoped path must not "
                        + "touch it, only Archetypes");
        assertNotSame(archetypesSectionBefore, findSectionByData(collectionItem, "ARCHETYPES_SECTION"),
                "Archetypes is a build-time snapshot, not reactive -- the scoped path is "
                        + "expected to replace it with a freshly computed one on every call");
    }
}