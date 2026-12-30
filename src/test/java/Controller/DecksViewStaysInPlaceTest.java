package Controller;

import Model.CardsLists.*;
import View.CardTreeScroll;
import View.SharedCollectionTab;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.control.TreeItem;
import javafx.scene.control.TreeView;
import javafx.scene.control.skin.VirtualFlow;
import javafx.scene.layout.AnchorPane;
import javafx.stage.Stage;
import org.junit.jupiter.api.*;
import org.mockito.Mockito;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Spec shared-layout.md, "Scroll position after a change", [S4-D155]: adding a card does not send
 * the Decks and Collections view elsewhere.
 */
class DecksViewStaysInPlaceTest {

    private DecksAndCollectionsList originalDecksList;
    private DecksAndCollectionsList decksList;
    private DecksCollectionsController controller;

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
        Thread.sleep(300);
        return result;
    }

    private static Deck deck(String name) {
        Deck deck = new Deck();
        deck.setName(name);
        List<CardElement> cards = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            cards.add(new CardElement(new Card()));
        }
        deck.setMainDeck(cards);
        deck.setExtraDeck(new ArrayList<>());
        deck.setSideDeck(new ArrayList<>());
        return deck;
    }

    @BeforeEach
    void buildView() throws Exception {
        originalDecksList = UserInterfaceFunctions.getDecksList();
        decksList = new DecksAndCollectionsList();
        List<ThemeCollection> collections = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            ThemeCollection collection = new ThemeCollection();
            collection.setName("Collection " + i);
            List<List<Deck>> units = new ArrayList<>();
            units.add(new ArrayList<>(List.of(deck("First " + i), deck("Second " + i))));
            units.add(new ArrayList<>(List.of(deck("Single " + i))));
            collection.setLinkedDecks(units);
            collections.add(collection);
        }
        decksList.setCollections(collections);
        decksList.setDecks(new ArrayList<>(List.of(deck("Alone A"), deck("Alone B"), deck("Alone C"))));
        CollectionStateTracker.setDecksList(decksList);

        controller = onFxThread(() -> {
            AnchorPane contentPane = new AnchorPane();
            Stage stage = new Stage();
            stage.setScene(new Scene(contentPane, 700, 500));
            stage.show();
            SharedCollectionTab tab = Mockito.mock(SharedCollectionTab.class);
            Mockito.when(tab.getContentPane()).thenReturn(contentPane);
            RealMainController coordinator = Mockito.mock(RealMainController.class);
            Mockito.when(coordinator.buildMiddlePaneEmptySpaceFilter()).thenReturn(event -> {
            });
            DecksCollectionsController created = new DecksCollectionsController(
                    coordinator,
                    new javafx.beans.property.SimpleDoubleProperty(100),
                    new javafx.beans.property.SimpleDoubleProperty(146), tab);
            created.displayDecksAndCollections();
            return created;
        });
    }

    @AfterEach
    void restoreDecksList() {
        CollectionStateTracker.setDecksList(originalDecksList);
    }

    private TreeView<String> tree() {
        return controller.getDecksAndCollectionsTreeView();
    }

    private CardTreeScroll.Position scrollAndCapture(int row, int pixels) throws Exception {
        onFxThread(() -> {
            VirtualFlow<?> flow = (VirtualFlow<?>) tree().lookup(".virtual-flow");
            flow.scrollToTop(row);
            flow.layout();
            flow.scrollPixels(pixels);
            return null;
        });
        return onFxThread(() -> CardTreeScroll.capture(tree()));
    }

    private String topLabel() {
        VirtualFlow<?> flow = (VirtualFlow<?>) tree().lookup(".virtual-flow");
        TreeItem<String> item = ((javafx.scene.control.TreeCell<String>) flow.getFirstVisibleCell()).getTreeItem();
        StringBuilder path = new StringBuilder(item.getValue());
        for (TreeItem<String> parent = item.getParent(); parent != null; parent = parent.getParent()) {
            path.insert(0, parent.getValue() + "/");
        }
        return path.toString();
    }

    private void addCardAndRefresh(Deck target) throws Exception {
        onFxThread(() -> {
            target.getMainDeck().add(new CardElement(new Card()));
            controller.refreshDecksAndCollectionsContentForAffectedOwners(Set.of(target));
            return null;
        });
    }

    private void assertViewUnchangedByAnAdd(int row) throws Exception {
        CardTreeScroll.Position before = scrollAndCapture(row, 5);
        String labelBefore = onFxThread(this::topLabel);

        addCardAndRefresh(decksList.getDecks().get(0));

        CardTreeScroll.Position after = onFxThread(() -> CardTreeScroll.capture(tree()));
        assertEquals(labelBefore, onFxThread(this::topLabel));
        assertEquals(before.offset(), after.offset(), 1.0);
    }

    private int rowOfLabel(String label, int occurrence) {
        int found = 0;
        for (int row = 0; row < tree().getExpandedItemCount(); row++) {
            if (label.equals(tree().getTreeItem(row).getValue()) && found++ == occurrence) {
                return row;
            }
        }
        throw new AssertionError("No row " + label);
    }

    @Test
    @DisplayName("[S4-D155] Adding a card to a deck keeps the view on a deck section")
    void viewStaysOnADeckSection() throws Exception {
        assertViewUnchangedByAnAdd(rowOfLabel("Main Deck", 3));
    }

    @Test
    @DisplayName("[S4-D155] A header shared by several collections keeps the view on the right one")
    void viewStaysOnTheRightHeader() throws Exception {
        assertViewUnchangedByAnAdd(rowOfLabel("Decks", 1));
    }

    @Test
    @DisplayName("[S4-D155] A group of decks that was opened stays open after an add")
    void openedDeckGroupStaysOpen() throws Exception {
        onFxThread(() -> {
            tree().getTreeItem(rowOfLabel("Group 1", 0)).setExpanded(true);
            return null;
        });
        int rows = onFxThread(() -> tree().getExpandedItemCount());

        assertViewUnchangedByAnAdd(onFxThread(() -> rowOfLabel("Main Deck", 1)));

        assertEquals(rows, onFxThread(() -> tree().getExpandedItemCount()));
    }
}
