package Model.Database.Source;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.StringReader;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@code desktop_database_changes.md} B1 to B6, {@code card-database.md} section 4 ({@code [S4-93]}, {@code [S4-100]}):
 * the join of cards to Konami IDs, ported from the phone's tested {@code CardIndexBuilder}.
 *
 * <p>Order of the joins: the {@code konami_id} field of the card file (claimed first, so it always wins); the English
 * name, exact and then normalised (accepted only when exactly one English name has that form), every Konami ID of the
 * name belonging to the card; the print codes of the card ({@code card_sets[].set_code}) for a card still alone. A Konami
 * ID claimed by two cards stays with the first claimant; IDs {@code <= 0} are placeholders and never claimed. What stays
 * unjoined, the IDs that no card reaches and the problems are reported.</p>
 *
 * <p>Partitions. Card: field join; exact name; normalised name; ambiguous or conflicting name; print code only; lonely;
 * placeholder field. Index: ID reached by a card; ID reached by none; placeholder ID.</p>
 */
class CardIndexBuilderTest {

    private static final String CARD_INFO = "{\"data\":[\n"
            + " {\"id\":46986414,\"name\":\"Dark Magician\",\"card_images\":[{\"id\":46986414},{\"id\":46986415}],"
            + "\"misc_info\":[{\"konami_id\":4000}],\"card_sets\":[{\"set_code\":\"LOB-EN005\"}]},\n"
            + " {\"id\":4041,\"name\":\"Tom &amp; Jerry\",\"card_images\":[{\"id\":4041}]},\n"
            + " {\"id\":5000,\"name\":\"Blue-Eyes White Dragon\",\"card_images\":[{\"id\":89631139}]},\n"
            + " {\"id\":6000,\"name\":\"R\u00e9named Card!\",\"card_images\":[{\"id\":6000}]},\n"
            + " {\"id\":7000,\"name\":\"Lonely Card\",\"card_images\":[{\"id\":7000},{\"id\":7001}]},\n"
            + " {\"id\":8000,\"name\":\"Twin\",\"card_images\":[{\"id\":8000}]},\n"
            + " {\"id\":8001,\"name\":\"TWIN\",\"card_images\":[{\"id\":8001}]},\n"
            + " {\"id\":9100,\"name\":\"Only By Print Code\",\"card_images\":[{\"id\":9100}],\"card_sets\":[{\"set_code\":\"NEW-EN001\"}]},\n"
            + " {\"id\":9300,\"name\":\"Brand New Card\",\"card_images\":[{\"id\":9300}],\"misc_info\":[{\"konami_id\":12345}]},\n"
            + " {\"id\":9400,\"name\":\"Twin Tail\",\"card_images\":[{\"id\":9400}],\"misc_info\":[{\"konami_id\":-5}]}\n"
            + "]}";

    private static CardInfoResult cards(String text) throws IOException {
        return CardInfoReader.read(new StringReader(text), false);
    }

    private static Map<String, List<Integer>> english(Object... pairs) {
        Map<String, List<Integer>> names = new LinkedHashMap<>();
        for (int position = 0; position < pairs.length; position += 2) {
            int[] ids = (int[]) pairs[position + 1];
            List<Integer> list = new java.util.ArrayList<>();
            for (int id : ids) {
                list.add(id);
            }
            names.put((String) pairs[position], list);
        }
        return names;
    }

    private static Map<String, List<Integer>> mainNames() {
        return english("Dark Magician", new int[]{4000, 4001}, "Tom & Jerry", new int[]{4041},
                "Blue-Eyes White Dragon", new int[]{89, 90}, "Renamed card", new int[]{6100}, "Twin", new int[]{8100},
                "Unreached", new int[]{7777});
    }

    private static PrintCodeLookup printCodes() {
        Map<String, Integer> table = new HashMap<>();
        table.put("LOB-EN005", 4000);
        table.put("LOB-EN006", 6100);
        table.put("LOB-FR005", 4001);
        table.put("NEW-EN001", 5555);
        return table::get;
    }

    private static BuiltCard card(BuildResult result, String passcode) {
        return result.cards().stream().filter(candidate -> candidate.passcode().equals(passcode)).findFirst().orElseThrow();
    }

    @Test
    @DisplayName("B1: the konami_id field joins the card, and every Konami ID listed for its name belongs to it (B2)")
    void fieldJoinClaimsEveryIdOfTheName() throws IOException {
        BuildResult result = CardIndexBuilder.build(cards(CARD_INFO), mainNames(), printCodes());

        BuiltCard darkMagician = card(result, "46986414");
        assertEquals(JoinKind.KONAMI_FIELD, darkMagician.joinKind());
        assertEquals(List.of(4000, 4001), darkMagician.konamiIds());
        assertEquals("46986414", result.passcodeByKonamiId().get(4001));
    }

    @Test
    @DisplayName("B1: a card joined by its field needs no name entry")
    void fieldJoinWithoutNameEntry() throws IOException {
        BuildResult result = CardIndexBuilder.build(cards(CARD_INFO), mainNames(), printCodes());

        assertEquals(JoinKind.KONAMI_FIELD, card(result, "9300").joinKind());
        assertEquals("9300", result.passcodeByKonamiId().get(12345));
    }

    @Test
    @DisplayName("B1: a placeholder field (<= 0) is ignored, the card stays unjoined when its name is unknown")
    void placeholderFieldIsIgnored() throws IOException {
        BuildResult result = CardIndexBuilder.build(cards(CARD_INFO), mainNames(), printCodes());

        assertEquals(JoinKind.NONE, card(result, "9400").joinKind());
        assertNull(result.passcodeByKonamiId().get(-5));
    }

    @Test
    @DisplayName("exact English name joins the card")
    void exactNameJoin() throws IOException {
        BuildResult result = CardIndexBuilder.build(cards(CARD_INFO), mainNames(), printCodes());

        assertEquals(JoinKind.EXACT_NAME, card(result, "5000").joinKind());
        assertEquals(List.of(89, 90), card(result, "5000").konamiIds());
    }

    @Test
    @DisplayName("B5: an HTML entity, an accent, case and punctuation are normalised for the fallback join")
    void normalisedNameJoin() throws IOException {
        BuildResult result = CardIndexBuilder.build(cards(CARD_INFO), mainNames(), printCodes());

        assertEquals(JoinKind.NORMALIZED_NAME, card(result, "4041").joinKind());
        assertEquals(JoinKind.NORMALIZED_NAME, card(result, "6000").joinKind());
        assertEquals("6000", result.passcodeByKonamiId().get(6100));
    }

    @Test
    @DisplayName("B5: a normalised form shared by two English names is never guessed")
    void ambiguousNormalisedFormIsNotGuessed() throws IOException {
        String file = "{\"data\":[{\"id\":1,\"name\":\"DARK-MAGICIAN\",\"card_images\":[{\"id\":1}]}]}";
        Map<String, List<Integer>> names = english("Dark Magician", new int[]{10}, "Dark  Magician!", new int[]{11});

        BuildResult result = CardIndexBuilder.build(cards(file), names, null);

        assertEquals(JoinKind.NONE, card(result, "1").joinKind());
    }

    @Test
    @DisplayName("a second card that wants a Konami ID already claimed is refused and the conflict is reported")
    void conflictKeepsTheFirstClaimant() throws IOException {
        BuildResult result = CardIndexBuilder.build(cards(CARD_INFO), mainNames(), printCodes());

        assertEquals(JoinKind.EXACT_NAME, card(result, "8000").joinKind());
        assertEquals(JoinKind.NONE, card(result, "8001").joinKind());
        assertEquals(1, result.report().konamiIdConflicts());
        assertTrue(result.report().conflictDetails().get(0).contains("8100"));
    }

    @Test
    @DisplayName("a card joined by its field keeps its ID against a card that shares the name, whatever the file order")
    void fieldClaimWinsWhateverTheOrder() throws IOException {
        String file = "{\"data\":[{\"id\":2,\"name\":\"Same\",\"card_images\":[{\"id\":2}]},"
                + "{\"id\":1,\"name\":\"Same\",\"card_images\":[{\"id\":1}],\"misc_info\":[{\"konami_id\":10}]}]}";

        BuildResult result = CardIndexBuilder.build(cards(file), english("Same", new int[]{10}), null);

        assertEquals("1", result.passcodeByKonamiId().get(10));
        assertEquals(JoinKind.KONAMI_FIELD, card(result, "1").joinKind());
        assertEquals(JoinKind.NONE, card(result, "2").joinKind());
    }

    @Test
    @DisplayName("B4: a card still alone is joined through the Konami ID of one of its print codes")
    void printCodeJoin() throws IOException {
        BuildResult result = CardIndexBuilder.build(cards(CARD_INFO), mainNames(), printCodes());

        assertEquals(JoinKind.PRINT_CODE, card(result, "9100").joinKind());
        assertEquals("9100", result.passcodeByKonamiId().get(5555));
        assertEquals(1, result.report().printCodeJoins());
    }

    @Test
    @DisplayName("B4: the print code table is not asked at all when every card is already joined")
    void printCodeTableIsLazy() throws IOException {
        String file = "{\"data\":[{\"id\":1,\"name\":\"Alpha\",\"card_images\":[{\"id\":1}],\"misc_info\":[{\"konami_id\":10}]}]}";
        AtomicInteger asked = new AtomicInteger();

        CardIndexBuilder.build(cards(file), english(), printCode -> {
            asked.incrementAndGet();
            return null;
        });

        assertEquals(0, asked.get());
    }

    @Test
    @DisplayName("B4: a print code that no card owns yet gives nothing when its Konami ID is already claimed")
    void printCodeJoinRespectsClaims() throws IOException {
        String file = "{\"data\":[{\"id\":1,\"name\":\"Alpha\",\"card_images\":[{\"id\":1}],\"misc_info\":[{\"konami_id\":10}]},"
                + "{\"id\":2,\"name\":\"Beta\",\"card_images\":[{\"id\":2}],\"card_sets\":[{\"set_code\":\"AAA-EN001\"}]}]}";

        BuildResult result = CardIndexBuilder.build(cards(file), english(), printCode -> 10);

        assertEquals(JoinKind.NONE, card(result, "2").joinKind());
        assertEquals("1", result.passcodeByKonamiId().get(10));
    }

    @Test
    @DisplayName("B6: what stays unjoined is listed, with the counts of every kind of join")
    void report() throws IOException {
        BuildResult result = CardIndexBuilder.build(cards(CARD_INFO), mainNames(), printCodes());
        BuildReport report = result.report();

        assertEquals(10, report.cardCount());
        assertEquals(List.of("7000", "8001", "9400"), report.unjoinedPasscodes());
        assertEquals(2, report.fieldJoins());
        assertEquals(2, report.exactJoins());
        assertEquals(2, report.normalizedJoins());
        assertEquals(1, report.printCodeJoins());
        assertEquals(0, report.placeholderKonamiIds());
    }

    @Test
    @DisplayName("B3: the Konami IDs of the English index that no card reaches are listed for the network")
    void unreachedKonamiIds() throws IOException {
        BuildResult result = CardIndexBuilder.build(cards(CARD_INFO), mainNames(), printCodes());

        assertEquals(List.of(7777), result.report().unreachedKonamiIds());
    }

    @Test
    @DisplayName("B3: without a print code table every unreached card ID stays listed")
    void withoutPrintCodes() throws IOException {
        BuildResult result = CardIndexBuilder.build(cards(CARD_INFO), mainNames(), null);

        assertEquals(JoinKind.NONE, card(result, "9100").joinKind());
        assertEquals(4, result.report().unjoinedPasscodes().size());
    }

    @Test
    @DisplayName("a field that is not among the IDs of the card's name is reported, the field wins, placeholders are counted")
    void fieldNameDisagreementAndPlaceholders() throws IOException {
        String file = "{\"data\":[{\"id\":1,\"name\":\"Foo\",\"card_images\":[{\"id\":1}],\"misc_info\":[{\"konami_id\":10}]},"
                + "{\"id\":2,\"name\":\"Bar\",\"card_images\":[{\"id\":2}]}]}";
        Map<String, List<Integer>> names = english("Foo", new int[]{11}, "Bar", new int[]{11, -3});

        BuildResult result = CardIndexBuilder.build(cards(file), names, null);

        assertEquals(1, result.report().fieldNameDisagreements().size());
        assertEquals("1", result.passcodeByKonamiId().get(10));
        assertEquals("1", result.passcodeByKonamiId().get(11));
        assertNull(result.passcodeByKonamiId().get(-3));
        assertEquals(1, result.report().konamiIdConflicts());
        assertEquals(1, result.report().placeholderKonamiIds());
        assertEquals(JoinKind.NONE, card(result, "2").joinKind());
    }

    @Test
    @DisplayName("a pass code that appears twice in the file is one card")
    void duplicatedPassCodeIsOneCard() throws IOException {
        String file = "{\"data\":[{\"id\":1,\"name\":\"A\",\"card_images\":[{\"id\":1}]},{\"id\":1,\"name\":\"A\",\"card_images\":[{\"id\":1}]}]}";

        assertEquals(1, CardIndexBuilder.build(cards(file), english(), null).cards().size());
    }

    @Test
    @DisplayName("source problems of the card file are carried to the report")
    void skippedSourceCardsAreCarried() throws IOException {
        String file = "{\"data\":[{\"name\":\"No id\",\"card_images\":[{\"id\":1}]},{\"id\":2,\"name\":\"B\",\"card_images\":[{\"id\":2}]}]}";

        assertEquals(1, CardIndexBuilder.build(cards(file), english(), null).report().skippedSourceCards().size());
    }
}
