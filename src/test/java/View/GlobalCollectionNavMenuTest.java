package View;

import Model.CardsLists.Deck;
import Model.CardsLists.DecksAndCollectionsList;
import Model.CardsLists.ThemeCollection;
import javafx.application.Platform;
import javafx.scene.control.Label;
import javafx.scene.control.Menu;
import javafx.scene.control.MenuItem;
import javafx.scene.layout.HBox;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CountDownLatch;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Context-menu entries offered around Global Collections
 * ({@code decks-and-collections.md}, "Global Collections", {@code [S4-83]}, {@code [S4-85]}, {@code [S4-86]}).
 *
 * <p>Partitions. Collection: regular without linked Deck / regular with linked Deck / Global.</p>
 */
class GlobalCollectionNavMenuTest {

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

    private static ThemeCollection collection(String name, boolean global) {
        ThemeCollection collection = new ThemeCollection();
        collection.setName(name);
        collection.setGlobal(global);
        return collection;
    }

    private static Deck deck() {
        Deck deck = new Deck();
        deck.setName("Deck");
        return deck;
    }

    private static DecksAndCollectionsList lists(Deck standalone, ThemeCollection... collections) {
        DecksAndCollectionsList decksAndCollections = new DecksAndCollectionsList();
        decksAndCollections.setDecks(new ArrayList<>(List.of(standalone)));
        decksAndCollections.setCollections(new ArrayList<>(List.of(collections)));
        return decksAndCollections;
    }

    private static String textOf(MenuItem item) {
        if (item.getGraphic() instanceof HBox box && box.getChildren().get(0) instanceof Label label) {
            return label.getText();
        }
        return item.getText();
    }

    private static List<String> collectionMenu(ThemeCollection collection) {
        return DecksNavMenuBuilder.forDecksCollection(collection, lists(deck(), collection)).getItems().stream()
                .filter(MenuItem::isVisible)
                .map(GlobalCollectionNavMenuTest::textOf)
                .filter(Objects::nonNull)
                .toList();
    }

    @Test
    @DisplayName("Regular Collection without linked Deck: Add Deck and Make Global Collection are offered")
    void regularWithoutDeck_offersBoth() {
        List<String> entries = collectionMenu(collection("A", false));

        assertTrue(entries.contains("Add Deck"));
        assertTrue(entries.contains("Make Global Collection"));
    }

    @Test
    @DisplayName("Regular Collection with a linked Deck: Make Global Collection is hidden")
    void regularWithDeck_hidesMakeGlobal() {
        ThemeCollection collection = collection("A", false);
        collection.addDeck(deck());

        assertFalse(collectionMenu(collection).contains("Make Global Collection"));
    }

    @Test
    @DisplayName("Global Collection: no Add Deck, Make regular Collection is offered")
    void global_hidesAddDeck() {
        List<String> entries = collectionMenu(collection("A", true));

        assertFalse(entries.contains("Add Deck"));
        assertTrue(entries.contains("Make regular Collection"));
    }

    @Test
    @DisplayName("Move to...: a Global Collection is not a destination")
    void moveMenu_skipsGlobalCollections() {
        Deck standalone = deck();
        DecksAndCollectionsList decksAndCollections =
                lists(standalone, collection("Universal", true), collection("Hero", false));
        Menu moveMenu = (Menu) DecksNavMenuBuilder.forDecksDeck(standalone, decksAndCollections).getItems().get(0);

        moveMenu.getOnShowing().handle(null);

        List<String> destinations = moveMenu.getItems().stream().map(GlobalCollectionNavMenuTest::textOf).toList();
        assertEquals(List.of("Hero / New Deck group"), destinations);
    }
}
