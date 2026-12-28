package Controller;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Spec: my-collection.md, "Scroll position" [S4-D156].
 */
class MyCollectionScrollerTest {

    private static double distance(double cardTop, double cardBottom) {
        return MyCollectionScroller.scrollDistance(cardTop, cardBottom, 100, 600);
    }

    @Test
    @DisplayName("A card already in the viewport leaves the view where it is")
    void visibleCardDoesNotMove() {
        assertEquals(0, distance(100, 250));
        assertEquals(0, distance(450, 600));
    }

    @Test
    @DisplayName("A card out of sight moves the view just enough to show it")
    void hiddenCardMovesByTheMissingDistance() {
        assertEquals(-60, distance(40, 190));
        assertEquals(30, distance(480, 630));
    }

    @Test
    @DisplayName("A card taller than the viewport is aligned on its top")
    void tallCardIsAlignedOnItsTop() {
        assertEquals(20, distance(120, 800));
    }
}
