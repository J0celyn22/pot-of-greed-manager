package View;

import Model.CardsLists.Card;
import Model.CardsLists.CardElement;
import Model.CardsLists.CardsGroup;
import javafx.application.Platform;
import javafx.geometry.Insets;
import org.controlsfx.control.GridView;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Direct coverage for {@link GridViewSizer#isRightHalf} and {@link
 * GridViewSizer#computeGapInsertionIndex} -- the two pieces of geometry that decide, for a given
 * drop point, whether a card lands before or after an existing card ({@code isRightHalf}, used by
 * {@code CardGridCell}'s cell-anchored drop) or where it lands when the drop point is in the open
 * grid area between/below cards ({@code computeGapInsertionIndex}, used by {@code CardTreeCell}'s
 * grid-level "gap" drop). Neither had direct test coverage before this: {@code
 * GridViewSizerBoundaryTest}/{@code GridViewSizerVisibleRangeTest} only cover height/visible-range
 * math, and {@code CardGroupRegistryDropCompatibilityTest} only ever passes {@code
 * Integer.MAX_VALUE} as the insertion index, never exercising position math at all.
 */
class GridViewSizerInsertionPositionTest {

    private static final double COLUMN_WIDTH_PX = 100.0;
    private static final double ROW_HEIGHT_PX = 100.0;
    private static final double PADDING = GridViewSizer.getCellInnerPadding();

    /**
     * {@link GridView} construction touches {@code javafx.scene.control.Control}'s static
     * initializer, which needs the FX toolkit running -- same reasoning as {@code
     * GridViewSizerBoundaryTest}'s identical {@code @BeforeAll}.
     */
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

    private static CardsGroup groupOf(int cardCount) {
        List<CardElement> cards = new ArrayList<>();
        for (int cardIndex = 0; cardIndex < cardCount; cardIndex++) {
            cards.add(new CardElement(card("Card " + cardIndex)));
        }
        return new CardsGroup("Test Group", cards);
    }

    /**
     * A grid rigged, the same way as {@code GridViewSizerBoundaryTest.riggedGrid}, so one
     * column's actual on-screen footprint is exactly {@link #COLUMN_WIDTH_PX} pixels and one
     * row's is exactly {@link #ROW_HEIGHT_PX} pixels, with a chosen {@code horizontalSpacing}
     * folded into the width used to size {@code prefWidth} so {@link
     * GridViewSizer#computeGridColumns} still resolves to exactly {@code columns}.
     */
    private static GridView<CardElement> riggedGrid(int columns, double horizontalSpacing) {
        GridView<CardElement> grid = new GridView<>();
        grid.setPadding(Insets.EMPTY);
        grid.setHorizontalCellSpacing(horizontalSpacing);
        grid.setVerticalCellSpacing(0);
        grid.setCellWidth(COLUMN_WIDTH_PX - 2 * PADDING);
        grid.setCellHeight(ROW_HEIGHT_PX - 2 * PADDING);
        grid.setPrefWidth(columns * COLUMN_WIDTH_PX + (columns - 1) * horizontalSpacing);
        return grid;
    }

    // ── isRightHalf: the cell-anchored "left half vs. right half of this card" split ──

    static Stream<Arguments> rightHalfCases() {
        // Actual on-screen footprint is cardWidth + 2*PADDING; the midpoint (and therefore the
        // boundary between "left half" and "right half") sits at half of that footprint.
        double footprint100 = 100.0 + 2 * PADDING;
        double midpoint100 = footprint100 / 2.0;
        double footprint60 = 60.0 + 2 * PADDING;
        double midpoint60 = footprint60 / 2.0;
        return Stream.of(
                Arguments.of(100.0, 0.0, false),
                Arguments.of(100.0, midpoint100 - 1, false),
                // The boundary itself counts as the right half (isRightHalf uses >=).
                Arguments.of(100.0, midpoint100, true),
                Arguments.of(100.0, midpoint100 + 1, true),
                Arguments.of(100.0, footprint100, true),
                // A different card width shifts the midpoint with it, confirming the formula
                // is not hardcoded to one card size.
                Arguments.of(60.0, midpoint60 - 1, false),
                Arguments.of(60.0, midpoint60, true)
        );
    }

    static Stream<Arguments> singleRowCases() {
        return Stream.of(
                Arguments.of(10.0, 10.0, 0, "left half of card 0 -> insert before card 0"),
                Arguments.of(60.0, 10.0, 1, "right half of card 0 -> insert before card 1"),
                Arguments.of(110.0, 10.0, 1, "left half of card 1 -> insert before card 1"),
                Arguments.of(160.0, 10.0, 2, "right half of card 1 -> insert before card 2"),
                Arguments.of(210.0, 10.0, 2, "left half of card 2 -> insert before card 2"),
                Arguments.of(260.0, 10.0, 3, "right half of card 2 (the last card) -> append")
        );
    }

    // ── computeGapInsertionIndex: the grid-level "gap between/below cards" drop ──

    static Stream<Arguments> trailingGapCases() {
        return Stream.of(
                Arguments.of(210.0, 110.0,
                        "empty 3rd slot in the last (partial) row -> outside the cards, not index 5"),
                Arguments.of(10.0, 210.0,
                        "below every row entirely -> outside the cards")
        );
    }

    @ParameterizedTest(name = "cardWidth={0}, localX={1} -> rightHalf={2}")
    @MethodSource("rightHalfCases")
    void isRightHalf_matchesExpectedSide(double cardWidth, double localX, boolean expectedRightHalf) {
        assertEquals(expectedRightHalf, GridViewSizer.isRightHalf(localX, cardWidth));
    }

    /**
     * A single row of 3 cards (columns=3, no spacing). Confirms left/right-half resolution
     * within a row, and that crossing from the last column of one row lands at the first slot
     * of the next.
     */
    @ParameterizedTest(name = "{3}")
    @MethodSource("singleRowCases")
    void computeGapInsertionIndex_withinAndAcrossOneRow(
            double x, double y, int expectedIndex, String description) {
        GridView<CardElement> grid = riggedGrid(3, 0);
        CardsGroup group = groupOf(3);

        assertEquals(expectedIndex, GridViewSizer.computeGapInsertionIndex(grid, group, x, y),
                description);
    }

    /**
     * Two rows (columns=3, no spacing) with only 5 cards, so the last row has a trailing empty
     * slot -- this is the "space after all cards" case the drop handler falls back to append
     * for.
     */
    @ParameterizedTest(name = "{2}")
    @MethodSource("trailingGapCases")
    void computeGapInsertionIndex_pastTheLastCard_returnsMinusOne(
            double x, double y, String description) {
        GridView<CardElement> grid = riggedGrid(3, 0);
        CardsGroup group = groupOf(5); // row 0: cards 0-2, row 1: cards 3-4, then an empty slot

        assertEquals(-1, GridViewSizer.computeGapInsertionIndex(grid, group, x, y), description);
    }

    @Test
    void computeGapInsertionIndex_dropInHorizontalSpacingGap_actsAsRightHalfOfLeftCard() {
        // 2 columns with a wide 20px gap between them, so a drop landing IN that gap (rather
        // than on either card) still has to resolve to a side.
        GridView<CardElement> grid = riggedGrid(2, 20);
        CardsGroup group = groupOf(2);

        int index = GridViewSizer.computeGapInsertionIndex(grid, group, 110.0, 10.0);

        assertEquals(1, index, "a drop in the gap between columns should act as the right half"
                + " of the card to its left, same as a drop on that card's own right half");
    }

    @Test
    void computeGapInsertionIndex_emptyGroup_alwaysReturnsZero() {
        GridView<CardElement> grid = riggedGrid(3, 0);
        CardsGroup emptyGroup = new CardsGroup("Empty Group", new ArrayList<>());

        assertEquals(0, GridViewSizer.computeGapInsertionIndex(grid, emptyGroup, 500.0, 500.0));
    }

    @Test
    void computeGapInsertionIndex_negativeCoordinates_defaultsToTheVeryStart() {
        GridView<CardElement> grid = riggedGrid(3, 0);
        CardsGroup group = groupOf(3);

        assertEquals(0, GridViewSizer.computeGapInsertionIndex(grid, group, -5.0, 10.0));
        assertEquals(0, GridViewSizer.computeGapInsertionIndex(grid, group, 10.0, -5.0));
    }

    @Test
    void computeGapInsertionIndex_nullGroupOrNullCardList_returnsMinusOne() {
        GridView<CardElement> grid = riggedGrid(3, 0);

        assertEquals(-1, GridViewSizer.computeGapInsertionIndex(grid, null, 10.0, 10.0));
        assertEquals(-1, GridViewSizer.computeGapInsertionIndex(
                grid, new CardsGroup("No List Group", null), 10.0, 10.0));
    }

    // ── Sanity check that the "gap" boundary genuinely agrees with isRightHalf ──

    @Test
    void computeGapInsertionIndex_boundaryAgreesWithIsRightHalf() {
        GridView<CardElement> grid = riggedGrid(3, 0);
        CardsGroup group = groupOf(3);
        double leftHalfX = 40.0;
        double rightHalfX = 60.0;

        assertFalse(GridViewSizer.isRightHalf(leftHalfX, grid.getCellWidth()));
        assertTrue(GridViewSizer.isRightHalf(rightHalfX, grid.getCellWidth()));

        assertEquals(0, GridViewSizer.computeGapInsertionIndex(grid, group, leftHalfX, 10.0),
                "isRightHalf says left half, so the grid-level gap computation should also"
                        + " insert before card 0, not after it");
        assertEquals(1, GridViewSizer.computeGapInsertionIndex(grid, group, rightHalfX, 10.0),
                "isRightHalf says right half, so the grid-level gap computation should also"
                        + " insert after card 0");
    }
}