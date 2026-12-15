package Model.CardsLists;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Round-trip tests of the three {@link CardElement} line serialisers
 * ({@code toCollectionString}, {@code toString}, {@code toThemeCollectionString}).
 *
 * <p>Spec basis: {@code my-collection.md} "File format" (card line
 * {@code <code>[,<flags>][|<condition>|<rarity>|<tags>]}) and
 * {@code decks-and-collections.md} "Files and formats" (collection card line). The rule that an
 * unrecognised card keeps its code through load, save and reload is the owner's decision of
 * 06/12/2026 ({@code [S4-64]} {@code [CONFIRM]} until written into the spec).</p>
 *
 * <p>Identifiers are non-numeric stubs ("TESTCARD1") so no test depends on the card database
 * or the network: {@code CardFactory} returns a passcode-only stub for them.</p>
 *
 * <p>Partitions. Identifier: passcode stub / print code only / passcode and print code /
 * neither (raw code only) / nothing at all. Flags: none, O, D, +, *N, and combinations.
 * Quality section: none, condition only, rarity only, tags only, all three.
 * Serialiser: the three methods. The quality section is not pinned for {@code toString}
 * (OuicheListDetailed.txt), which no spec statement covers.</p>
 */
class CardElementRoundTripTest {

    private static final String UNKNOWN_CODE = "TESTCARD1";

    // ── Identifier partitions ───────────────────────────────────────────────

    /**
     * The serialisers write the quality section as {@code |<condition>|<rarity>[|<tags>]}; the
     * tags segment is only written when tags exist and an empty trailing rarity is kept.
     */
    private static String normaliseQualitySection(String line) {
        if (!line.contains("|")) {
            return line;
        }
        String[] parts = line.split("\\|", -1);
        StringBuilder result = new StringBuilder(parts[0]);
        result.append('|').append(parts.length > 1 ? parts[1] : "");
        result.append('|').append(parts.length > 2 ? parts[2] : "");
        if (parts.length > 3 && !parts[3].isEmpty()) {
            result.append('|').append(parts[3]);
        }
        return result.toString();
    }

    @Test
    @DisplayName("Identifier: passcode stub survives every serialiser")
    void passcodeStub_survivesEverySerialiser() throws Exception {
        CardElement element = new CardElement(UNKNOWN_CODE);

        assertEquals(UNKNOWN_CODE, element.toCollectionString());
        assertEquals(UNKNOWN_CODE, element.toString());
        assertEquals(UNKNOWN_CODE, element.toThemeCollectionString());
    }

    @Test
    @DisplayName("Identifier: print code only is written by every serialiser")
    void printCodeOnly_isWritten() {
        Card card = new Card();
        card.setPrintCode("TEST-EN001");
        CardElement element = new CardElement(card);

        assertEquals("TEST-EN001", element.toCollectionString());
        assertEquals("TEST-EN001", element.toString());
        assertEquals("TEST-EN001", element.toThemeCollectionString());
    }

    @Test
    @DisplayName("Identifier: both codes - collection file prefers the print code, the others the passcode")
    void bothCodes_followEachSerialiserPriority() {
        Card card = new Card();
        card.setPassCode("11111111");
        card.setPrintCode("TEST-EN002");
        CardElement element = new CardElement(card);

        assertEquals("TEST-EN002", element.toCollectionString());
        assertEquals("11111111", element.toString());
        assertEquals("11111111", element.toThemeCollectionString());
    }

    @Test
    @DisplayName("Identifier: card with no code but a raw code keeps the raw code [S4-64]")
    void rawCodeOnly_isWrittenByEverySerialiser() {
        CardElement element = new CardElement(new Card());
        element.setRawCode("RAWONLY1");

        assertEquals("RAWONLY1", element.toCollectionString());
        assertEquals("RAWONLY1", element.toString());
        assertEquals("RAWONLY1", element.toThemeCollectionString());
    }

    // ── Flags: line -> element -> line, per serialiser that carries the flag ─

    @Test
    @DisplayName("Identifier: nothing at all is written as an empty string, never as the text null")
    void noCodeAtAll_isEmptyNeverNull() {
        CardElement element = new CardElement(new Card());

        assertEquals("", element.toCollectionString());
        assertEquals("", element.toString());
        assertEquals("", element.toThemeCollectionString());
    }

    @ParameterizedTest(name = "collection line [{0}] is rewritten unchanged")
    @ValueSource(strings = {
            "TESTCARD1", "TESTCARD1,O", "TESTCARD1,D", "TESTCARD1,+", "TESTCARD1,*2",
            "TESTCARD1,*2O", "TESTCARD1,OD", "TESTCARD1,OD+", "TESTCARD1,*3OD+",
            "TESTCARD1|NM||", "TESTCARD1||R|", "TESTCARD1|||tagA;tagB",
            "TESTCARD1,O|EX|SR|tagA", "TESTCARD1,*2O|NM|UR|tagA;tagB"
    })
    @DisplayName("my-collection.md File format: collection card line round trip")
    void collectionLine_roundTrips(String line) throws Exception {
        String expected = normaliseQualitySection(line);

        assertEquals(expected, new CardElement(line).toCollectionString());
    }

    @ParameterizedTest(name = "OuicheList line [{0}] is rewritten unchanged")
    @ValueSource(strings = {
            "TESTCARD1", "TESTCARD1,O", "TESTCARD1,D", "TESTCARD1,+", "TESTCARD1,*2",
            "TESTCARD1,*2O", "TESTCARD1,OD", "TESTCARD1,OD+", "TESTCARD1,*3OD+"
    })
    @DisplayName("OuicheListDetailed.txt card line: flags round trip through toString")
    void ouicheListLine_roundTrips(String line) throws Exception {
        assertEquals(line, new CardElement(line).toString());
    }

    @ParameterizedTest(name = "collection (.ytc) line [{0}] is rewritten unchanged")
    @ValueSource(strings = {
            "TESTCARD1", "TESTCARD1,*2", "TESTCARD1|NM||", "TESTCARD1||R|", "TESTCARD1|||tagA",
            "TESTCARD1,*2|NM|R|tagA;tagB"
    })
    @DisplayName("decks-and-collections.md Files and formats: .ytc card line round trip")
    void themeCollectionLine_roundTrips(String line) throws Exception {
        String expected = normaliseQualitySection(line);

        assertEquals(expected, new CardElement(line).toThemeCollectionString());
    }

    @Test
    @DisplayName("Quality section: condition, rarity and tags are parsed into the element")
    void qualitySection_isParsed() throws Exception {
        CardElement element = new CardElement("TESTCARD1,O|NM|SR|tagA;tagB");

        assertEquals(CardCondition.NEAR_MINT, element.getCondition());
        assertEquals(CardRarity.SUPER_RARE, element.getRarity());
        assertEquals(List.of("tagA", "tagB"), element.getCustomTags());
    }

    @Test
    @DisplayName("Literal text null is never produced from a missing code")
    void missingCode_neverProducesNullText() {
        Card card = new Card();
        card.setPrintCode("TEST-EN003");
        CardElement element = new CardElement(card);

        assertNotEquals("null", element.toString());
        assertNotNull(element.toCollectionString());
        assertNotEquals("null", element.toThemeCollectionString());
    }
}
