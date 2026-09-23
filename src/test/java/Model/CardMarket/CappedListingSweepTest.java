package Model.CardMarket;

import Model.CardsLists.Card;
import Model.CardsLists.CardElement;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.Test;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/**
 * CappedListingSweepTest.java
 * <p>
 * Runs the both-ends sweep against a fake seller listing that behaves the way a capped
 * CardMarket listing does: only the first {@code visibleCap} rows of the requested sort order
 * are served, in pages of {@code pageSize}, and a page past them has no offers. No network,
 * browser or delay is involved. The second half covers the row-identity helpers on
 * {@link CardScraper} that the sweep is built on.
 */
public class CappedListingSweepTest {

    private static final Pattern PAGE_PARAMETER = Pattern.compile("[?&]site=(\\d+)");
    private static final CardMarketOffersUrl SLICE =
            CardMarketOffersUrl.forSeller("DateACard", 0.3).withExpansionIds(List.of("2602"));
    /**
     * Real names and article ids from DateACard's captured page: "A Major Upset" appears in
     * several conditions as separate offers.
     */
    private static final String CAPTURED_ROWS_HTML = tableHtml(
            rowHtml("1690422508", "A Major Upset")
                    + rowHtml("1690422507", "A Major Upset")
                    + rowHtml("2102179230", "A Shattered, Colorless Realm"));

    private static int pageNumberOf(String url) {
        Matcher matcher = PAGE_PARAMETER.matcher(url);
        return matcher.find() ? Integer.parseInt(matcher.group(1)) : 1;
    }

    private static String rowHtml(String articleId, String cardName) {
        return "<div id=\"stockRow" + articleId + "\" class=\"row g-0 article-row\">"
                + "<div class=\"col-sellerProductInfo col\"><div class=\"col-seller col-12 col-lg-auto\">"
                + "<a href=\"/en/YuGiOh/Products/Singles/Some-Set/" + cardName.replace(' ', '-') + "\">"
                + cardName + "</a></div></div>"
                + "<div class=\"col-offer col-auto\"><div class=\"price-container d-none d-md-flex\">"
                + "<span class=\"color-primary\">0,19 \u20ac</span></div></div></div>";
    }

    private static String tableHtml(String rows) {
        return "<div id=\"UserOffersTable\"><div class=\"table-body\">" + rows + "</div></div>";
    }

    private static String noOffersHtml() {
        return "<div>There are no offers for your selected category and/or filters.</div>";
    }

    /**
     * Keeps every row of the page as an entry carrying its article id, so what the sweep did
     * with duplicates is visible in its result.
     */
    private static List<CardScraper.Entry> parseAllRows(Document page, String pageUrl) {
        List<String> names = CardScraper.extractOfferRowNames(page);
        List<String> articleIds = CardScraper.extractOfferArticleIds(page);
        List<CardScraper.Entry> entries = new ArrayList<>();
        for (int i = 0; i < names.size(); i++) {
            CardScraper.Entry entry = new CardScraper.Entry(names.get(i), 0.19, pageUrl);
            entry.articleId = articleIds.get(i);
            entries.add(entry);
        }
        return entries;
    }

    private static List<CardScraper.Entry> parseRowsWithoutArticleIds(Document page, String pageUrl) {
        List<CardScraper.Entry> entries = new ArrayList<>();
        for (String name : CardScraper.extractOfferRowNames(page)) {
            entries.add(new CardScraper.Entry(name, 0.19, pageUrl));
        }
        return entries;
    }

    private static CappedListingSweep.Result sweepOf(FakeListing listing) {
        Document ascendingFirstPage = listing.fetch(SLICE.build());
        return CappedListingSweep.sweep(SLICE, ascendingFirstPage, listing::fetch, CappedListingSweepTest::parseAllRows);
    }

    private static List<String> articleIdsOf(CappedListingSweep.Result result) {
        List<String> articleIds = new ArrayList<>();
        for (CardScraper.Entry entry : result.entries) {
            articleIds.add(entry.articleId);
        }
        return articleIds;
    }

    private static void assertSameIdsWithoutDuplicates(List<String> expectedIds, List<String> actualIds) {
        assertEquals(actualIds.size(), new HashSet<>(actualIds).size(), "no offer may appear twice: " + actualIds);
        assertEquals(new HashSet<>(expectedIds), new HashSet<>(actualIds));
    }

    // ─────────────────────────────────────────────────────────────────────────
    // The two passes meeting
    // ─────────────────────────────────────────────────────────────────────────

    private static Document endlessPage(String url) {
        boolean descending = url.contains("sortBy=name_desc");
        int page = pageNumberOf(url);
        String prefix = descending ? "desc" : "asc";
        String firstId = (descending ? "9" : "1") + String.format("%05d", page * 2);
        String secondId = (descending ? "9" : "1") + String.format("%05d", page * 2 + 1);
        String rows = rowHtml(firstId, prefix + String.format("%05d", page * 2))
                + rowHtml(secondId, prefix + String.format("%05d", page * 2 + 1));
        return Jsoup.parse(tableHtml(rows), url);
    }

    @Test
    public void sweep_coversAListingUpToTwiceTheCapAndReportsEveryOfferOnce() {
        // 10 offers, only 6 visible per direction: A-F ascending, J-E descending, overlapping on E and F.
        FakeListing listing = new FakeListing(
                List.of("A", "B", "C", "D", "E", "F", "G", "H", "I", "J"), 6, 2, false);

        CappedListingSweep.Result result = sweepOf(listing);

        assertTrue(result.fullyCovered);
        assertSameIdsWithoutDuplicates(listing.allArticleIds(), articleIdsOf(result));
        assertEquals(3, result.ascendingPagesRead);
        assertEquals(3, result.descendingPagesRead);
    }

    @Test
    public void sweep_readsTheDescendingPassOnlyUntilItReachesTheLastAscendingName() {
        FakeListing listing = new FakeListing(
                List.of("A", "B", "C", "D", "E", "F", "G", "H", "I", "J"), 6, 2, false);

        sweepOf(listing);

        long descendingRequests = listing.requestedUrls.stream().filter(url -> url.contains("name_desc")).count();
        assertEquals(3, descendingRequests, "J-I, H-G, then F-E which contains the remembered F");
    }

    @Test
    public void sweep_ofAListingThatWasNeverHiddenFinishesAfterOneDescendingPage() {
        FakeListing listing = new FakeListing(List.of("A", "B", "C", "D", "E"), 6, 2, false);

        CappedListingSweep.Result result = sweepOf(listing);

        assertTrue(result.fullyCovered);
        assertEquals(1, result.descendingPagesRead);
        assertSameIdsWithoutDuplicates(listing.allArticleIds(), articleIdsOf(result));
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Not meeting
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    public void sweep_keepsReadingWhileTheDescendingPageStillEndsOnTheRememberedName() {
        // Three offers share the name D, and the ascending pass stops inside them. In descending
        // order they end the second page (F,E | D,D) and the run of D's may continue on the next.
        FakeListing listing = new FakeListing(List.of("A", "B", "C", "D", "D", "D", "E", "F"), 4, 2, false);

        CappedListingSweep.Result result = sweepOf(listing);

        assertTrue(result.fullyCovered);
        assertSameIdsWithoutDuplicates(listing.allArticleIds(), articleIdsOf(result));
        long descendingRequests = listing.requestedUrls.stream().filter(url -> url.contains("name_desc")).count();
        assertEquals(3, descendingRequests, "the page after the D's is requested to see the run has ended");
    }

    @Test
    public void sweep_reportsAGapWhenTheListingIsLargerThanTwiceTheCap() {
        // 14 offers, 6 visible per direction: A-F and N-I. G and H are unreachable.
        FakeListing listing = new FakeListing(
                List.of("A", "B", "C", "D", "E", "F", "G", "H", "I", "J", "K", "L", "M", "N"), 6, 2, false);

        CappedListingSweep.Result result = sweepOf(listing);

        assertFalse(result.fullyCovered);
        assertEquals(12, result.entries.size());
        assertFalse(articleIdsOf(result).contains("5007"), "G is in the gap");
        assertFalse(articleIdsOf(result).contains("5008"), "H is in the gap");
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Termination
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    public void sweep_doesNotStartTheDescendingPassAfterAnAscendingFetchFailure() {
        FakeListing listing = new FakeListing(
                List.of("A", "B", "C", "D", "E", "F", "G", "H", "I", "J"), 6, 2, false);
        List<String> requestedUrls = new ArrayList<>();
        CappedListingSweep.PageFetcher failingOnPageTwo = url -> {
            requestedUrls.add(url);
            return pageNumberOf(url) == 2 ? null : listing.fetch(url);
        };
        Document ascendingFirstPage = listing.fetch(SLICE.build());

        CappedListingSweep.Result result = CappedListingSweep.sweep(
                SLICE, ascendingFirstPage, failingOnPageTwo, CappedListingSweepTest::parseAllRows);

        assertFalse(result.fullyCovered);
        assertEquals(2, result.entries.size(), "only page 1 was read");
        assertTrue(requestedUrls.stream().noneMatch(url -> url.contains("name_desc")));
    }

    @Test
    public void sweep_stopsWhenTheSiteAnswersOutOfRangePagesWithItsLastPageAgain() {
        FakeListing listing = new FakeListing(
                List.of("A", "B", "C", "D", "E", "F", "G", "H", "I", "J", "K", "L", "M", "N"), 6, 2, true);

        CappedListingSweep.Result result = sweepOf(listing);

        assertFalse(result.fullyCovered);
        assertEquals(12, result.entries.size());
        assertTrue(listing.requestedUrls.size() < 20, "must not keep requesting pages: " + listing.requestedUrls.size());
    }

    @Test
    public void sweep_isBoundedByTheMaximumNumberOfPagesForAListingThatNeverEnds() {
        List<String> requestedUrls = new ArrayList<>();
        CappedListingSweep.PageFetcher endlessListing = url -> {
            requestedUrls.add(url);
            return endlessPage(url);
        };
        Document ascendingFirstPage = endlessPage(SLICE.build());

        CappedListingSweep.Result result = CappedListingSweep.sweep(
                SLICE, ascendingFirstPage, endlessListing, CappedListingSweepTest::parseAllRows);

        assertFalse(result.fullyCovered);
        assertEquals(CappedListingSweep.MAX_PAGES_PER_DIRECTION, result.ascendingPagesRead);
        assertEquals(CappedListingSweep.MAX_PAGES_PER_DIRECTION, result.descendingPagesRead);
        assertEquals(2 * CappedListingSweep.MAX_PAGES_PER_DIRECTION - 1, requestedUrls.size());
    }

    // ─────────────────────────────────────────────────────────────────────────
    // De-duplication
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    public void sweep_keepsEntriesThatHaveNoArticleIdInsteadOfDroppingThem() {
        FakeListing listing = new FakeListing(List.of("A", "B", "C", "D", "E"), 6, 2, false);
        Document ascendingFirstPage = listing.fetch(SLICE.build());

        CappedListingSweep.Result result = CappedListingSweep.sweep(
                SLICE, ascendingFirstPage, listing::fetch, CappedListingSweepTest::parseRowsWithoutArticleIds);

        assertEquals(7, result.entries.size(), "5 ascending rows plus the 2 rows of the descending page");
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Row identity helpers on CardScraper
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    public void extractOfferRowNames_returnsEveryRowNameInPageOrder() {
        Document doc = Jsoup.parse(CAPTURED_ROWS_HTML, "https://www.cardmarket.com/");

        assertEquals(List.of("A Major Upset", "A Major Upset", "A Shattered, Colorless Realm"),
                CardScraper.extractOfferRowNames(doc));
    }

    @Test
    public void extractOfferRowNames_skipsRowsWithoutAProductLinkAndIgnoresOtherPages() {
        Document withOddRow = Jsoup.parse(tableHtml(
                rowHtml("1", "A Major Upset")
                        + "<div id=\"stockRow2\" class=\"row g-0 article-row\">no link here</div>"), "https://www.cardmarket.com/");
        Document noTable = Jsoup.parse(noOffersHtml(), "https://www.cardmarket.com/");

        assertEquals(List.of("A Major Upset"), CardScraper.extractOfferRowNames(withOddRow));
        assertEquals(List.of(), CardScraper.extractOfferRowNames(noTable));
    }

    @Test
    public void extractOfferArticleIds_returnsTheDigitsAfterStockRowInPageOrder() {
        Document doc = Jsoup.parse(CAPTURED_ROWS_HTML, "https://www.cardmarket.com/");

        assertEquals(List.of("1690422508", "1690422507", "2102179230"), CardScraper.extractOfferArticleIds(doc));
    }

    @Test
    public void extractOfferArticleIds_skipsRowsWhoseIdIsMissingOrHasAnotherShape() {
        Document doc = Jsoup.parse(tableHtml(
                "<div class=\"row g-0 article-row\"><a href=\"/en/YuGiOh/Products/Singles/S/X\">X</a></div>"
                        + "<div id=\"somethingElse7\" class=\"row g-0 article-row\"></div>"
                        + "<div id=\"stockRow\" class=\"row g-0 article-row\"></div>"
                        + rowHtml("42", "Y")), "https://www.cardmarket.com/");

        assertEquals(List.of("42"), CardScraper.extractOfferArticleIds(doc));
    }

    @Test
    public void parseOfferRows_recordsTheArticleIdOfEachMatchedOffer() {
        Document doc = Jsoup.parse(CAPTURED_ROWS_HTML, "https://www.cardmarket.com/");
        Card card = new Card();
        card.setName_EN("A Major Upset");
        card.setName_FR("Un Grand Bouleversement");
        card.setImagePath("image/A Major Upset");
        List<CardElement> ouicheList = List.of(new CardElement(card));

        List<CardScraper.Entry> entries = CardScraper.parseOfferRows(
                doc, ouicheList, 1.0, Map.of(), "https://www.cardmarket.com/page");

        assertEquals(2, entries.size(), "the two offers of A Major Upset, not the other card");
        Set<String> articleIds = new HashSet<>();
        for (CardScraper.Entry entry : entries) {
            articleIds.add(entry.articleId);
        }
        assertEquals(Set.of("1690422508", "1690422507"), articleIds);
    }

    /**
     * A listing of offers sorted by name (then article id), served the way a capped CardMarket
     * listing is. Rows must be given in ascending name order.
     */
    private static final class FakeListing {
        final List<String> requestedUrls = new ArrayList<>();
        private final List<String> ascendingNames;
        private final int visibleCap;
        private final int pageSize;
        private final boolean clampOutOfRangePages;

        FakeListing(List<String> ascendingNames, int visibleCap, int pageSize, boolean clampOutOfRangePages) {
            this.ascendingNames = ascendingNames;
            this.visibleCap = visibleCap;
            this.pageSize = pageSize;
            this.clampOutOfRangePages = clampOutOfRangePages;
        }

        /**
         * Article ids are 5001, 5002, ... in ascending order, so a row's id says where it sits.
         */
        List<String> allArticleIds() {
            List<String> articleIds = new ArrayList<>();
            for (int i = 0; i < ascendingNames.size(); i++) {
                articleIds.add(String.valueOf(5001 + i));
            }
            return articleIds;
        }

        Document fetch(String url) {
            requestedUrls.add(url);
            boolean descending = url.contains("sortBy=name_desc");

            List<Integer> rowIndexes = new ArrayList<>();
            for (int i = 0; i < ascendingNames.size(); i++) {
                rowIndexes.add(descending ? ascendingNames.size() - 1 - i : i);
            }
            List<Integer> visibleRowIndexes = rowIndexes.subList(0, Math.min(visibleCap, rowIndexes.size()));

            int firstRow = (pageNumberOf(url) - 1) * pageSize;
            if (firstRow >= visibleRowIndexes.size()) {
                if (clampOutOfRangePages && !visibleRowIndexes.isEmpty()) {
                    firstRow = ((visibleRowIndexes.size() - 1) / pageSize) * pageSize;
                } else {
                    return Jsoup.parse(noOffersHtml(), url);
                }
            }
            int endRow = Math.min(firstRow + pageSize, visibleRowIndexes.size());

            StringBuilder rows = new StringBuilder();
            for (int visibleIndex = firstRow; visibleIndex < endRow; visibleIndex++) {
                int rowIndex = visibleRowIndexes.get(visibleIndex);
                rows.append(rowHtml(String.valueOf(5001 + rowIndex), ascendingNames.get(rowIndex)));
            }
            return Jsoup.parse(tableHtml(rows.toString()), url);
        }
    }
}