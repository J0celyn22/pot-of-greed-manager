package Model.CardsLists;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * An incremental update of the OuicheList tells the application, so that the list is marked as modified and
 * offered for saving on closing ({@code ouichelist.md}, point 6 {@code [S4-21]}: the mark appears when the list is
 * generated or modified; point 4 {@code [S4-80]}: "Ask on closing").
 *
 * <p>Partitions. Operation: owned card added / removed, deck card added / removed / moved. List: computed
 * (listener told once per operation) / not computed (operation ignored, listener not told). Listener: set /
 * removed.</p>
 */
class OuicheListChangeListenerTest {

    private final AtomicInteger told = new AtomicInteger();

    private static void computedList() {
        OuicheList.setDetailedOuicheList(new DecksAndCollectionsList());
        OuicheList.setUnusedCards(new java.util.ArrayList<>());
    }

    @BeforeEach
    void register() {
        OuicheListTestSupport.resetAll();
        OuicheList.setChangeListener(told::incrementAndGet);
    }

    @AfterEach
    void cleanUp() {
        OuicheList.setChangeListener(null);
        OuicheListTestSupport.resetAll();
    }

    @Test
    @DisplayName("Each incremental operation on a computed list tells the listener once")
    void everyOperationTellsTheListener() throws Exception {
        computedList();
        CardElement card = new CardElement("TESTCARD1");

        OuicheList.onOwnedCardAdded(card);
        OuicheList.onOwnedCardRemoved(card);
        OuicheList.onDeckCardAdded(card, "Deck", "main", null);
        OuicheList.onDeckCardRemoved(card, "Deck", "main", null, -1);
        OuicheList.onDeckCardMoved(card, "Deck", "main", null, 0, 1);

        assertEquals(5, told.get());
    }

    @Test
    @DisplayName("Nothing computed: the operations are ignored and the listener is not told")
    void notComputedIsSilent() throws Exception {
        CardElement card = new CardElement("TESTCARD1");

        OuicheList.onOwnedCardAdded(card);
        OuicheList.onDeckCardAdded(card, "Deck", "main", null);

        assertEquals(0, told.get());
    }

    @Test
    @DisplayName("A removed listener is not told")
    void removedListener() throws Exception {
        computedList();
        OuicheList.setChangeListener(null);

        OuicheList.onOwnedCardAdded(new CardElement("TESTCARD1"));

        assertEquals(0, told.get());
    }
}
