package Model.CardsLists;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * Blank lines and whitespace-only lines must never become cards, in any file the app reads.
 *
 * <p>Owner decision (06/12/2026, {@code [S4-71]} {@code [CONFIRM]} until written into the spec):
 * empty lines should not cause issues. Background: the 38 wanted cards of the first mobile export
 * have no code, no print code, no Konami ID and no image, which is what the card of an empty line
 * looks like; {@code OuicheListIO.importOuicheList} created a card for every blank line.</p>
 *
 * <p>Partitions. File: OuicheListDetailed.txt, Collection (.ytc) cards, Collection "Not to add",
 * My Collection, Deck (.ydk). Blank line: empty, spaces only, tab only. Position: before the first
 * card, between two cards, after the last card, between sections.</p>
 */
class BlankLineHandlingTest {

    private static final String[] BLANKS = {"", "   ", "\t"};
    @TempDir
    Path folder;

    @BeforeEach
    void reset() {
        OuicheListTestSupport.resetAll();
    }

    @AfterEach
    void cleanUp() {
        OuicheListTestSupport.resetAll();
    }

    // ── OuicheListDetailed.txt ──────────────────────────────────────────────────────

    @Test
    @DisplayName("OuicheListDetailed.txt import: blank lines in a deck block and a collection block create no card")
    void ouicheListImport_blankLines_createNoCard() throws Exception {
        for (String blank : BLANKS) {
            Path file = folder.resolve("OuicheListDetailed.txt");
            Files.write(file, List.of(
                    "===Coll========", blank, "---DeckA------------", "TESTCARD1", blank, "TESTCARD2", blank,
                    "---Collection----------", blank, "TESTCARD3", blank,
                    "===Decks===============", "---Standalone-------", blank, "TESTCARD4", blank));

            OuicheListIO.importOuicheList(file.toString());

            int cards = 0;
            for (ThemeCollection collection : OuicheList.getDetailedOuicheList().getCollections()) {
                for (List<Deck> group : collection.getLinkedDecks()) {
                    for (Deck deck : group) {
                        for (CardElement element : deck.toList()) {
                            assertNotNull(element.getCard().getPassCode(), "no empty card (blank=[" + blank + "])");
                            cards++;
                        }
                    }
                }
                for (CardElement element : collection.getCardsList()) {
                    assertNotNull(element.getCard().getPassCode(), "no empty card (blank=[" + blank + "])");
                    cards++;
                }
            }
            for (Deck standalone : OuicheList.getDetailedOuicheList().getDecks()) {
                for (CardElement element : standalone.toList()) {
                    assertNotNull(element.getCard().getPassCode(), "no empty card in a standalone deck (blank=[" + blank + "])");
                    cards++;
                }
            }
            assertEquals(4, cards, "TESTCARD1 to TESTCARD3 plus the standalone deck's card, blank=[" + blank + "]");
        }
    }

    // ── Collection (.ytc) ───────────────────────────────────────────────────

    @Test
    @DisplayName("Collection file: blank lines among the cards and in 'Not to add' create no card")
    void themeCollectionLoad_blankLines_createNoCard() throws Exception {
        for (String blank : BLANKS) {
            Path file = folder.resolve("Blank.ytc");
            Files.write(file, List.of(blank, "TESTCARD1", blank, "TESTCARD2", blank, "#Not to add", blank,
                    "TESTCARD3", blank));

            ThemeCollection loaded = new ThemeCollection(file.toString());

            assertEquals(2, loaded.getCardsList().size(), "cards, blank=[" + blank + "]");
            assertEquals(1, loaded.getExceptionsToNotAdd().size(), "not to add, blank=[" + blank + "]");
        }
    }

    // ── My Collection ───────────────────────────────────────────────────────

    @Test
    @DisplayName("My Collection file: blank lines between cards, categories and boxes create no card")
    void ownedCollectionLoad_blankLines_createNoCard() throws Exception {
        for (String blank : BLANKS) {
            Path file = folder.resolve("MyCollection.txt");
            Files.write(file, List.of(blank, "=====Box1=====", blank, "---Cat---", blank, "TESTCARD1", blank,
                    "TESTCARD2", blank, "=====Box2=====", blank, "TESTCARD3", blank));

            OwnedCardsCollection loaded = new OwnedCardsCollection(file.toString());

            assertEquals(3, loaded.getCardCount(), "blank=[" + blank + "]");
            for (CardElement element : loaded.toList()) {
                assertNotNull(element.getCard().getPassCode());
            }
        }
    }

    // ── Deck (.ydk) ─────────────────────────────────────────────────────────

    @Test
    @DisplayName("Deck file: blank lines in every section create no card, trailing lines are kept")
    void deckLoad_blankLines_createNoCard() throws Exception {
        for (String blank : BLANKS) {
            Path file = folder.resolve("Blank.ydk");
            Files.write(file, List.of("#created by MDPro4", "#main", blank, "TESTCARD1", blank, "#extra",
                    "TESTCARD2", blank, "!side", blank, "TESTCARD3", "#appearance 1 0 1 1 0 0", "#pickup"));

            Deck loaded = new Deck(file.toString());

            assertEquals(1, loaded.getMainDeck().size(), "main, blank=[" + blank + "]");
            assertEquals(1, loaded.getExtraDeck().size(), "extra, blank=[" + blank + "]");
            assertEquals(1, loaded.getSideDeck().size(), "side, blank=[" + blank + "]");
        }
    }
}
