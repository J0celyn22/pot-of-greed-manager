package View;

import Model.CardsLists.CardElement;
import javafx.application.Platform;
import javafx.geometry.Insets;
import org.controlsfx.control.GridView;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.concurrent.CountDownLatch;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Boundary/partition coverage for {@link GridViewSizer#adjustGridViewHeight} around every
 * row-boundary crossing, for a few different column counts. This is exactly where
 * "index exceeds maxCellCount" / row-count off-by-ones live -- see JDK-8117647, the general
 * {@code VirtualFlow} defect class referenced throughout the missing-cards investigation -- and
 * the kind of boundary this project has repeatedly run into.
 *
 * <p>Each test case sizes a bare {@link GridView} so {@link GridViewSizer#computeGridColumns}
 * resolves to exactly the intended {@code columnsPerRow} (see {@link #riggedGrid}), then asserts
 * the computed height corresponds to exactly the right row count at item counts immediately
 * below, at, and immediately above each row-boundary crossing. {@link
 * #computeGridColumns_matchesRiggedColumnCount} is a self-check on that rigging: if the width
 * math in this test class ever drifts from {@code computeGridColumns}'s own formula, that fails
 * loudly on its own rather than silently invalidating every other case here.
 */
class GridViewSizerBoundaryTest {

    /**
     * Cell width/spacing/padding rigged so one column occupies exactly this many pixels.
     */
    private static final double COLUMN_WIDTH_PX = 100.0;
    /**
     * Cell height/spacing/padding rigged so one row occupies exactly this many pixels.
     */
    private static final double ROW_HEIGHT_PX = 100.0;

    /**
     * {@link GridView} construction touches {@code javafx.scene.control.Control}'s static
     * initializer, which needs the FX toolkit running -- same reasoning as {@code
     * CardTreeCellPerfTest}'s identical {@code @BeforeAll}.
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

    /**
     * Builds a bare {@link GridView}, unattached to any Scene, rigged so exactly {@code columns}
     * columns fit and every row occupies exactly {@link #ROW_HEIGHT_PX} pixels, with no
     * padding/spacing muddying the arithmetic.
     *
     * <p>{@link GridViewSizer#computeGridColumns} derives column count from {@code
     * cellWidth + 2 * CELL_INNER_PADDING} against the grid's own width (falling back to preferred
     * width when unattached, which is always the case here). Setting {@code cellWidth} to {@link
     * #COLUMN_WIDTH_PX} minus twice the inner padding makes one column's actual footprint exactly
     * {@link #COLUMN_WIDTH_PX} pixels; sizing {@code prefWidth} to {@code columns *
     * COLUMN_WIDTH_PX} then makes {@code computeGridColumns} resolve to exactly {@code columns}.
     * The same reasoning sizes {@code cellHeight} so {@link
     * GridViewSizer#computeGridPrefHeight}'s row span comes out to exactly {@link #ROW_HEIGHT_PX}.
     */
    private static GridView<CardElement> riggedGrid(int columns) {
        GridView<CardElement> grid = new GridView<>();
        grid.setPadding(Insets.EMPTY);
        grid.setHorizontalCellSpacing(0);
        grid.setVerticalCellSpacing(0);
        grid.setCellWidth(COLUMN_WIDTH_PX - 2 * GridViewSizer.getCellInnerPadding());
        grid.setCellHeight(ROW_HEIGHT_PX - 2 * GridViewSizer.getCellInnerPadding() + 4);
        grid.setPrefWidth(columns * COLUMN_WIDTH_PX);
        return grid;
    }

    private static int expectedRows(int itemCount, int columns) {
        if (itemCount <= 0) {
            return 0;
        }
        return (int) Math.ceil((double) itemCount / columns);
    }

    private static double expectedHeight(int itemCount, int columns) {
        int rows = expectedRows(itemCount, columns);
        return rows == 0 ? 0.0 : rows * ROW_HEIGHT_PX + 1.0;
    }

    /**
     * {@code (columnsPerRow, itemCount)} pairs at every row-boundary crossing (immediately
     * below, at, and immediately above) for a few different column counts, plus the zero/edge
     * cases. Columns 4 and 5 mirror the two concrete examples raised in the original
     * investigation; column 1 is the degenerate single-column case.
     */
    static Stream<Arguments> boundaryCases() {
        return Stream.of(
                // columnsPerRow = 1: every item is its own row.
                Arguments.of(1, 0), Arguments.of(1, 1), Arguments.of(1, 2), Arguments.of(1, 3),
                // columnsPerRow = 4: row boundaries at 4, 8, 16.
                Arguments.of(4, 0), Arguments.of(4, 1), Arguments.of(4, 3), Arguments.of(4, 4),
                Arguments.of(4, 5), Arguments.of(4, 7), Arguments.of(4, 8), Arguments.of(4, 9),
                Arguments.of(4, 15), Arguments.of(4, 16), Arguments.of(4, 17),
                // columnsPerRow = 5: row boundaries at 5, 10, 25.
                Arguments.of(5, 0), Arguments.of(5, 1), Arguments.of(5, 4), Arguments.of(5, 5),
                Arguments.of(5, 6), Arguments.of(5, 9), Arguments.of(5, 10), Arguments.of(5, 11),
                Arguments.of(5, 24), Arguments.of(5, 25), Arguments.of(5, 26)
        );
    }

    static Stream<Arguments> riggedColumnCounts() {
        return Stream.of(Arguments.of(1), Arguments.of(4), Arguments.of(5));
    }

    @ParameterizedTest(name = "columns={0}, itemCount={1}")
    @MethodSource("boundaryCases")
    void adjustGridViewHeight_atRowBoundary_computesExactRowCount(int columns, int itemCount) {
        GridView<CardElement> grid = riggedGrid(columns);

        GridViewSizer.adjustGridViewHeight(grid, itemCount);

        double expected = expectedHeight(itemCount, columns);
        String description = String.format(
                "columns=%d itemCount=%d: expected %d row(s) (%.1fpx)",
                columns, itemCount, expectedRows(itemCount, columns), expected);
        assertEquals(expected, grid.getPrefHeight(), 0.001, description);
        assertEquals(expected, grid.getMinHeight(), 0.001, description);
        assertEquals(expected, grid.getMaxHeight(), 0.001, description);
    }

    @ParameterizedTest(name = "columns={0}")
    @MethodSource("riggedColumnCounts")
    void computeGridColumns_matchesRiggedColumnCount(int columns) {
        GridView<CardElement> grid = riggedGrid(columns);

        assertEquals(columns, GridViewSizer.computeGridColumns(grid),
                "riggedGrid's width was sized to produce exactly this many columns -- if this "
                        + "fails, every other case in this class is silently testing the wrong "
                        + "column count");
    }
}