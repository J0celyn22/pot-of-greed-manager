package Controller;

import Model.CardsLists.Card;
import javafx.application.Platform;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.CountDownLatch;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Spec shared-layout.md, "Scroll position after a change", [S4-D158]: "Add to..." rebuilds the
 * Decks and Collections tree without giving it a row to scroll to.
 */
@DisplayName("[S4-D158] \"Add to...\" keeps the Decks and Collections view where it is")
class AddToStaysInPlaceTest {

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

    @BeforeEach
    void clearPendingState() {
        MenuActionHandler.getAndClearLastDecksAddedTarget();
        UserInterfaceFunctions.getAndClearPendingDecksFullRebuild();
    }

    private void assertRebuildWithoutScrollTarget() {
        assertTrue(UserInterfaceFunctions.getAndClearPendingDecksFullRebuild());
        assertNull(MenuActionHandler.getAndClearLastDecksAddedTarget());
    }

    @Test
    void addToDeck() {
        MenuActionHandler.handleAddToDeck(new Card(), "Some Deck / Main Deck");
        assertRebuildWithoutScrollTarget();
        MenuActionHandler.handleBulkAddToDeck(List.of(new Card()), "Some Deck / Main Deck");
        assertRebuildWithoutScrollTarget();
    }

    @Test
    void addToCollectionCards() {
        MenuActionHandler.handleAddToCollectionCards(new Card(), "Some Collection");
        assertRebuildWithoutScrollTarget();
        MenuActionHandler.handleBulkAddToCollectionCards(List.of(new Card()), "Some Collection");
        assertRebuildWithoutScrollTarget();
    }

    @Test
    void addToExclusionList() {
        MenuActionHandler.handleAddToExclusionList(new Card(), "Some Collection");
        assertRebuildWithoutScrollTarget();
        MenuActionHandler.handleBulkAddToExclusionList(List.of(new Card()), "Some Collection");
        assertRebuildWithoutScrollTarget();
    }
}
