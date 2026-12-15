package View;

import Controller.CardGroupRegistry;
import Controller.CardGroupRegistryTestSupport;
import Controller.DragDropManager;
import Model.CardsLists.Box;
import Model.CardsLists.Card;
import Model.CardsLists.CardElement;
import Model.CardsLists.CardsGroup;
import javafx.beans.property.DoubleProperty;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.event.Event;
import javafx.geometry.Point2D;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TreeView;
import javafx.scene.input.DragEvent;
import javafx.scene.input.PickResult;
import javafx.scene.input.TransferMode;
import javafx.stage.Stage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.testfx.api.FxRobot;
import org.testfx.framework.junit5.ApplicationExtension;
import org.testfx.framework.junit5.Start;
import org.testfx.util.WaitForAsyncUtils;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * End-to-end drag-and-drop test for the My Collection tab: a real scene with a real {@link TreeView}, driven by
 * a synthetic {@link DragEvent} fired on the target cell, so the live drop handler in {@link CardGridCell}
 * runs without any OS-level gesture (no real pointer, no display-dependent native drag).
 *
 * <p>This builds a minimal but faithful My Collection scene -- a real {@link TreeView} inside a
 * {@link Tab} titled "My Collection" inside a {@link TabPane}, with the same {@code Box} to
 * {@code CardsGroup} nesting {@code Controller.MyCollectionController#displayMyCollection} builds
 * from the real model -- so the actual, live drag handlers wired in {@link CardGridCell} (see
 * {@code setupDragSource}/{@code setupDropTarget}) run exactly as they would in the running app.
 * Nothing here bypasses them by calling {@link CardGroupRegistry#dropInsertIntoGroup} directly.</p>
 *
 * <p><b>Note:</b> {@code View.CardGridCellDropHandler} is never actually instantiated anywhere in
 * the main source -- the live drag/drop wiring for card grid cells is the inline code in
 * {@link CardGridCell#setupDragSource} / {@link CardGridCell#setupDropTarget}, which is what this
 * test exercises. {@code CardGridCellDropHandler} appears to be dead code left over from an
 * extraction that was never wired in; flagging it here rather than acting on it, since cleaning
 * it up is out of scope for this test.</p>
 *
 * <p>The drop position matters: {@link GridViewSizer#isRightHalf} decides "insert before" vs.
 * "insert after" the anchor card based on where inside its cell the drop lands, so the drop in
 * this test is offset well clear of that midpoint rather than landing exactly on it.</p>
 *
 * <p>The drag source state ({@code DragDropManager.startMiddleDrag}) is set directly, which is what the
 * cell's drag-detected handler does before the native gesture starts; the drag-detected handler itself
 * needs a real {@code Dragboard} and is therefore not covered here.</p>
 */
@ExtendWith(ApplicationExtension.class)
class CardGridCellDragAndDropTest {

    private static final double CARD_WIDTH = 100;
    private static final double CARD_HEIGHT = 140;

    /**
     * How far past a card's horizontal center to land a drop, in pixels. Comfortably clears
     * {@link GridViewSizer#isRightHalf}'s midpoint threshold in either direction, so a drop lands
     * unambiguously before or after the anchor card rather than right on the boundary.
     */
    private static final double DROP_SIDE_OFFSET = 30;

    private CardsGroup categoryGroup;

    @Start
    void start(Stage stage) {
        DoubleProperty cardWidthProperty = new SimpleDoubleProperty(CARD_WIDTH);
        DoubleProperty cardHeightProperty = new SimpleDoubleProperty(CARD_HEIGHT);

        Box ownedBox = new Box("Test Box");
        categoryGroup = new CardsGroup("Test Category", buildInitialCards());
        ownedBox.getContent().add(categoryGroup);

        DataTreeItem<Object> rootItem = new DataTreeItem<>("My Cards Collection", "ROOT");
        rootItem.setExpanded(true);

        DataTreeItem<Object> boxItem = new DataTreeItem<>(ownedBox.getName(), ownedBox);
        boxItem.setExpanded(true);
        rootItem.getChildren().add(boxItem);

        DataTreeItem<Object> groupItem = new DataTreeItem<>(categoryGroup.getName(), categoryGroup);
        groupItem.setExpanded(true);
        boxItem.getChildren().add(groupItem);

        TreeView<String> treeView = new TreeView<>(rootItem);
        treeView.setShowRoot(false);
        treeView.setCellFactory(view -> new CardTreeCell(cardWidthProperty, cardHeightProperty));

        Tab myCollectionTab = new Tab("My Collection", treeView);
        myCollectionTab.setClosable(false);
        TabPane tabPane = new TabPane(myCollectionTab);

        stage.setScene(new Scene(tabPane, 900, 700));
        stage.show();
        stage.toFront();
    }

    private static List<CardElement> buildInitialCards() {
        List<CardElement> cards = new ArrayList<>();
        cards.add(new CardElement(card("Alpha")));
        cards.add(new CardElement(card("Bravo")));
        cards.add(new CardElement(card("Charlie")));
        return cards;
    }

    private static Card card(String nameEnglish) {
        Card newCard = new Card();
        newCard.setName_EN(nameEnglish);
        // CardGridCell's real drag source puts the pass code on the dragboard
        // (content.putString(card.getPassCode())), and the real drop target's
        // onDragOver only accepts the transfer when event.getDragboard().hasString()
        // is true. A null pass code means the native dragboard carries no string
        // content, hasString() comes back false, and the drop is silently refused
        // by the OS before setupDropTarget's onDragDropped ever runs. A test card
        // needs a real pass code for the drag-and-drop gesture to complete at all.
        newCard.setPassCode("P-" + nameEnglish.toUpperCase());
        return newCard;
    }

    /**
     * {@link CardGroupRegistry}'s registries are static and shared across the whole JVM for the
     * lifetime of a test run (see {@link CardGroupRegistryTestSupport}'s own Javadoc), so this
     * resets them before and after every test here, the same way the existing Controller-level
     * CardGroupRegistry tests do.
     */

    private static CardGridCell findCardGridCell(FxRobot robot, String cardName) {
        Node foundNode = robot.lookup((Node node) -> isCardGridCellFor(node, cardName)).query();
        return (CardGridCell) foundNode;
    }

    @Test
    void droppingACardOnTheRightHalfOfAnotherCardMovesItAfterIt(FxRobot robot) {
        WaitForAsyncUtils.waitForFxEvents();
        assertEquals(List.of("Alpha", "Bravo", "Charlie"), currentCardOrder());

        dropOnCell(robot, "Alpha", "Charlie", CARD_WIDTH / 2 + DROP_SIDE_OFFSET);

        assertEquals(List.of("Bravo", "Charlie", "Alpha"), currentCardOrder());
    }

    @Test
    void droppingACardOnTheLeftHalfOfAnotherCardMovesItBeforeIt(FxRobot robot) {
        WaitForAsyncUtils.waitForFxEvents();
        assertEquals(List.of("Alpha", "Bravo", "Charlie"), currentCardOrder());

        dropOnCell(robot, "Alpha", "Charlie", CARD_WIDTH / 2 - DROP_SIDE_OFFSET);

        assertEquals(List.of("Bravo", "Alpha", "Charlie"), currentCardOrder());
    }

    /**
     * Starts a middle-pane drag of {@code draggedName} and fires a drop on {@code targetName}'s cell at
     * {@code localX} (pixels from the cell's left edge).
     */
    private void dropOnCell(FxRobot robot, String draggedName, String targetName, double localX) {
        CardGridCell sourceCell = findCardGridCell(robot, draggedName);
        CardGridCell targetCell = findCardGridCell(robot, targetName);
        robot.interact(() -> {
            DragDropManager.startMiddleDrag(List.of(sourceCell.getItem()));
            // fireEvent recomputes the local x from the scene and screen coordinates, so those are
            // what must carry the position inside the cell.
            Point2D scenePoint = targetCell.wrapper.localToScene(localX, 10);
            Point2D screenPoint = targetCell.wrapper.localToScreen(localX, 10);
            DragEvent dropEvent = new DragEvent(targetCell.wrapper, targetCell.wrapper, DragEvent.DRAG_DROPPED,
                    null, scenePoint.getX(), scenePoint.getY(), screenPoint.getX(), screenPoint.getY(),
                    TransferMode.MOVE, sourceCell.wrapper, targetCell.wrapper,
                    new PickResult(targetCell.wrapper, scenePoint.getX(), scenePoint.getY()));
            Event.fireEvent(targetCell.wrapper, dropEvent);
        });
        WaitForAsyncUtils.waitForFxEvents();
    }

    private List<String> currentCardOrder() {
        List<String> cardNames = new ArrayList<>();
        for (CardElement element : categoryGroup.getCardList()) {
            cardNames.add(element.getCard().getName_EN());
        }
        return cardNames;
    }

    private static boolean isCardGridCellFor(Node node, String cardName) {
        if (!(node instanceof CardGridCell cardGridCell)) {
            return false;
        }
        CardElement item = cardGridCell.getItem();
        return item != null && item.getCard() != null && cardName.equals(item.getCard().getName_EN());
    }

    /**
     * {@link CardGroupRegistry}'s registries are static and shared across the whole JVM for the
     * lifetime of a test run (see {@link CardGroupRegistryTestSupport}'s own Javadoc). Only
     * {@code @AfterEach} resets them here -- unlike the Controller-level CardGroupRegistry
     * tests, this class cannot also reset in {@code @BeforeEach}: TestFX's {@code @Start}
     * callback runs before JUnit's own {@code @BeforeEach} methods, so a reset there would wipe
     * out the group registration {@code @Start} had just performed while building the scene,
     * and {@code findGroupForCardElement} would never find it during the drop. With a single
     * test method builds its own scene in {@code @Start}, there is nothing to isolate between tests.
     */
    @AfterEach
    void cleanUpSharedRegistries() {
        CardGroupRegistryTestSupport.resetRegistries();
    }
}