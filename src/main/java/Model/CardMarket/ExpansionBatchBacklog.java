package Model.CardMarket;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

/**
 * ExpansionBatchBacklog.java
 * <p>
 * The pending work of {@link CardScraper}'s expansion fallback. CardMarket's offers filter
 * accepts several expansions at once, so expansions are requested in batches instead of one
 * request each. A batch whose result set is still over CardMarket's cap is split in two, and
 * both halves go back to the front of the queue, so the same expansions are retried in smaller
 * groups before the scraper moves on. Repeated splitting always ends: a batch of one expansion
 * cannot be split and is narrowed by other filters instead.
 * <p>
 * Splitting keeps the original expansion order, so the batches accepted over a whole run, read
 * in the order they were handed out, contain every expansion exactly once and in its original
 * order. Pure bookkeeping, with no network or scraping, so the rules can be tested on their own.
 */
final class ExpansionBatchBacklog {

    private final Deque<Batch> pendingBatches = new ArrayDeque<>();

    /**
     * @param expansions all expansions to scrape, in the order they should be requested
     * @param batchSize  how many expansions go into each initial batch (the last one may be smaller)
     */
    ExpansionBatchBacklog(List<Expansion> expansions, int batchSize) {
        if (batchSize < 1) {
            throw new IllegalArgumentException("batchSize must be at least 1, was " + batchSize);
        }
        int start = 0;
        while (start < expansions.size()) {
            int end = start + Math.min(batchSize, expansions.size() - start);
            pendingBatches.addLast(new Batch(expansions.subList(start, end)));
            start = end;
        }
    }

    boolean isEmpty() {
        return pendingBatches.isEmpty();
    }

    int pendingBatchCount() {
        return pendingBatches.size();
    }

    /**
     * Removes and returns the next batch to request.
     *
     * @throws java.util.NoSuchElementException if nothing is pending
     */
    Batch pollNext() {
        return pendingBatches.removeFirst();
    }

    /**
     * Splits a batch that turned out to be over the result cap and puts both halves back at the
     * front of the queue, first half next, so they are retried before any other pending batch.
     *
     * @throws IllegalStateException if the batch holds a single expansion
     */
    void putBackSplit(Batch batch) {
        List<Batch> halves = batch.split();
        pendingBatches.addFirst(halves.get(1));
        pendingBatches.addFirst(halves.get(0));
    }

    /**
     * One entry of the seller's expansion filter: its display label (offer count already
     * stripped) and the id CardMarket's filter expects.
     */
    record Expansion(String label, String id) {
    }

    /**
     * A non-empty, ordered group of expansions requested together.
     */
    record Batch(List<Expansion> expansions) {

        Batch {
            if (expansions.isEmpty()) {
                throw new IllegalArgumentException("A batch needs at least one expansion.");
            }
            expansions = List.copyOf(expansions);
        }

        int size() {
            return expansions.size();
        }

        List<String> ids() {
            return expansions.stream().map(Expansion::id).toList();
        }

        /**
         * The expansion of a batch that has been split down to one; anything else is a caller
         * mistake, since a several-expansion batch has no single expansion to narrow further.
         */
        Expansion onlyExpansion() {
            if (expansions.size() != 1) {
                throw new IllegalStateException("Batch has " + expansions.size() + " expansions, not one.");
            }
            return expansions.get(0);
        }

        /**
         * Short label for log and output-file lines: the expansion's name for a single one,
         * otherwise the size and the first and last expansion, enough to find the batch again.
         */
        String describe() {
            if (expansions.size() == 1) {
                return "expansion " + expansions.get(0).label();
            }
            return "batch of " + expansions.size() + " expansions (first: " + expansions.get(0).label()
                    + ", last: " + expansions.get(expansions.size() - 1).label() + ")";
        }

        /**
         * Splits into two consecutive halves, the first being the larger one when the size is odd.
         */
        List<Batch> split() {
            if (expansions.size() < 2) {
                throw new IllegalStateException("A batch of one expansion cannot be split.");
            }
            int firstHalfSize = (expansions.size() + 1) / 2;
            return List.of(
                    new Batch(expansions.subList(0, firstHalfSize)),
                    new Batch(expansions.subList(firstHalfSize, expansions.size())));
        }
    }
}