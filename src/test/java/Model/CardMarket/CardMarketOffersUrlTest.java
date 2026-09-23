package Model.CardMarket;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * CardMarketOffersUrlTest.java
 * <p>
 * Pins the URL format to what CardMarket's own pages produced when navigated by hand for the
 * DateACard seller: plural multi-select filter names first, then price/availability/sort, then
 * the page number. A filter appended after the sort under its singular name did not filter at
 * all, which is the failure these tests exist to keep from coming back.
 */
public class CardMarketOffersUrlTest {

    private static final String SELLER_URL =
            "https://www.cardmarket.com/en/YuGiOh/Users/DateACard/Offers/Singles";

    /**
     * The 36 expansion ids of the filtered page captured live (1887 hits over 95 pages).
     */
    private static final List<String> REAL_EXPANSION_IDS = List.of(
            "2602", "1651", "5420", "1433", "1497", "1498", "1672", "1671", "1715", "1714", "1808", "2314",
            "4225", "6159", "5337", "5465", "5735", "1260", "1352", "1386", "1419", "5403", "6008", "5145",
            "3670", "1174", "1012", "1171", "1680", "1487", "1475", "1423", "1653", "1518", "1462", "1440");

    @Test
    public void unfilteredUrlMatchesTheBaseUrlTheScraperFetchesFirst() {
        // CardScraper builds its very first request from buildBaseQueryString; the filtered
        // requests built here must stay in step with it.
        assertEquals(SELLER_URL + "?" + CardScraper.buildBaseQueryString(0.3),
                CardMarketOffersUrl.forSeller("DateACard", 0.3).build());
    }

    @Test
    public void expansionFilterUsesThePluralNameFirstAndAnEncodedCommaSeparator() {
        String url = CardMarketOffersUrl.forSeller("DateACard", 0.3)
                .withExpansionIds(List.of("2602", "1651", "5420")).build();

        assertEquals(SELLER_URL + "?idExpansions=2602%2C1651%2C5420&maxPrice=0.30&minAmt=1&sortBy=name_asc", url);
    }

    @Test
    public void aSingleExpansionIsAnIdExpansionsListOfOne() {
        String url = CardMarketOffersUrl.forSeller("DateACard", 0.3)
                .withExpansionIds(List.of("2602")).build();

        assertEquals(SELLER_URL + "?idExpansions=2602&maxPrice=0.30&minAmt=1&sortBy=name_asc", url);
    }

    @Test
    public void rarityFilterComesAfterTheExpansionFilterAndBeforeThePriceBounds() {
        String url = CardMarketOffersUrl.forSeller("DateACard", 0.3)
                .withExpansionIds(List.of("2602")).withRarityId("28").build();

        assertEquals(SELLER_URL + "?idExpansions=2602&idRarities=28&maxPrice=0.30&minAmt=1&sortBy=name_asc", url);
    }

    @Test
    public void descendingSortChangesOnlyTheSortValue() {
        String url = CardMarketOffersUrl.forSeller("DateACard", 0.3)
                .withExpansionIds(List.of("2602")).withRarityId("28")
                .withSort(CardMarketOffersUrl.Sort.NAME_DESCENDING).build();

        assertEquals(SELLER_URL + "?idExpansions=2602&idRarities=28&maxPrice=0.30&minAmt=1&sortBy=name_desc", url);
    }

    @Test
    public void pageNumberComesLastAndPageOneHasNone() {
        CardMarketOffersUrl query = CardMarketOffersUrl.forSeller("DateACard", 0.3)
                .withExpansionIds(List.of("2602"));

        assertEquals(SELLER_URL + "?idExpansions=2602&maxPrice=0.30&minAmt=1&sortBy=name_asc",
                query.withPage(1).build());
        assertEquals(SELLER_URL + "?idExpansions=2602&maxPrice=0.30&minAmt=1&sortBy=name_asc&site=2",
                query.withPage(2).build());
    }

    @Test
    public void unfilteredPageTwoMatchesTheUrlNavigatedByHand() {
        assertEquals(SELLER_URL + "?maxPrice=0.30&minAmt=1&sortBy=name_asc&site=2",
                CardMarketOffersUrl.forSeller("DateACard", 0.3).withPage(2).build());
    }

    @Test
    public void thirtySixExpansionsReproduceTheCapturedPageTwoUrl() {
        // https://www.cardmarket.com/en/YuGiOh/Users/DateACard/Offers/Singles?idExpansions=2602%2C...
        // %2C1440&maxPrice=0.3&minAmt=1&sortBy=name_asc&site=2 (only the price is formatted 0.30 here).
        String expected = SELLER_URL + "?idExpansions=" + String.join("%2C", REAL_EXPANSION_IDS)
                + "&maxPrice=0.30&minAmt=1&sortBy=name_asc&site=2";

        String url = CardMarketOffersUrl.forSeller("DateACard", 0.3)
                .withExpansionIds(REAL_EXPANSION_IDS).withPage(2).build();

        assertEquals(expected, url);
    }

    @Test
    public void neverEmitsTheSingularParameterNamesOfTheEarlierLayout() {
        String url = CardMarketOffersUrl.forSeller("DateACard", 0.3)
                .withExpansionIds(List.of("2602")).withRarityId("28").build();

        assertFalse(url.contains("idExpansion="));
        assertFalse(url.contains("idRarity="));
    }

    @Test
    public void filtersAreAlwaysBeforeTheSortNeverAppendedAfterIt() {
        String url = CardMarketOffersUrl.forSeller("DateACard", 0.3)
                .withExpansionIds(List.of("2602")).withRarityId("28").withPage(3).build();

        assertTrue(url.indexOf("idExpansions=") < url.indexOf("maxPrice="));
        assertTrue(url.indexOf("idRarities=") < url.indexOf("maxPrice="));
        assertTrue(url.indexOf("sortBy=") < url.indexOf("site="));
    }

    @Test
    public void emptyExpansionListAndNullRarityRemoveTheirFilters() {
        CardMarketOffersUrl filtered = CardMarketOffersUrl.forSeller("DateACard", 0.3)
                .withExpansionIds(List.of("2602")).withRarityId("28");

        String url = filtered.withExpansionIds(List.of()).withRarityId(null).build();

        assertEquals(SELLER_URL + "?maxPrice=0.30&minAmt=1&sortBy=name_asc", url);
    }

    @Test
    public void withMethodsReturnNewInstancesAndLeaveTheOriginalUntouched() {
        CardMarketOffersUrl original = CardMarketOffersUrl.forSeller("DateACard", 0.3);
        String originalUrl = original.build();

        original.withExpansionIds(List.of("2602")).withRarityId("28")
                .withSort(CardMarketOffersUrl.Sort.NAME_DESCENDING).withPage(4);

        assertEquals(originalUrl, original.build());
    }

    @Test
    public void expansionIdsAreNotAffectedByLaterChangesToTheListPassedIn() {
        List<String> ids = new ArrayList<>(List.of("2602", "1651"));
        CardMarketOffersUrl query = CardMarketOffersUrl.forSeller("DateACard", 0.3).withExpansionIds(ids);

        ids.clear();

        assertTrue(query.build().contains("idExpansions=2602%2C1651"));
    }

    @Test
    public void pagesBelowOneAreRejected() {
        CardMarketOffersUrl query = CardMarketOffersUrl.forSeller("DateACard", 0.3);

        assertThrows(IllegalArgumentException.class, () -> query.withPage(0));
        assertThrows(IllegalArgumentException.class, () -> query.withPage(-1));
    }
}