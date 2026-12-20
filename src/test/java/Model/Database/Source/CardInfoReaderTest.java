package Model.Database.Source;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.StringReader;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@code desktop_database_changes.md} B1, B8 and B9, {@code card-database.md} sections 4 and 5 ({@code [S4-93]},
 * {@code [S4-99]}): the card file is read as a stream; each card gives its main pass code, its image ids in file order
 * (artwork N is {@code card_images[N - 1]}), its distinct set codes, its {@code misc_info.konami_id} and every scalar fact
 * ({@code banlist_info.*}, {@code misc_info.*}, arrays joined by {@code |}); the daily counters are dropped; the rarity
 * codes and the Cardmarket price are kept under {@code rarity_codes} and {@code cardmarket_price}.
 *
 * <p>Partitions. Card: complete; no id; no name; no image; several artworks; duplicated set codes; with and without
 * {@code misc_info}; with and without prices. File: complete, truncated, no {@code data} array, unknown top-level keys.</p>
 */
class CardInfoReaderTest {

    private static final String CARD_INFO = "{\"extra\":{\"a\":[1,2,{\"b\":null}]},\"data\":[\n"
            + " {\"id\":46986414,\"name\":\"Dark Magician\",\"type\":\"Normal Monster\",\"race\":\"Spellcaster\",\"atk\":2500,"
            + "\"typeline\":[\"Spellcaster\",\"Normal\"],\"banlist_info\":{\"ban_tcg\":\"Limited\"},"
            + "\"misc_info\":[{\"views\":99,\"konami_id\":4000,\"tcg_date\":\"2002-03-08\",\"genesys_points\":3,"
            + "\"formats\":[\"TCG\",\"OCG\"],\"beta_name\":\"DM\"}],\"desc\":\"x \\\"quoted\\\" \\u00e9\","
            + "\"card_images\":[{\"id\":46986414,\"image_url\":\"u1\"},{\"id\":46986415,\"image_url\":\"u2\"},"
            + "{\"id\":46986416,\"image_url\":\"u3\"}],"
            + "\"card_sets\":[{\"set_name\":\"s\",\"set_code\":\"LOB-EN005\",\"set_rarity_code\":\"(UR)\"},"
            + "{\"set_code\":\"SDY-006\",\"set_rarity_code\":\"(C)\"},{\"set_code\":\"LOB-EN005\",\"set_rarity_code\":\"(UR)\"}],"
            + "\"card_prices\":[{\"cardmarket_price\":\"0.35\",\"tcgplayer_price\":\"1\"}]},\n"
            + " {\"id\":4041,\"name\":\"Tom &amp; Jerry\",\"card_images\":[{\"id\":4041}]},\n"
            + " {\"id\":5000,\"name\":\"Blue-Eyes White Dragon\",\"card_images\":[{\"id\":89631139}]},\n"
            + " {\"id\":9300,\"name\":\"Brand New Card\",\"card_images\":[{\"id\":9300}],\"misc_info\":[{\"konami_id\":12345}]},\n"
            + " {\"id\":9500,\"name\":\"Priced Without Value\",\"card_images\":[{\"id\":9500}],\"card_prices\":[{\"tcgplayer_price\":\"1\"}]},\n"
            + " {\"name\":\"No id\",\"card_images\":[{\"id\":1}]},\n"
            + " {\"id\":9999,\"name\":\"No image\",\"card_images\":[]}\n"
            + "]}";

    private static CardInfoResult read(String text) throws IOException {
        return CardInfoReader.read(new StringReader(text), true);
    }

    @Test
    @DisplayName("B9: cards without id or image are skipped and reported, the others are read")
    void readsCardsAndReportsSkipped() throws IOException {
        CardInfoResult result = read(CARD_INFO);

        assertEquals(5, result.cards().size());
        assertEquals(2, result.skipped().size());
    }

    @Test
    @DisplayName("artwork N is the N-th image id of the file, whatever the pass code is")
    void imageIdsKeepFileOrder() throws IOException {
        CardInfoResult result = read(CARD_INFO);

        assertEquals(List.of("46986414", "46986415", "46986416"), result.cards().get(0).imageIds());
        assertEquals(List.of("u1", "u2", "u3"), result.cards().get(0).imageUrls());
        assertEquals(List.of("89631139"), result.cards().get(2).imageIds());
    }

    @Test
    @DisplayName("set codes are distinct and keep their first-seen order")
    void setCodesAreDistinct() throws IOException {
        assertEquals(List.of("LOB-EN005", "SDY-006"), read(CARD_INFO).cards().get(0).setCodes());
    }

    @Test
    @DisplayName("B8: scalar facts, array facts joined by a bar, banlist and misc facts with their prefix, daily counters dropped")
    void readsFacts() throws IOException {
        Map<String, String> facts = read(CARD_INFO).cards().get(0).facts();

        assertEquals("Normal Monster", facts.get("type"));
        assertEquals("Spellcaster", facts.get("race"));
        assertEquals("2500", facts.get("atk"));
        assertEquals("Spellcaster|Normal", facts.get("typeline"));
        assertEquals("x \"quoted\" \u00e9", facts.get("desc"));
        assertEquals("Limited", facts.get("banlist_info.ban_tcg"));
        assertEquals("2002-03-08", facts.get("misc_info.tcg_date"));
        assertEquals("3", facts.get("misc_info.genesys_points"));
        assertEquals("TCG|OCG", facts.get("misc_info.formats"));
        assertEquals("DM", facts.get("misc_info.beta_name"));
        assertFalse(facts.containsKey("misc_info.views"));
        assertFalse(facts.containsKey("id"));
        assertFalse(facts.containsKey("card_images"));
    }

    @Test
    @DisplayName("[S4-99]: the rarity codes and the Cardmarket price are facts of their own, the other prices are not")
    void readsRarityCodesAndPrice() throws IOException {
        CardInfoResult result = read(CARD_INFO);
        SourceCard first = result.cards().get(0);

        assertEquals(List.of("(UR)", "(C)"), first.rarityCodes());
        assertEquals("(UR)|(C)", first.facts().get("rarity_codes"));
        assertEquals("0.35", first.facts().get("cardmarket_price"));
        assertFalse(first.facts().containsKey("tcgplayer_price"));
        assertNull(result.cards().get(1).facts().get("cardmarket_price"));
        assertFalse(result.cards().get(1).facts().containsKey("rarity_codes"));
    }

    @Test
    @DisplayName("a price list without a Cardmarket value gives 0.0, as the card list did before")
    void priceListWithoutValueGivesZero() throws IOException {
        assertEquals("0.0", read(CARD_INFO).cards().get(4).facts().get("cardmarket_price"));
    }

    @Test
    @DisplayName("B1: misc_info.konami_id is read; a card without it has none")
    void readsKonamiId() throws IOException {
        CardInfoResult result = read(CARD_INFO);

        assertEquals(4000, result.cards().get(0).konamiId());
        assertEquals(12345, result.cards().get(3).konamiId());
        assertNull(result.cards().get(1).konamiId());
    }

    @Test
    @DisplayName("facts can be switched off and the Konami ID is still read")
    void factsCanBeSwitchedOff() throws IOException {
        CardInfoResult result = CardInfoReader.read(new StringReader(CARD_INFO), false);
        SourceCard first = result.cards().get(0);

        assertEquals(4000, first.konamiId());
        assertEquals(1, first.facts().size());
        assertEquals(List.of("(UR)", "(C)"), first.rarityCodes());
    }

    @Test
    @DisplayName("a pass code written with leading zeros is stored without them")
    void passCodeLeadingZerosAreDropped() throws IOException {
        CardInfoResult result = read("{\"data\":[{\"id\":\"0046986414\",\"name\":\"A\",\"card_images\":[{\"id\":1}]}]}");

        assertEquals("46986414", result.cards().get(0).passcode());
    }

    @Test
    @DisplayName("B9: 30,000 cards are streamed")
    void streamsManyCards() throws IOException {
        StringBuilder text = new StringBuilder("{\"data\":[");
        for (int position = 0; position < 30_000; position++) {
            if (position > 0) {
                text.append(',');
            }
            text.append("{\"id\":").append(position + 1).append(",\"name\":\"Card ").append(position)
                    .append("\",\"card_images\":[{\"id\":").append(position + 1).append("}]}");
        }
        text.append("]}");

        assertEquals(30_000, read(text.toString()).cards().size());
    }

    @Test
    @DisplayName("B9: a truncated file is refused, not read as a shorter file")
    void truncatedFileIsRefused() {
        String truncated = CARD_INFO.substring(0, CARD_INFO.length() - 5);

        assertThrows(JsonFormatException.class, () -> read(truncated));
    }

    @Test
    @DisplayName("a file without a data array, or with text after the document, is refused")
    void fileWithoutDataIsRefused() {
        assertThrows(JsonFormatException.class, () -> read("{\"x\":1}"));
        assertThrows(JsonFormatException.class, () -> read("{\"data\":[]} trailing"));
    }

    @Test
    @DisplayName("an HTML answer is refused")
    void htmlAnswerIsRefused() {
        assertThrows(JsonFormatException.class, () -> read("<html><body>Too many requests</body></html>"));
    }
}
