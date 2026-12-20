package Model.Database.Source;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

/**
 * {@code desktop_database_changes.md} B5 ({@code [S4-93]}): the form of a name used by the fallback join: HTML entities
 * decoded, Latin accents removed, case and punctuation ignored. Marks of other scripts (kana voicing, Hangul) are kept.
 *
 * <p>Partitions. Entities: named, decimal, hexadecimal, unknown, incomplete. Characters: accented Latin, punctuation,
 * spaces, digits, kana with a voicing mark, empty text.</p>
 */
class CardNameNormaliserTest {

    @Test
    @DisplayName("accents, case, punctuation and spaces do not matter")
    void accentsCasePunctuationAndSpaces() {
        assertEquals("renamedcard", CardNameNormaliser.normalise("Rénamed Card!"));
        assertEquals(CardNameNormaliser.normalise("Renamed card"), CardNameNormaliser.normalise("Rénamed Card!"));
    }

    @Test
    @DisplayName("named, decimal and hexadecimal entities are decoded")
    void entitiesAreDecoded() {
        assertEquals("tomjerry", CardNameNormaliser.normalise("Tom &amp; Jerry"));
        assertEquals(CardNameNormaliser.normalise("Tom & Jerry"), CardNameNormaliser.normalise("Tom &amp; Jerry"));
        assertEquals(CardNameNormaliser.normalise("Caf\u00e9"), CardNameNormaliser.normalise("Caf&#233;"));
        assertEquals(CardNameNormaliser.normalise("Caf\u00e9"), CardNameNormaliser.normalise("Caf&#xE9;"));
        assertEquals(CardNameNormaliser.normalise("\"Quoted\""), CardNameNormaliser.normalise("&quot;Quoted&quot;"));
    }

    @Test
    @DisplayName("an unknown or incomplete entity is left as text")
    void unknownEntityIsKept() {
        assertEquals("ampersandx", CardNameNormaliser.normalise("&ampersand x"));
        assertEquals("xnbspy", CardNameNormaliser.normalise("x&nbsp;y"));
    }

    @Test
    @DisplayName("digits are kept")
    void digitsAreKept() {
        assertEquals("blueeyes2", CardNameNormaliser.normalise("Blue-Eyes 2"));
    }

    @Test
    @DisplayName("the voicing mark of a kana is kept, so two different kana stay different")
    void voicingMarkOfKanaIsKept() {
        assertNotEquals(CardNameNormaliser.normalise("\u304b"), CardNameNormaliser.normalise("\u304c"));
    }

    @Test
    @DisplayName("an empty name gives an empty form")
    void emptyName() {
        assertEquals("", CardNameNormaliser.normalise(""));
    }
}
