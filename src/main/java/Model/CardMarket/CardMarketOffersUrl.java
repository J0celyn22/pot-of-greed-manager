package Model.CardMarket;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * CardMarketOffersUrl.java
 * <p>
 * Builds the URL of one seller's Yu-Gi-Oh singles offers listing, with the filters, sort order
 * and page {@link CardScraper} asks for. Immutable: every {@code with...} method returns a new
 * instance, so a filtered query can be derived from a shared base query without affecting it.
 * <p>
 * The parameters are always emitted in the order CardMarket's own filter form produces them:
 * the multi-select filters first ({@code idExpansions}, then {@code idRarities}), then the
 * price and availability bounds, then the sort, and the page number last. For example
 * {@code ?idExpansions=2602%2C1651&idRarities=28&maxPrice=0.30&minAmt=1&sortBy=name_asc&site=2}.
 * A request with the filter appended after the sort and under its singular name
 * ({@code ...&sortBy=name_asc&idExpansion=2602}) did not filter at all, so neither the names
 * nor the order should be changed without checking a live page. Ids inside a multi-select
 * filter are separated by a percent-encoded comma, exactly as the site's own URLs show them.
 */
final class CardMarketOffersUrl {

    private static final String SELLER_URL_PREFIX = "https://www.cardmarket.com/en/YuGiOh/Users/";
    private static final String SELLER_URL_SUFFIX = "/Offers/Singles";
    private static final String ID_LIST_SEPARATOR = "%2C";
    private final String sellerOffersUrl;
    private final double maxPrice;
    private final List<String> expansionIds;
    private final String rarityId;
    private final Sort sort;
    private final int page;
    private CardMarketOffersUrl(
            String sellerOffersUrl, double maxPrice, List<String> expansionIds, String rarityId,
            Sort sort, int page) {
        this.sellerOffersUrl = sellerOffersUrl;
        this.maxPrice = maxPrice;
        this.expansionIds = expansionIds;
        this.rarityId = rarityId;
        this.sort = sort;
        this.page = page;
    }

    /**
     * The unfiltered listing of {@code sellerUsername}'s singles at or under {@code maxPrice},
     * sorted by name ascending, first page.
     */
    static CardMarketOffersUrl forSeller(String sellerUsername, double maxPrice) {
        return new CardMarketOffersUrl(
                SELLER_URL_PREFIX + sellerUsername + SELLER_URL_SUFFIX, maxPrice, List.of(), null,
                Sort.NAME_ASCENDING, 1);
    }

    /**
     * Restricts the listing to the given expansions; an empty list removes the restriction.
     */
    CardMarketOffersUrl withExpansionIds(List<String> newExpansionIds) {
        return new CardMarketOffersUrl(
                sellerOffersUrl, maxPrice, List.copyOf(newExpansionIds), rarityId, sort, page);
    }

    /**
     * Restricts the listing to one rarity; {@code null} removes the restriction.
     */
    CardMarketOffersUrl withRarityId(String newRarityId) {
        return new CardMarketOffersUrl(sellerOffersUrl, maxPrice, expansionIds, newRarityId, sort, page);
    }

    CardMarketOffersUrl withSort(Sort newSort) {
        return new CardMarketOffersUrl(sellerOffersUrl, maxPrice, expansionIds, rarityId, newSort, page);
    }

    /**
     * Selects a page of the listing, counted from 1. Page 1 is the URL without a page parameter.
     */
    CardMarketOffersUrl withPage(int newPage) {
        if (newPage < 1) {
            throw new IllegalArgumentException("Pages are counted from 1, was " + newPage);
        }
        return new CardMarketOffersUrl(sellerOffersUrl, maxPrice, expansionIds, rarityId, sort, newPage);
    }

    String build() {
        List<String> parameters = new ArrayList<>();
        if (!expansionIds.isEmpty()) {
            parameters.add("idExpansions=" + String.join(ID_LIST_SEPARATOR, expansionIds));
        }
        if (rarityId != null) {
            parameters.add("idRarities=" + rarityId);
        }
        parameters.add("maxPrice=" + String.format(Locale.US, "%.2f", maxPrice));
        parameters.add("minAmt=1");
        parameters.add("sortBy=" + sort.queryValue());
        if (page > 1) {
            parameters.add("site=" + page);
        }
        return sellerOffersUrl + "?" + String.join("&", parameters);
    }

    @Override
    public String toString() {
        return build();
    }

    /**
     * The sort orders this scraper uses. Descending order exists so a listing capped at its
     * first N results can also be read from its other end (see {@link CappedListingSweep}).
     */
    enum Sort {
        NAME_ASCENDING("name_asc"),
        NAME_DESCENDING("name_desc");

        private final String queryValue;

        Sort(String queryValue) {
            this.queryValue = queryValue;
        }

        String queryValue() {
            return queryValue;
        }
    }
}