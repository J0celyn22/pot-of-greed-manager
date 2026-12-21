package Model.CardsLists;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@code desktop_database_changes.md} D3 and {@code card-database.md} section 6: the check that the real database suite runs
 * on every real card, tested here on hand-made cards.
 *
 * <p>Partitions. Card: complete, no code at all, the text {@code null} as code, second artwork. Pass code: eight digits,
 * nine digits, empty, absent.</p>
 */
class CompactKeyCheckTest {

    private static Card card(String imagePath, String passCode, String konamiId, String artNumber) {
        Card card = new Card();
        card.setImagePath(imagePath);
        card.setPassCode(passCode);
        card.setKonamiId(konamiId);
        card.setArtNumber(artNumber);
        return card;
    }

    @Test
    @DisplayName("a card with an image path and a pass code is kept, with its pass code first in the line")
    void completeCardHasNoProblem() {
        assertEquals(List.of(), CompactKeyCheck.problemsOf(List.of(card("55144522", "55144522", "4844", "1"))));
    }

    @Test
    @DisplayName("the second artwork of a card still starts its line with the main pass code")
    void secondArtworkKeepsTheMainPassCode() {
        assertEquals(List.of(), CompactKeyCheck.problemsOf(List.of(card("6983840", "6983839", "7523", "2"))));
    }

    @Test
    @DisplayName("a card with no image path, no pass code and no Konami ID is reported as dropped")
    void cardWithoutAnyCodeIsReported() {
        List<String> problems = CompactKeyCheck.problemsOf(List.of(card(null, null, null, "1")));

        assertEquals(1, problems.size());
        assertTrue(problems.get(0).contains("no compact key"));
    }

    @Test
    @DisplayName("a card whose pass code is the text null is reported (the 20xnull finding)")
    void textNullIsReported() {
        List<String> problems = CompactKeyCheck.problemsOf(List.of(card("null", "null", null, "1")));

        assertFalse(problems.isEmpty());
        assertTrue(problems.stream().allMatch(problem -> problem.contains("null")));
    }

    @Test
    @DisplayName("a real pass code is one to eight digits; longer identifiers, empty and absent codes are not real")
    void realPassCodes() {
        assertTrue(CompactKeyCheck.isRealPassCode("55144522"));
        assertTrue(CompactKeyCheck.isRealPassCode("4007"));
        assertFalse(CompactKeyCheck.isRealPassCode("101304014"));
        assertFalse(CompactKeyCheck.isRealPassCode(""));
        assertFalse(CompactKeyCheck.isRealPassCode(null));
        assertFalse(CompactKeyCheck.isRealPassCode("LOB-EN001"));
    }
}
