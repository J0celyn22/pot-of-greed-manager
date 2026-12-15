package Model.CardsLists;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.slf4j.LoggerFactory;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Save tests for Deck files ({@code .ydk}) and for {@code OuicheListDetailed.txt}
 * ({@code OuicheListIO.ouicheListSave}).
 *
 * <p>Spec basis: {@code decks-and-collections.md} "Deck file (.ydk)" (sections #main, #extra,
 * !side, then one code per line) and {@code ouichelist.md} "Persistence". The rule that a card
 * which is not recognised keeps its code, and that no line is ever the text {@code null}, is the
 * owner's decision of 06/12/2026 ({@code [S4-64]} {@code [CONFIRM]} until written into the spec).
 * The spec says .ydk holds pass codes; for a card that has only a print code, writing that print
 * code is the proposed behaviour, to be confirmed.</p>
 *
 * <p>Partitions. Deck card: passcode / print code only / raw code only / no code. Deck section:
 * main / extra / side. OuicheList section: collection card list / linked deck / standalone deck.
 * Card in the standalone Decks section: with a code / without any code.</p>
 */
class DeckAndOuicheListSaveTest {

    @TempDir
    Path folder;

    private static Card cardWithPassCode(String passCode) {
        Card card = new Card();
        card.setPassCode(passCode);
        return card;
    }

    private static Card cardWithPrintCode(String printCode) {
        Card card = new Card();
        card.setPrintCode(printCode);
        return card;
    }

    @BeforeEach
    void resetOuicheList() {
        OuicheListTestSupport.resetAll();
    }

    @AfterEach
    void cleanOuicheList() {
        OuicheListTestSupport.resetAll();
    }

    private List<String> saveDeckLines(Deck deck) throws Exception {
        deck.saveDeck(folder.toString());
        return Files.readAllLines(folder.resolve(deck.getName() + ".ydk"));
    }

    @Test
    @DisplayName("Deck: passcode cards are written in #main, #extra and !side")
    void deckSave_passcodes_perSection() throws Exception {
        Deck deck = new Deck();
        deck.setName("DeckPass");
        deck.AddCardMain(cardWithPassCode("TESTCARD1"));
        deck.AddCardExtra(cardWithPassCode("TESTCARD2"));
        deck.AddCardSide(cardWithPassCode("TESTCARD3"));

        assertEquals(List.of("#created with PotOfGreedManager", "#main", "TESTCARD1",
                "#extra", "TESTCARD2", "!side", "TESTCARD3"), saveDeckLines(deck));
    }

    @Test
    @DisplayName("Deck: a card with only a print code keeps it, never written as null [S4-64]")
    void deckSave_printCodeOnly_isNotNull() throws Exception {
        Deck deck = new Deck();
        deck.setName("DeckPrint");
        deck.AddCardMain(cardWithPrintCode("TEST-EN001"));

        List<String> lines = saveDeckLines(deck);

        assertFalse(lines.contains("null"), "a code-less pass code must not be written as the text null");
        assertTrue(lines.contains("TEST-EN001"), "the print code must be kept");
    }

    @Test
    @DisplayName("Deck: a card with only a raw code keeps it [S4-64]")
    void deckSave_rawCodeOnly_isKept() throws Exception {
        Deck deck = new Deck();
        deck.setName("DeckRaw");
        CardElement element = new CardElement(new Card());
        element.setRawCode("RAWONLY1");
        deck.getMainDeck().add(element);

        assertTrue(saveDeckLines(deck).contains("RAWONLY1"));
    }

    @Test
    @DisplayName("OuicheListDetailed.txt: collection cards and linked-deck cards with unknown codes are written")
    void ouicheListSave_collectionAndLinkedDeck_unknownCodes() throws Exception {
        ThemeCollection collection = new ThemeCollection();
        collection.setName("Coll");
        collection.getCardsList().add(new CardElement(cardWithPassCode("TESTCARD1")));
        Deck linked = new Deck();
        linked.setName("Linked");
        linked.AddCardMain(cardWithPassCode("TESTCARD2"));
        collection.addDeck(linked);
        DecksAndCollectionsList detailed = new DecksAndCollectionsList();
        detailed.addCollection(collection);
        OuicheList.setDetailedOuicheList(detailed);

        Path file = folder.resolve("OuicheListDetailed.txt");
        OuicheListIO.ouicheListSave(file.toString());
        List<String> lines = Files.readAllLines(file);

        assertTrue(lines.contains("TESTCARD1"));
        assertTrue(lines.contains("TESTCARD2"));
        assertFalse(lines.contains("null"));
    }

    @Test
    @DisplayName("OuicheListDetailed.txt: a standalone-deck card without passcode and print code but with a raw code keeps it [S4-64]")
    void ouicheListSave_standaloneDeck_rawCodeOnly_isKept() throws Exception {
        Deck standalone = new Deck();
        standalone.setName("Standalone");
        CardElement element = new CardElement(new Card());
        element.setRawCode("RAWONLY1");
        standalone.getMainDeck().add(element);
        DecksAndCollectionsList detailed = new DecksAndCollectionsList();
        detailed.addDeck(standalone);
        OuicheList.setDetailedOuicheList(detailed);

        Path file = folder.resolve("OuicheListRaw.txt");
        OuicheListIO.ouicheListSave(file.toString());

        assertTrue(Files.readAllLines(file).contains("RAWONLY1"));
    }

    @Test
    @DisplayName("OuicheListDetailed.txt: a card with no code at all writes no line of text null")
    void ouicheListSave_noCodeAtAll_noNullText() throws Exception {
        Deck standalone = new Deck();
        standalone.setName("Standalone");
        standalone.getMainDeck().add(new CardElement(new Card()));
        DecksAndCollectionsList detailed = new DecksAndCollectionsList();
        detailed.addDeck(standalone);
        OuicheList.setDetailedOuicheList(detailed);

        Path file = folder.resolve("OuicheListEmpty.txt");
        OuicheListIO.ouicheListSave(file.toString());

        assertFalse(Files.readAllLines(file).contains("null"));
    }

    @Test
    @DisplayName("Deck load: a null line is kept as a card and a warning names the deck [S4-67]")
    void deckLoad_nullLine_isKeptAndWarned() throws Exception {
        Files.write(folder.resolve("DeckWithNull.ydk"), List.of("#main", "TESTCARD1", "null", "TESTCARD2"));
        ch.qos.logback.classic.Logger deckLogger =
                (ch.qos.logback.classic.Logger) LoggerFactory.getLogger(Deck.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        deckLogger.addAppender(appender);
        try {
            Deck loaded = new Deck(folder.resolve("DeckWithNull.ydk").toString());

            assertEquals(3, loaded.getMainDeck().size(), "the null line stays visible as a card");
            long warnings = appender.list.stream()
                    .filter(event -> event.getLevel() == Level.WARN
                            && event.getFormattedMessage().contains("DeckWithNull"))
                    .count();
            assertEquals(1, warnings, "one warning naming the deck for the one null line");
        } finally {
            deckLogger.detachAppender(appender);
        }
    }
}
