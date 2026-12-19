package Model.CardsLists;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The third-party list import reads the compact OuicheList file ({@code ouichelist.md}, point 4, {@code [S4-80]},
 * compact format 2): a line {@code Nx<card>} stands for N copies, {@code #} lines (marker and sections) are not
 * cards.
 *
 * <p>Partitions. Line: no prefix (one copy) / {@code 1x} / several copies / prefix with artwork, condition and rarity
 * / a code that merely contains an x (not a multiplier) / uppercase X (not a multiplier) / blank line / {@code #}
 * line. File: the compact file written by {@code ouicheListCompactSave} read back (copy counts preserved).</p>
 */
class ThirdPartyListMultiplierImportTest {

    @TempDir
    Path folder;

    @BeforeEach
    @AfterEach
    void reset() {
        OuicheListTestSupport.resetAll();
    }

    private List<String> importLines(String... lines) throws Exception {
        Path file = folder.resolve("third.txt");
        Files.write(file, List.of(lines));
        OuicheListIO.importThirdPartyList(file.toString());
        List<String> read = new ArrayList<>();
        for (CardElement card : OuicheList.getThirdPartyList()) {
            read.add(card.toShoppingLine());
        }
        return read;
    }

    @Test
    @DisplayName("A prefix gives that many copies; no prefix and 1x give one")
    void multiplierGivesCopies() throws Exception {
        assertEquals(List.of("TESTCARD1", "TESTCARD2", "TESTCARD3", "TESTCARD3", "TESTCARD3"),
                importLines("TESTCARD1", "1xTESTCARD2", "3xTESTCARD3"));
    }

    @Test
    @DisplayName("The prefix goes with artwork, condition and rarity")
    void prefixWithFields() throws Exception {
        assertEquals(List.of("TESTCARD1,*2|NM|R", "TESTCARD1,*2|NM|R"), importLines("2xTESTCARD1,*2|NM|R"));
    }

    @Test
    @DisplayName("Markers and blank lines are not cards; a code with an x inside, or an uppercase X, is not a multiplier")
    void notMultipliers() throws Exception {
        assertEquals(List.of("TESTxCARD", "5XTESTCARD"),
                importLines("#OuicheList compact format 3", "#Missing", "", "TESTxCARD", "5XTESTCARD", "#Upgrade"));
    }

    @Test
    @DisplayName("The compact file written by the save is read back with its copy counts")
    void compactFileRoundTrip() throws Exception {
        Deck deck = new Deck();
        deck.setName("Solo");
        deck.getMainDeck().add(new CardElement("TESTCARD1"));
        for (int i = 0; i < 3; i++) {
            deck.getMainDeck().add(new CardElement("TESTCARD2,*2|NM|R"));
        }
        DecksAndCollectionsList detailed = new DecksAndCollectionsList();
        detailed.addDeck(deck);
        OuicheList.setDetailedOuicheList(detailed);
        Path file = folder.resolve("compact.txt");
        OuicheListIO.ouicheListCompactSave(file.toString());

        OuicheListIO.importThirdPartyList(file.toString());

        assertEquals(4, OuicheList.getThirdPartyList().size());
        assertTrue(OuicheList.getThirdPartyList().get(3).toShoppingLine().equals("TESTCARD2,*2|NM|R"));
    }

    private List<CardElement> importElements(String... lines) throws Exception {
        Path file = folder.resolve("third.txt");
        Files.write(file, List.of(lines));
        OuicheListIO.importThirdPartyList(file.toString());
        return OuicheList.getThirdPartyList();
    }

    @Test
    @DisplayName("ouichelist.md, edition [S4-91]: in a compact file the fourth field is the print code, with the other fields kept")
    void compactFile_fourthFieldIsThePrintCode() throws Exception {
        List<CardElement> read = importElements("#OuicheList compact format 3", "#Missing",
                "12345678|||LOB-EN005", "2x23456789,*2|NM|R|LOB-EN006", "34567890|NM", "45678901|EX|", "56789012||SR",
                "67890123|||", "#Upgrade", "78901234|PL|C|LOB-EN007");

        assertEquals(8, read.size());
        assertEquals("LOB-EN005", read.get(0).getCard().getPrintCode());
        assertEquals("LOB-EN006", read.get(1).getCard().getPrintCode());
        assertEquals("LOB-EN006", read.get(2).getCard().getPrintCode());
        assertEquals("NM", read.get(1).getCondition().getCode());
        assertEquals("R", read.get(1).getRarity().getCode());
        assertEquals("NM", read.get(3).getCondition().getCode());
        assertNull(read.get(3).getCard().getPrintCode());
        assertEquals("EX", read.get(4).getCondition().getCode());
        assertNull(read.get(4).getCard().getPrintCode());
        assertEquals("SR", read.get(5).getRarity().getCode());
        assertNull(read.get(5).getCard().getPrintCode());
        assertNull(read.get(6).getCard().getPrintCode());
        assertEquals("LOB-EN007", read.get(7).getCard().getPrintCode());
    }

    @Test
    @DisplayName("ouichelist.md, edition [S4-91]: what the save writes is read back, edition included, in both sections")
    void compactFileWithEditions_roundTrip() throws Exception {
        Deck deck = new Deck();
        deck.setName("Solo");
        CardElement first = new CardElement("TESTCARD1");
        first.getCard().setPrintCode("LOB-EN005");
        deck.getMainDeck().add(first);
        CardElement second = new CardElement("TESTCARD2,*2|NM|R");
        second.getCard().setPrintCode("LOB-EN006");
        deck.getMainDeck().add(second);
        deck.getMainDeck().add(new CardElement("TESTCARD3"));
        DecksAndCollectionsList detailed = new DecksAndCollectionsList();
        detailed.addDeck(deck);
        OuicheList.setDetailedOuicheList(detailed);
        Path file = folder.resolve("compact.txt");
        OuicheListIO.ouicheListCompactSave(file.toString());

        OuicheListIO.importThirdPartyList(file.toString());

        List<String> lines = new ArrayList<>();
        for (CardElement card : OuicheList.getThirdPartyList()) {
            lines.add(card.toShoppingLine());
        }
        assertEquals(List.of("TESTCARD1|||LOB-EN005", "TESTCARD2,*2|NM|R|LOB-EN006", "TESTCARD3"), lines);
    }

    @Test
    @DisplayName("A file that is not a compact OuicheList keeps its fourth field as the tags, as before")
    void otherFile_fourthFieldStaysTheTags() throws Exception {
        List<CardElement> read = importElements("TESTCARD1,|NM|R|trade;signed");

        assertEquals(1, read.size());
        assertEquals(List.of("trade", "signed"), read.get(0).getCustomTags());
        assertNull(read.get(0).getCard().getPrintCode());
    }
}
