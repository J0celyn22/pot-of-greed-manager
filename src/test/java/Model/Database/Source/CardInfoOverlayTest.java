package Model.Database.Source;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.StringReader;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@code desktop_database_changes.md} B7 ({@code [S4-93]}): a format overlay ({@code cardinfo.php?misc=yes&format=genesys}
 * and {@code format=genesys ocg}) adds facts to the base cards without losing a base value. A fact the base lacks is added
 * under its own key, a fact the base has with another value is kept under {@code <format>.<key>}, and every card of the
 * overlay is marked {@code overlay.<format>=true}. Cards of the overlay that the base does not know are counted, not added.
 *
 * <p>Partitions. Card: in both files; only in the base; only in the overlay. Fact: new in the overlay; equal in both;
 * different in both.</p>
 */
class CardInfoOverlayTest {

    private static final String BASE = "{\"data\":["
            + "{\"id\":1,\"name\":\"A\",\"type\":\"Effect Monster\",\"atk\":100,\"card_images\":[{\"id\":1}],\"misc_info\":[{\"konami_id\":10,\"tcg_date\":\"2002-03-08\"}]},"
            + "{\"id\":2,\"name\":\"B\",\"card_images\":[{\"id\":2}]}]}";

    private static CardInfoResult cards(String text) throws IOException {
        return CardInfoReader.read(new StringReader(text), true);
    }

    @Test
    @DisplayName("points the base lacks are added under their own key and the card is marked as part of the overlay")
    void addsPointsAndMark() throws IOException {
        String overlay = "{\"data\":[{\"id\":1,\"name\":\"A\",\"card_images\":[{\"id\":1}],\"misc_info\":[{\"genesys_points\":3}]}]}";

        OverlayResult merged = CardInfoOverlay.merge(cards(BASE), cards(overlay), "genesys");
        SourceCard first = merged.result().cards().get(0);

        assertEquals("3", first.facts().get("misc_info.genesys_points"));
        assertEquals("true", first.facts().get("overlay.genesys"));
        assertEquals(1, merged.matched());
        assertEquals(0, merged.unknown());
    }

    @Test
    @DisplayName("a base value is never replaced: another value of the overlay is kept under <format>.<key>")
    void differentValueKeepsBoth() throws IOException {
        String overlay = "{\"data\":[{\"id\":1,\"name\":\"A\",\"atk\":999,\"card_images\":[{\"id\":1}],\"misc_info\":[{\"tcg_date\":\"2002-03-08\"}]}]}";

        SourceCard first = CardInfoOverlay.merge(cards(BASE), cards(overlay), "genesys_ocg").result().cards().get(0);

        assertEquals("100", first.facts().get("atk"));
        assertEquals("999", first.facts().get("genesys_ocg.atk"));
        assertFalse(first.facts().containsKey("genesys_ocg.misc_info.tcg_date"));
    }

    @Test
    @DisplayName("a card of the base that the overlay does not list is unchanged")
    void cardOutsideTheOverlayIsUnchanged() throws IOException {
        String overlay = "{\"data\":[{\"id\":1,\"name\":\"A\",\"card_images\":[{\"id\":1}],\"misc_info\":[{\"genesys_points\":3}]}]}";

        SourceCard second = CardInfoOverlay.merge(cards(BASE), cards(overlay), "genesys").result().cards().get(1);

        assertFalse(second.facts().containsKey("overlay.genesys"));
    }

    @Test
    @DisplayName("a card of the overlay that the base does not know is counted and not added")
    void unknownCardIsCounted() throws IOException {
        String overlay = "{\"data\":[{\"id\":77,\"name\":\"Z\",\"card_images\":[{\"id\":77}],\"misc_info\":[{\"genesys_points\":1}]}]}";

        OverlayResult merged = CardInfoOverlay.merge(cards(BASE), cards(overlay), "genesys");

        assertEquals(2, merged.result().cards().size());
        assertEquals(0, merged.matched());
        assertEquals(1, merged.unknown());
    }

    @Test
    @DisplayName("the two formats merge one after the other without losing each other's points")
    void twoFormatsInSequence() throws IOException {
        String genesys = "{\"data\":[{\"id\":1,\"name\":\"A\",\"card_images\":[{\"id\":1}],\"misc_info\":[{\"genesys_points\":3}]}]}";
        String genesysOcg = "{\"data\":[{\"id\":1,\"name\":\"A\",\"card_images\":[{\"id\":1}],\"misc_info\":[{\"genesys_ocg_points\":5}]}]}";

        CardInfoResult once = CardInfoOverlay.merge(cards(BASE), cards(genesys), "genesys").result();
        SourceCard first = CardInfoOverlay.merge(once, cards(genesysOcg), "genesys_ocg").result().cards().get(0);

        assertEquals("3", first.facts().get("misc_info.genesys_points"));
        assertEquals("5", first.facts().get("misc_info.genesys_ocg_points"));
        assertTrue(first.facts().containsKey("overlay.genesys"));
        assertTrue(first.facts().containsKey("overlay.genesys_ocg"));
    }

    @Test
    @DisplayName("the price and the rarity codes belong to the base: an overlay never adds a second one")
    void baseOnlyFactsAreIgnored() throws IOException {
        String base = "{\"data\":[{\"id\":1,\"name\":\"A\",\"card_images\":[{\"id\":1}],"
                + "\"card_sets\":[{\"set_rarity_code\":\"(C)\"}],\"card_prices\":[{\"cardmarket_price\":\"1.0\"}]}]}";
        String overlay = "{\"data\":[{\"id\":1,\"name\":\"A\",\"card_images\":[{\"id\":1}],"
                + "\"card_sets\":[{\"set_rarity_code\":\"(R)\"}],\"card_prices\":[{\"cardmarket_price\":\"2.0\"}]}]}";

        SourceCard first = CardInfoOverlay.merge(cards(base), cards(overlay), "genesys").result().cards().get(0);

        assertEquals("1.0", first.facts().get("cardmarket_price"));
        assertEquals("(C)", first.facts().get("rarity_codes"));
        assertFalse(first.facts().containsKey("genesys.cardmarket_price"));
        assertFalse(first.facts().containsKey("genesys.rarity_codes"));
    }

    @Test
    @DisplayName("the merge does not modify the base it was given")
    void baseIsNotModified() throws IOException {
        CardInfoResult base = cards(BASE);
        String overlay = "{\"data\":[{\"id\":1,\"name\":\"A\",\"card_images\":[{\"id\":1}],\"misc_info\":[{\"genesys_points\":3}]}]}";

        CardInfoOverlay.merge(base, cards(overlay), "genesys");

        assertFalse(base.cards().get(0).facts().containsKey("overlay.genesys"));
    }
}
