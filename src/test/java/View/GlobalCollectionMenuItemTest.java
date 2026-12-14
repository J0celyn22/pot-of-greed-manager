package View;

import Model.CardsLists.ThemeCollection;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Label of the Collection context-menu entry that switches between Global and regular
 * ({@code decks-and-collections.md}, {@code [S4-83]}).
 *
 * <p>Partitions. Current kind: regular / Global.</p>
 */
class GlobalCollectionMenuItemTest {

    @Test
    @DisplayName("Regular Collection: the entry offers to make it Global")
    void regularCollection_offersMakeGlobal() {
        ThemeCollection collection = new ThemeCollection();

        assertEquals("Make Global Collection", GlobalCollectionMenuItem.labelFor(collection));
    }

    @Test
    @DisplayName("Global Collection: the entry offers to make it regular")
    void globalCollection_offersMakeRegular() {
        ThemeCollection collection = new ThemeCollection();
        collection.setGlobal(true);

        assertEquals("Make regular Collection", GlobalCollectionMenuItem.labelFor(collection));
    }
}
