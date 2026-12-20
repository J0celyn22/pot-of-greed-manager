package Model.Database.Store;

import Model.Database.Source.*;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@code card-database.md} section 5 and the phone's {@code CardIndexBuilder} naming rule: a card takes, in each
 * language, the name of the first of its Konami IDs that the language's index knows; English falls back to the name of the
 * card file. The print code table finds the set code by the longest match.
 */
class LanguageNamesAndPrintCodeTableTest {

    private static SourceCard card(String passcode, String name) {
        return new SourceCard(passcode, name, List.of(passcode), List.of(), List.of(), null, List.of(), Map.of());
    }

    private static BuildResult built(BuiltCard... cards) {
        return new BuildResult(List.of(cards), Map.of(),
                new BuildReport(cards.length, 0, 0, 0, 0, List.of(), List.of(), 0, List.of(), List.of(), 0, List.of()));
    }

    @Test
    @DisplayName("names: the first Konami ID that the language knows gives the name; English falls back to the card file")
    void names_followTheFirstKnownKonamiId() {
        BuildResult result = built(new BuiltCard("1", List.of(10, 11), JoinKind.EXACT_NAME),
                new BuiltCard("2", List.of(), JoinKind.NONE));
        List<SourceCard> cards = List.of(card("1", "Card One"), card("2", "Lonely"));
        Map<String, Map<String, String>> names = LanguageNames.assign(result, cards, Map.of(
                "en", Map.of("Card One", List.of(10, 11)),
                "fr", Map.of("Carte Deux", List.of(11), "Carte Un", List.of(10))), List.of("en", "fr", "ja"));
        assertEquals("Carte Un", names.get("1").get("fr"));
        assertEquals("Card One", names.get("1").get("en"));
        assertFalse(names.get("1").containsKey("ja"), "a language without an index gives no name");
        assertEquals(Map.of("en", "Lonely"), names.get("2"), "an unjoined card keeps its English name only");
    }

    @Test
    @DisplayName("print codes: the longest set code that starts the code wins, case ignored; unknown sets give null")
    void printCodeTable_splitsByTheLongestSetCode() {
        PrintCodeTable table = new PrintCodeTable();
        table.addSet("LOB-EN", Map.of("005", 4000));
        table.addSet("LOB-ENX", Map.of("005", 4999));
        assertEquals(4000, table.konamiIdFor("LOB-EN005"));
        assertEquals(4999, table.konamiIdFor("lob-enx005"));
        assertNull(table.konamiIdFor("ZZZ-EN005"));
        assertNull(table.konamiIdFor("LOB-EN"), "a code with no suffix is not a print code");
        assertEquals(2, table.setCount());
        assertEquals(2, table.printCodeCount());
    }
}
