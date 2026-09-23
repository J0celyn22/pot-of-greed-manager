package Model.CardMarket;

import org.jsoup.nodes.Document;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * CappedListingSweep.java
 * <p>
 * Last resort for a listing that is still over CardMarket's result cap after every filter
 * {@link CardScraper} can add: CardMarket only serves the first N results of a listing in the
 * requested sort order (N being the cap, 2000 at the time of writing), so the listing is read
 * from both ends.
 * <ol>
 *   <li>Ascending (A-Z): pages are read until CardMarket stops returning offers. The name of the
 *       last offer row seen is remembered.</li>
 *   <li>Descending (Z-A): pages are read until the remembered name shows up again. Everything
 *       past that point was already covered by the ascending pass, so the two passes have met.</li>
 * </ol>
 * That covers up to twice the cap. If the remembered name is never reached, the listing is
 * larger than that and the result reports it as not fully covered.
 * <p>
 * Offers are de-duplicated by CardMarket's own per-offer article id, since the two passes
 * overlap. The stop rule for the descending pass keeps reading while the page still ends on the
 * remembered name, because offers sharing that name may continue on the next page and their
 * relative order is not something the scraper controls.
 * <p>
 * Page fetching and row parsing are injected, so the sweep itself needs neither a browser nor
 * the polite delay between requests and can be tested against a fake listing.
 */
final class CappedListingSweep {

    /**
     * Safety net against a listing that never ends or never repeats. A 2000-result cap is 100
     * pages of 20 per direction, so this is three times what a real capped listing can need.
     */
    static final int MAX_PAGES_PER_DIRECTION = 300;

    private CappedListingSweep() {
    }

    /**
     * @param slice              the capped listing; its own sort and page are ignored
     * @param ascendingFirstPage page 1 of {@code slice} sorted ascending, already fetched by the
     *                           caller when it found the listing capped, so it is not fetched twice
     */
    static Result sweep(
            CardMarketOffersUrl slice, Document ascendingFirstPage, PageFetcher pageFetcher,
            RowParser rowParser) {

        Set<String> seenArticleIds = new HashSet<>();
        List<CardScraper.Entry> entries = new ArrayList<>();

        DirectionOutcome ascending = readDirection(
                slice.withSort(CardMarketOffersUrl.Sort.NAME_ASCENDING), ascendingFirstPage, null,
                pageFetcher, rowParser, seenArticleIds, entries);
        if (ascending.fetchFailed || ascending.lastRowName == null) {
            return new Result(entries, false, ascending.pagesRead, 0);
        }

        DirectionOutcome descending = readDirection(
                slice.withSort(CardMarketOffersUrl.Sort.NAME_DESCENDING), null, ascending.lastRowName,
                pageFetcher, rowParser, seenArticleIds, entries);
        return new Result(entries, descending.stopNameSeen, ascending.pagesRead, descending.pagesRead);
    }

    /**
     * Reads pages of one sort direction until the listing ends, a page repeats, a fetch fails,
     * the safety bound is hit, or (descending only, when {@code stopName} is given) the page
     * holding {@code stopName} has been read to the end of its run of equal names.
     * <p>
     * "The listing ends" means a page without offer rows. "A page repeats" means the page's
     * article ids equal the previous page's, which is what a site that clamps out-of-range page
     * numbers to its last page would return.
     */
    private static DirectionOutcome readDirection(
            CardMarketOffersUrl directionSlice, Document firstPage, String stopName,
            PageFetcher pageFetcher, RowParser rowParser, Set<String> seenArticleIds,
            List<CardScraper.Entry> entries) {

        DirectionOutcome outcome = new DirectionOutcome();
        List<String> previousArticleIds = List.of();

        for (int pageNumber = 1; pageNumber <= MAX_PAGES_PER_DIRECTION; pageNumber++) {
            String pageUrl = directionSlice.withPage(pageNumber).build();
            Document page = (pageNumber == 1 && firstPage != null) ? firstPage : pageFetcher.fetchPage(pageUrl);
            if (page == null) {
                outcome.fetchFailed = true;
                break;
            }

            List<String> rowNames = CardScraper.extractOfferRowNames(page);
            if (rowNames.isEmpty()) {
                break;
            }
            List<String> articleIds = CardScraper.extractOfferArticleIds(page);
            if (!articleIds.isEmpty() && articleIds.equals(previousArticleIds)) {
                break;
            }
            previousArticleIds = articleIds;
            outcome.pagesRead++;

            addNewEntries(rowParser.parseRows(page, pageUrl), seenArticleIds, entries);
            outcome.lastRowName = rowNames.get(rowNames.size() - 1);

            if (stopName != null) {
                if (rowNames.contains(stopName)) {
                    outcome.stopNameSeen = true;
                }
                if (outcome.stopNameSeen && !stopName.equals(outcome.lastRowName)) {
                    break;
                }
            }
        }
        return outcome;
    }

    /**
     * Keeps an entry unless another entry with the same article id was already kept. Entries
     * without an article id cannot be matched to anything, so they are always kept.
     */
    private static void addNewEntries(
            List<CardScraper.Entry> pageEntries, Set<String> seenArticleIds, List<CardScraper.Entry> entries) {
        for (CardScraper.Entry entry : pageEntries) {
            if (entry.articleId == null || seenArticleIds.add(entry.articleId)) {
                entries.add(entry);
            }
        }
    }

    /**
     * Fetches one listing page.
     */
    @FunctionalInterface
    interface PageFetcher {

        /**
         * @return the page, or {@code null} if it could not be fetched
         */
        Document fetchPage(String pageUrl);
    }

    /**
     * Turns the offer rows of one fetched page into the entries worth keeping.
     */
    @FunctionalInterface
    interface RowParser {
        List<CardScraper.Entry> parseRows(Document page, String pageUrl);
    }

    /**
     * What a sweep found.
     */
    static final class Result {
        final List<CardScraper.Entry> entries;
        /**
         * Whether the ascending and descending passes met, i.e. nothing in between was missed.
         */
        final boolean fullyCovered;
        final int ascendingPagesRead;
        final int descendingPagesRead;

        Result(List<CardScraper.Entry> entries, boolean fullyCovered, int ascendingPagesRead,
               int descendingPagesRead) {
            this.entries = entries;
            this.fullyCovered = fullyCovered;
            this.ascendingPagesRead = ascendingPagesRead;
            this.descendingPagesRead = descendingPagesRead;
        }
    }

    private static final class DirectionOutcome {
        int pagesRead = 0;
        String lastRowName = null;
        boolean stopNameSeen = false;
        boolean fetchFailed = false;
    }
}