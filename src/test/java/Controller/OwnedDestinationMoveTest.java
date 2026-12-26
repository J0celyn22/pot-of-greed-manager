package Controller;

import Model.CardsLists.*;
import View.DataTreeItem;
import javafx.scene.control.TreeItem;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Move to... and tree navigation act on the exact object chosen ({@code shared-layout.md}, {@code [S4-D148]}).
 */
class OwnedDestinationMoveTest {

    private OwnedCardsCollection originalCollection;
    private OwnedCardsCollection owned;
    private CardsGroup unnamed;
    private CardsGroup firstMisc;
    private CardsGroup secondMisc;
    private CardsGroup subGroup;
    private Box first;
    private Box second;
    private Box subBox;
    private CardElement element;

    private static CardsGroup category(String name) {
        return new CardsGroup(name, new ArrayList<>());
    }

    private static Box box(String name, CardsGroup... groups) {
        Box box = new Box(name);
        box.setContent(new ArrayList<>(List.of(groups)));
        return box;
    }

    @BeforeEach
    void buildCollection() {
        originalCollection = OuicheList.getMyCardsCollection();
        unnamed = category("");
        firstMisc = category("Divers");
        secondMisc = category("Divers");
        subGroup = category("Inside");
        first = box("First", unnamed, firstMisc);
        second = box("Second", secondMisc);
        subBox = box("Sub", subGroup);
        second.setSubBoxes(new ArrayList<>(List.of(subBox)));
        owned = new OwnedCardsCollection();
        owned.setOwnedCollection(new ArrayList<>(List.of(first, second)));
        OuicheList.setMyCardsCollection(owned);
        Card card = new Card();
        card.setName_EN("Card");
        element = new CardElement(card);
        firstMisc.getCardList().add(element);
    }

    @AfterEach
    void restoreCollection() {
        OuicheList.setMyCardsCollection(originalCollection);
    }

    @Test
    @DisplayName("The second of two categories with the same name receives the card")
    void homonymCategory() {
        assertTrue(CardMoveHandler.doMove(element, new OwnedDestination(second, secondMisc)));
        assertEquals(List.of(element), secondMisc.getCardList());
        assertTrue(firstMisc.getCardList().isEmpty());
    }

    @Test
    @DisplayName("A move to a sub-Box lands in that sub-Box, in an unnamed category created if needed")
    void moveToSubBox() {
        assertTrue(CardMoveHandler.doMove(element, new OwnedDestination(subBox, null)));
        assertTrue(unnamed.getCardList().isEmpty());
        assertEquals(2, subBox.getContent().size());
        assertEquals(List.of(element), subBox.getContent().get(1).getCardList());
    }

    @Test
    @DisplayName("A move out of a sub-Box removes the card from it")
    void moveFromSubBox() {
        firstMisc.getCardList().clear();
        subGroup.getCardList().add(element);
        assertTrue(CardMoveHandler.doMove(element, new OwnedDestination(first, firstMisc)));
        assertTrue(subGroup.getCardList().isEmpty());
        assertEquals(List.of(element), firstMisc.getCardList());
    }

    @Test
    @DisplayName("A destination that no longer exists moves nothing")
    void goneDestination() {
        owned.getOwnedCollection().remove(second);
        assertFalse(CardMoveHandler.doMove(element, new OwnedDestination(second, secondMisc)));
        assertEquals(List.of(element), firstMisc.getCardList());
        assertTrue(secondMisc.getCardList().isEmpty());
    }

    @Test
    @DisplayName("A card that is no longer in the collection is not added to the destination")
    void goneSource() {
        firstMisc.getCardList().clear();
        assertFalse(CardMoveHandler.doMove(element, new OwnedDestination(second, secondMisc)));
        assertTrue(secondMisc.getCardList().isEmpty());
    }

    @Test
    @DisplayName("Named destinations: Box first, then category, sub-Boxes included, no partial match")
    void namedDestinations() {
        assertEquals(subBox, OwnedDestination.named(owned, "Sub").box());
        assertSame(subGroup, OwnedDestination.named(owned, "inside").group());
        assertNull(OwnedDestination.named(owned, "Div"));
        assertNull(OwnedDestination.named(owned, ""));
    }

    @Test
    @DisplayName("Tree lookup finds the node of the object, not the first one with its name")
    void treeLookupByObject() {
        DataTreeItem<Object> root = new DataTreeItem<>("root", "ROOT");
        DataTreeItem<Object> firstItem = new DataTreeItem<>("Divers", firstMisc);
        DataTreeItem<Object> secondItem = new DataTreeItem<>("Divers", secondMisc);
        root.getChildren().add(firstItem);
        root.getChildren().add(secondItem);
        TreeItem<String> found = NavigationHelper.findTreeItemByData(root, secondMisc);
        assertSame(secondItem, found);
    }
}
