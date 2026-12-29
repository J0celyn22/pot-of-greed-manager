package Controller;

import Model.CardsLists.Box;
import Model.CardsLists.CardsGroup;
import Model.CardsLists.OwnedCardsCollection;
import View.DataTreeItem;
import javafx.scene.control.TreeItem;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MyCollectionTreeSyncTest {

    @Test
    @DisplayName("The first category of an empty Box is reported as missing from the tree")
    void newCategoryWithoutTreeNodeIsDetected() {
        Box box = new Box("Box");
        box.setContent(new ArrayList<>());
        box.setSubBoxes(new ArrayList<>());
        OwnedCardsCollection collection = new OwnedCardsCollection();
        collection.setOwnedCollection(new ArrayList<>(List.of(box)));
        TreeItem<String> root = new DataTreeItem<>("ROOT", "ROOT");
        DataTreeItem<Object> boxItem = new DataTreeItem<>("Box", box);
        root.getChildren().add(boxItem);
        assertTrue(MyCollectionController.treeShowsEveryContainer(root, collection));

        CardsGroup group = MenuActionHandler.getOrCreateDefaultGroup(box);
        assertFalse(MyCollectionController.treeShowsEveryContainer(root, collection));

        boxItem.getChildren().add(new DataTreeItem<>("", group));
        assertTrue(MyCollectionController.treeShowsEveryContainer(root, collection));
    }
}
