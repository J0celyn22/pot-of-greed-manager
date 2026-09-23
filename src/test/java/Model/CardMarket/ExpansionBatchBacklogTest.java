package Model.CardMarket;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;

import static org.junit.jupiter.api.Assertions.*;

/**
 * ExpansionBatchBacklogTest.java
 * <p>
 * Exercises the batching and splitting rules on their own, with no network or scraping involved.
 */
public class ExpansionBatchBacklogTest {

    private static List<ExpansionBatchBacklog.Expansion> expansions(int count) {
        List<ExpansionBatchBacklog.Expansion> expansions = new ArrayList<>();
        for (int i = 1; i <= count; i++) {
            expansions.add(new ExpansionBatchBacklog.Expansion("Expansion " + i, String.valueOf(1000 + i)));
        }
        return expansions;
    }

    private static List<String> idsOf(ExpansionBatchBacklog.Batch batch) {
        return batch.ids();
    }

    private static int offersFor(String expansionId) {
        int number = Integer.parseInt(expansionId) - 1000;
        if (number == 7 || number == 55 || number == 56) {
            return 900;
        }
        return 30;
    }

    @Test
    public void constructor_groupsExpansionsInOrderIntoBatchesOfTheGivenSize() {
        ExpansionBatchBacklog backlog = new ExpansionBatchBacklog(expansions(7), 3);

        assertEquals(3, backlog.pendingBatchCount());
        assertEquals(List.of("1001", "1002", "1003"), idsOf(backlog.pollNext()));
        assertEquals(List.of("1004", "1005", "1006"), idsOf(backlog.pollNext()));
        assertEquals(List.of("1007"), idsOf(backlog.pollNext()));
        assertTrue(backlog.isEmpty());
    }

    @Test
    public void constructor_withABatchSizeLargerThanTheListMakesOneBatch() {
        ExpansionBatchBacklog backlog = new ExpansionBatchBacklog(expansions(4), 30);

        assertEquals(1, backlog.pendingBatchCount());
        assertEquals(4, backlog.pollNext().size());
    }

    @Test
    public void constructor_withMaxIntBatchSizeDoesNotOverflow() {
        ExpansionBatchBacklog backlog = new ExpansionBatchBacklog(expansions(5), Integer.MAX_VALUE);

        assertEquals(1, backlog.pendingBatchCount());
        assertEquals(5, backlog.pollNext().size());
    }

    @Test
    public void constructor_withNoExpansionsIsEmpty() {
        ExpansionBatchBacklog backlog = new ExpansionBatchBacklog(List.of(), 30);

        assertTrue(backlog.isEmpty());
        assertEquals(0, backlog.pendingBatchCount());
    }

    @Test
    public void constructor_rejectsABatchSizeBelowOne() {
        assertThrows(IllegalArgumentException.class, () -> new ExpansionBatchBacklog(expansions(3), 0));
        assertThrows(IllegalArgumentException.class, () -> new ExpansionBatchBacklog(expansions(3), -5));
    }

    @Test
    public void pollNext_onAnEmptyBacklogThrows() {
        ExpansionBatchBacklog backlog = new ExpansionBatchBacklog(List.of(), 30);

        assertThrows(NoSuchElementException.class, backlog::pollNext);
    }

    @Test
    public void batch_rejectsBeingEmpty() {
        assertThrows(IllegalArgumentException.class, () -> new ExpansionBatchBacklog.Batch(List.of()));
    }

    @Test
    public void batch_isNotAffectedByLaterChangesToTheListItWasBuiltFrom() {
        List<ExpansionBatchBacklog.Expansion> source = expansions(3);
        ExpansionBatchBacklog.Batch batch = new ExpansionBatchBacklog.Batch(source);

        source.clear();

        assertEquals(3, batch.size());
    }

    @Test
    public void batch_onlyExpansionReturnsTheSingleExpansionAndRefusesSeveral() {
        ExpansionBatchBacklog.Batch single = new ExpansionBatchBacklog.Batch(expansions(1));
        ExpansionBatchBacklog.Batch several = new ExpansionBatchBacklog.Batch(expansions(2));

        assertEquals("Expansion 1", single.onlyExpansion().label());
        assertThrows(IllegalStateException.class, several::onlyExpansion);
    }

    @Test
    public void batch_describeNamesASingleExpansionAndSummarizesSeveral() {
        assertEquals("expansion Expansion 1", new ExpansionBatchBacklog.Batch(expansions(1)).describe());
        assertEquals("batch of 4 expansions (first: Expansion 1, last: Expansion 4)",
                new ExpansionBatchBacklog.Batch(expansions(4)).describe());
    }

    @Test
    public void putBackSplit_putsBothHalvesAtTheFrontInOrder() {
        ExpansionBatchBacklog backlog = new ExpansionBatchBacklog(expansions(10), 4);
        ExpansionBatchBacklog.Batch firstBatch = backlog.pollNext();

        backlog.putBackSplit(firstBatch);

        assertEquals(List.of("1001", "1002"), idsOf(backlog.pollNext()));
        assertEquals(List.of("1003", "1004"), idsOf(backlog.pollNext()));
        assertEquals(List.of("1005", "1006", "1007", "1008"), idsOf(backlog.pollNext()));
        assertEquals(List.of("1009", "1010"), idsOf(backlog.pollNext()));
        assertTrue(backlog.isEmpty());
    }

    @Test
    public void putBackSplit_ofAnOddSizedBatchMakesTheFirstHalfTheLargerOne() {
        ExpansionBatchBacklog backlog = new ExpansionBatchBacklog(expansions(3), 3);

        backlog.putBackSplit(backlog.pollNext());

        assertEquals(List.of("1001", "1002"), idsOf(backlog.pollNext()));
        assertEquals(List.of("1003"), idsOf(backlog.pollNext()));
    }

    @Test
    public void putBackSplit_ofTwoExpansionsMakesTwoSingles() {
        ExpansionBatchBacklog backlog = new ExpansionBatchBacklog(expansions(2), 2);

        backlog.putBackSplit(backlog.pollNext());

        assertEquals(2, backlog.pendingBatchCount());
        assertEquals(1, backlog.pollNext().size());
        assertEquals(1, backlog.pollNext().size());
    }

    @Test
    public void putBackSplit_ofASingleExpansionThrows() {
        ExpansionBatchBacklog backlog = new ExpansionBatchBacklog(expansions(1), 30);
        ExpansionBatchBacklog.Batch single = backlog.pollNext();

        assertThrows(IllegalStateException.class, () -> backlog.putBackSplit(single));
    }

    @Test
    public void splittingCappedBatchesUntilTheyFit_yieldsEveryExpansionExactlyOnceAndInOrder() {
        // Stand-in for CardMarket's cap: a batch is "over the cap" when its offers add up to more
        // than 2000. Three expansions are heavy on their own, so some batches only fit once they
        // are down to a single expansion.
        List<ExpansionBatchBacklog.Expansion> all = expansions(100);
        ExpansionBatchBacklog backlog = new ExpansionBatchBacklog(all, 30);
        List<String> acceptedIds = new ArrayList<>();
        int requests = 0;

        while (!backlog.isEmpty()) {
            ExpansionBatchBacklog.Batch batch = backlog.pollNext();
            requests++;
            int offers = 0;
            for (ExpansionBatchBacklog.Expansion expansion : batch.expansions()) {
                offers += offersFor(expansion.id());
            }
            boolean overTheCap = offers > 2000;
            if (overTheCap && batch.size() > 1) {
                backlog.putBackSplit(batch);
            } else {
                acceptedIds.addAll(batch.ids());
            }
        }

        List<String> expectedIds = all.stream().map(ExpansionBatchBacklog.Expansion::id).toList();
        assertEquals(expectedIds, acceptedIds, "every expansion once, in its original order");
        assertTrue(requests < 2 * all.size(), "splitting halves batches, so it cannot take 2n or more requests");
    }
}