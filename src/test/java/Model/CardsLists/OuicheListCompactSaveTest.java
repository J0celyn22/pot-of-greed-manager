package Model.CardsLists;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The saved compact OuicheList ({@code ouichelist.md}, point 4, {@code [S4-80]}): a file that says which cards
 * are needed and nothing more, to know what to buy in a shop. It is separate from the detailed file, whose
 * purpose is to avoid a recomputation. Proposals of the author, {@code [CONFIRM]}: file {@code OuicheListCompact.txt},
 * first line {@code #OuicheList compact format 3}, sections {@code #Missing} and {@code #Upgrade} (owned but
 * substandard), one line per distinct card ({@code [Nx]code[,*N][|condition|rarity]}, the prefix {@code Nx} only when N is more
 * than one), no ownership, deck or tag information.
 *
 * <p>Partitions. Missing entries: none / one copy (no prefix) / several copies (prefix) / artwork / wanted condition and rarity set or
 * not. Substandard entries: none / some. Flags {@code D}, {@code +} and tags: not written. Source: derived from the detailed
 * list at save time (the compact lists in memory may be empty). File: new / replaces an existing one, no
 * temporary file left; no detailed list is refused; the compact lists in memory are not touched by the save.</p>
 */
class OuicheListCompactSaveTest {

    @TempDir
    Path folder;

    /**
     * A standalone Deck whose slots are the given lines; each slot counts for one copy.
     */
    private static void detailedWith(String... slotLines) throws Exception {
        Deck deck = new Deck();
        deck.setName("Solo");
        for (String line : slotLines) {
            deck.getMainDeck().add(new CardElement(line));
        }
        DecksAndCollectionsList detailed = new DecksAndCollectionsList();
        detailed.addDeck(deck);
        OuicheList.setDetailedOuicheList(detailed);
    }

    @BeforeEach
    void reset() {
        OuicheListTestSupport.resetAll();
    }

    @AfterEach
    void cleanUp() {
        OuicheListTestSupport.resetAll();
    }

    /**
     * A standalone Deck with one slot per given element; used when a slot needs a print code set on its card.
     */
    private static void detailedWithElements(CardElement... slots) {
        Deck deck = new Deck();
        deck.setName("Solo");
        for (CardElement slot : slots) {
            deck.getMainDeck().add(slot);
        }
        DecksAndCollectionsList detailed = new DecksAndCollectionsList();
        detailed.addDeck(deck);
        OuicheList.setDetailedOuicheList(detailed);
    }

    @Test
    @DisplayName("Compact save: marker, one line per card with an Nx prefix when several copies, upgrade section, only code, artwork, condition, rarity")
    void save_layoutAndContent() throws Exception {
        detailedWith("TESTCARD1", "TESTCARD2,*2D+|NM|R|tagA", "TESTCARD2,*2D+|NM|R|tagA", "TESTCARD2,*2D+|NM|R|tagA",
                "TESTCARD3,SD|NM|R||PL|C", "TESTCARD3,SD|NM|R||PL|C", "TESTCARD4,O|EX|SR");

        assertEquals(List.of("#OuicheList compact format 3",
                "#Missing",
                "TESTCARD1",
                "3xTESTCARD2,*2|NM|R",
                "#Upgrade",
                "2xTESTCARD3|NM|R"), save());
    }

    private static CardElement slotWithEdition(String line, String printCode) throws Exception {
        CardElement slot = new CardElement(line);
        slot.getCard().setPrintCode(printCode);
        return slot;
    }

    /**
     * A card the database knows by its print code only (no pass code), with the image path the database gives it.
     */
    private static CardElement printCodeOnlySlot(String printCode, String conditionCode) {
        Card card = new Card();
        card.setPrintCode(printCode);
        card.setImagePath(printCode);
        CardElement slot = new CardElement(card);
        if (conditionCode != null) {
            slot.setCondition(CardCondition.fromCode(conditionCode));
        }
        return slot;
    }

    private List<String> save() throws Exception {
        Path file = folder.resolve("compact.txt");
        OuicheListIO.ouicheListCompactSave(file.toString(), null);
        assertFalse(Files.exists(folder.resolve("compact.txt.tmp")));
        return Files.readAllLines(file, StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("ouichelist.md, Saved files: grammar, edition [S4-91]: the print code is the fourth field, empty fields before it are written")
    void save_editionIsTheFourthField() throws Exception {
        detailedWithElements(
                slotWithEdition("TESTCARD1", "LOB-EN005"),
                slotWithEdition("TESTCARD2|NM|R", "LOB-EN006"),
                slotWithEdition("TESTCARD3|NM", "LOB-EN007"),
                slotWithEdition("TESTCARD4,*2", "LOB-EN008"));

        assertEquals(List.of("#OuicheList compact format 3",
                "#Missing",
                "TESTCARD1|||LOB-EN005",
                "TESTCARD2|NM|R|LOB-EN006",
                "TESTCARD3|NM||LOB-EN007",
                "TESTCARD4,*2|||LOB-EN008",
                "#Upgrade"), save());
    }

    @Test
    @DisplayName("ouichelist.md, Saved files: grammar, edition [S4-91]: same card with and without an edition, or with two editions, are separate lines; copies of one edition are counted together")
    void save_editionSeparatesLinesAndKeepsCounts() throws Exception {
        detailedWithElements(
                slotWithEdition("TESTCARD1", "LOB-EN005"),
                slotWithEdition("TESTCARD1", "LOB-EN005"),
                new CardElement("TESTCARD1"),
                slotWithEdition("TESTCARD1", "SDK-EN001"));

        assertEquals(List.of("#OuicheList compact format 3",
                "#Missing",
                "2xTESTCARD1|||LOB-EN005",
                "TESTCARD1",
                "TESTCARD1|||SDK-EN001",
                "#Upgrade"), save());
    }

    @Test
    @DisplayName("ouichelist.md, Saved files: grammar, edition [S4-91]: a card known only by its print code writes it once, as the code")
    void save_printCodeAsTheCodeIsNotRepeated() throws Exception {
        detailedWithElements(printCodeOnlySlot("LOB-EN005", null), printCodeOnlySlot("LOB-EN006", "NM"));

        assertEquals(List.of("#OuicheList compact format 3",
                "#Missing",
                "LOB-EN005",
                "LOB-EN006|NM",
                "#Upgrade"), save());
    }

    @Test
    @DisplayName("ouichelist.md, Saved files: grammar, edition [S4-91]: the upgrade section carries the edition too")
    void save_upgradeSectionCarriesTheEdition() throws Exception {
        detailedWithElements(slotWithEdition("TESTCARD3,SD|NM|R||PL|C", "LOB-EN005"));

        assertEquals(List.of("#OuicheList compact format 3",
                "#Missing",
                "#Upgrade",
                "TESTCARD3|NM|R|LOB-EN005"), save());
    }

    @Test
    @DisplayName("Compact save: the OuicheList tab computes only the detailed list; the compact lists in memory "
            + "are empty and the file is still complete")
    void save_doesNotNeedTheCompactListsInMemory() throws Exception {
        detailedWith("TESTCARD1");
        assertTrue(OuicheList.getMaOuicheList().isEmpty());

        assertTrue(save().contains("TESTCARD1"));
    }

    @Test
    @DisplayName("Compact save: an empty detailed list gives the marker and the two section lines")
    void save_emptyLists() throws Exception {
        OuicheList.setDetailedOuicheList(new DecksAndCollectionsList());

        assertEquals(List.of("#OuicheList compact format 3", "#Missing", "#Upgrade"), save());
    }

    @Test
    @DisplayName("Compact save: no detailed list is refused, an existing file is replaced, memory is unchanged")
    void save_refusalReplaceAndMemory() throws Exception {
        Path file = folder.resolve("compact.txt");
        Files.writeString(file, "old");
        assertThrows(IllegalStateException.class, () -> OuicheListIO.ouicheListCompactSave(file.toString(), null));
        assertEquals("old", Files.readString(file));

        detailedWith("TESTCARD1");
        OuicheListIO.ouicheListCompactSave(file.toString(), null);

        assertTrue(Files.readAllLines(file).contains("TESTCARD1"));
        assertTrue(OuicheList.getMaOuicheList().isEmpty());
    }

    @Test
    @DisplayName("D1: a known card data date is written as the line #card data <date> right after the format line")
    void save_cardDataDateLine() throws Exception {
        detailedWith("TESTCARD1");
        Path file = folder.resolve("compact.txt");

        OuicheListIO.ouicheListCompactSave(file.toString(), "2026-12-13 00:05:44");

        assertEquals(List.of("#OuicheList compact format 3",
                "#card data 2026-12-13 00:05:44",
                "#Missing",
                "TESTCARD1",
                "#Upgrade"), Files.readAllLines(file, StandardCharsets.UTF_8));
    }

    @Test
    @DisplayName("D1: a file with the #card data line reads as the same cards (readers ignore unknown # lines)")
    void cardDataLine_isIgnoredByTheReader() throws Exception {
        Path file = folder.resolve("withDate.txt");
        Files.writeString(file, "#OuicheList compact format 3\n#card data 2026-12-13 00:05:44\n#Missing\nTESTCARD1\n#Upgrade\n",
                StandardCharsets.UTF_8);
        Path without = folder.resolve("without.txt");
        Files.writeString(without, "#OuicheList compact format 3\n#Missing\nTESTCARD1\n#Upgrade\n", StandardCharsets.UTF_8);

        OuicheListIO.importThirdPartyList(without.toString());
        int withoutLine = OuicheList.getThirdPartyList().size();
        OuicheListIO.importThirdPartyList(file.toString());

        assertEquals(withoutLine, OuicheList.getThirdPartyList().size());
        assertTrue(withoutLine > 0);
    }
}
