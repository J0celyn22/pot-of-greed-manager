package Model.CardsLists;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Load, save, reload coverage of Deck files ({@code .ydk}).
 *
 * <p>Spec basis: {@code decks-and-collections.md} "Files and formats": header
 * {@code #created with PotOfGreedManager}, then {@code #main}, {@code #extra}, {@code !side} (a
 * section is written only if not empty), unknown {@code #}/{@code !} lines kept and re-written at
 * the end, the name is the file name without extension.</p>
 *
 * <p>Partitions. Section content: empty / one card / many cards / duplicates (1, 2, 3, 4 copies).
 * Sections present: main only / extra only / side only / all three / none. Input section order:
 * canonical / extra first / side first. Side marker: {@code !side} / {@code #side} (not an
 * accepted marker, so treated as unknown and kept). Trailing lines: none / MDPro appearance and
 * pickup block / unknown section before {@code #main}. Line endings: LF / CRLF. File start:
 * plain / UTF-8 BOM. Name: plain / space / accents / dot / non-Latin. Save: once / twice
 * (idempotence). Identifier: numeric passcode, print code. Real passcodes known to the database
 * are exercised only where the database is loaded (the Maven run); offline they are stubs.</p>
 */
class DeckFileCoverageTest {

    @TempDir
    Path folder;

    private static List<String> codes(List<CardElement> cards) {
        List<String> result = new ArrayList<>();
        for (CardElement card : cards) {
            result.add(card.toThemeCollectionString());
        }
        return result;
    }

    private Path write(String fileName, List<String> lines, String lineEnding) throws IOException {
        Path file = folder.resolve(fileName);
        Files.writeString(file, String.join(lineEnding, lines) + lineEnding, StandardCharsets.UTF_8);
        return file;
    }

    private List<String> reSave(Path source) throws Exception {
        Deck loaded = new Deck(source.toString());
        Path out = Files.createDirectories(folder.resolve("out_" + System.nanoTime()));
        loaded.saveDeck(out.toString());
        return Files.readAllLines(out.resolve(loaded.getName() + ".ydk"));
    }

    // ── Sections and counts ─────────────────────────────────────────────────

    @Test
    @DisplayName("Sections: main, extra and side are read in order, duplicates kept, nothing added")
    void allSections_duplicatesAndOrderKept() throws Exception {
        Path file = write("Full.ydk", List.of("#created with PotOfGreedManager", "#main", "111", "222", "222", "222",
                "333", "#extra", "444", "444", "!side", "555", "555", "555", "555"), "\n");

        Deck loaded = new Deck(file.toString());

        assertEquals(List.of("111", "222", "222", "222", "333"), codes(loaded.getMainDeck()));
        assertEquals(List.of("444", "444"), codes(loaded.getExtraDeck()));
        assertEquals(List.of("555", "555", "555", "555"), codes(loaded.getSideDeck()));
    }

    @ParameterizedTest(name = "only {0} present")
    @ValueSource(strings = {"#main", "#extra", "!side"})
    @DisplayName("Sections: a deck with a single non-empty section is rewritten with that section only")
    void singleSection_roundTrips(String marker) throws Exception {
        Path file = write("One.ydk", List.of("#created with PotOfGreedManager", marker, "111", "222"), "\n");

        assertEquals(List.of("#created with PotOfGreedManager", marker, "111", "222"), reSave(file));
    }

    @Test
    @DisplayName("Sections: an empty deck is written as the header alone and reloads empty")
    void emptyDeck_roundTrips() throws Exception {
        Path file = write("Empty.ydk", List.of("#created with PotOfGreedManager"), "\n");

        assertEquals(List.of("#created with PotOfGreedManager"), reSave(file));
    }

    @Test
    @DisplayName("Sections: an empty section marker with no card loads as an empty section")
    void emptySectionMarkers_loadEmpty() throws Exception {
        Path file = write("Markers.ydk", List.of("#created by MDPro4", "#main", "#extra", "!side"), "\n");

        Deck loaded = new Deck(file.toString());

        assertEquals(0, loaded.getMainDeck().size());
        assertEquals(0, loaded.getExtraDeck().size());
        assertEquals(0, loaded.getSideDeck().size());
    }

    @Test
    @DisplayName("Input order: sections given in another order are read into the right section and written canonically")
    void sectionOrder_isNormalised_withoutLosingCards() throws Exception {
        Path file = write("Order.ydk", List.of("!side", "333", "#extra", "222", "#main", "111"), "\n");

        assertEquals(List.of("#created with PotOfGreedManager", "#main", "111", "#extra", "222", "!side", "333"),
                reSave(file));
    }

    // ── Trailing lines (MDPro parameters) ───────────────────────────────────

    @Test
    @DisplayName("Trailing lines: the MDPro appearance / pickup / case block is kept verbatim and in order")
    void mdproTrailingBlock_isKept() throws Exception {
        List<String> block = List.of("#appearance 1 0 62651957 1 0 0", "#appearance 3 16 58859575 1 0 0", "#pickup",
                "#2133971", "#75748977", "#case", "#1080002", "#protector", "#1070001", "#extra_protector",
                "#1070001", "#field", "#1090004", "#grave", "#1100004", "#stand", "#1110004", "#mate", "#1000012",
                "#coin", "#1180001");
        List<String> input = new ArrayList<>(List.of("#created by MDPro4", "#main", "62651957", "#extra", "65172015",
                "!side", "58859575"));
        input.addAll(block);
        Path file = write("Mdpro.ydk", input, "\n");

        List<String> saved = reSave(file);

        assertEquals(List.of("#created with PotOfGreedManager", "#main", "62651957", "#extra", "65172015", "!side",
                "58859575"), saved.subList(0, 7));
        assertEquals(block, saved.subList(7, saved.size()));
    }

    @Test
    @DisplayName("Trailing lines: an unknown section placed before #main is kept and not mistaken for cards")
    void unknownSectionBeforeMain_isKept() throws Exception {
        Path file = write("Early.ydk", List.of("#tags", "99999", "#main", "111"), "\n");

        Deck loaded = new Deck(file.toString());

        assertEquals(List.of("111"), codes(loaded.getMainDeck()));
        assertEquals(List.of("#tags", "99999"), loaded.getTrailingLines());
    }

    @Test
    @DisplayName("Trailing lines: #side (not an accepted marker) keeps its cards as unknown lines instead of dropping them")
    void hashSideMarker_isKeptAsUnknownSection() throws Exception {
        Path file = write("HashSide.ydk", List.of("#main", "111", "#side", "222"), "\n");

        assertEquals(List.of("#created with PotOfGreedManager", "#main", "111", "#side", "222"), reSave(file));
    }

    @Test
    @DisplayName("Header: the original creator comment is replaced by ours, everything else is kept")
    void creatorHeader_isReplaced() throws Exception {
        Path file = write("Header.ydk", List.of("#created by MDPro4", "#main", "111"), "\n");

        assertEquals(List.of("#created with PotOfGreedManager", "#main", "111"), reSave(file));
    }

    // ── File shape ──────────────────────────────────────────────────────────

    @Test
    @DisplayName("Line endings: CRLF files load the same cards as LF files")
    void crlf_loadsLikeLf() throws Exception {
        Path file = write("Crlf.ydk", List.of("#main", "111", "222", "#extra", "333", "!side", "444"), "\r\n");

        Deck loaded = new Deck(file.toString());

        assertEquals(List.of("111", "222"), codes(loaded.getMainDeck()));
        assertEquals(List.of("333"), codes(loaded.getExtraDeck()));
        assertEquals(List.of("444"), codes(loaded.getSideDeck()));
    }

    @Test
    @DisplayName("File start: a UTF-8 BOM before the first marker does not lose the first section")
    void utf8Bom_beforeFirstMarker_doesNotLoseCards() throws Exception {
        Path file = folder.resolve("Bom.ydk");
        Files.writeString(file, "\uFEFF#main\n111\n222\n#extra\n333\n", StandardCharsets.UTF_8);

        Deck loaded = new Deck(file.toString());

        assertEquals(List.of("111", "222"), codes(loaded.getMainDeck()), "main deck after a BOM");
        assertEquals(List.of("333"), codes(loaded.getExtraDeck()));
    }

    @ParameterizedTest(name = "deck name [{0}]")
    @ValueSource(strings = {"Plain", "With Space", "Magicien Sombre Éternel", "v1.2 Final", "デッキ"})
    @DisplayName("Name: the name is the file name without extension and survives load and save")
    void name_roundTrips(String name) throws Exception {
        Path file = write(name + ".ydk", List.of("#main", "111"), "\n");

        Deck loaded = new Deck(file.toString());
        Path out = Files.createDirectories(folder.resolve("named"));
        loaded.saveDeck(out.toString());

        assertEquals(name, loaded.getName());
        assertEquals(List.of("#created with PotOfGreedManager", "#main", "111"),
                Files.readAllLines(out.resolve(name + ".ydk")));
    }

    @Test
    @DisplayName("Identifiers: a print code line is kept as written")
    void printCodeLine_isKept() throws Exception {
        Card card = new Card();
        card.setPrintCode("TEST-EN001");
        Deck deck = new Deck();
        deck.setName("Print");
        deck.AddCardMain(card);

        deck.saveDeck(folder.toString());

        assertEquals(List.of("#created with PotOfGreedManager", "#main", "TEST-EN001"),
                Files.readAllLines(folder.resolve("Print.ydk")));
    }

    // ── Idempotence and the real MDPro sample ───────────────────────────────

    @Test
    @DisplayName("Idempotence: saving a loaded deck twice gives the same file")
    void saveTwice_isIdempotent() throws Exception {
        Path file = write("Twice.ydk", List.of("#created by MDPro4", "#main", "111", "111", "#extra", "222", "!side",
                "333", "#appearance 1 0 111 1 0 0", "#pickup", "#111"), "\n");

        Path firstDir = Files.createDirectories(folder.resolve("first"));
        new Deck(file.toString()).saveDeck(firstDir.toString());
        Path firstFile = firstDir.resolve("Twice.ydk");
        Path secondDir = Files.createDirectories(folder.resolve("second"));
        new Deck(firstFile.toString()).saveDeck(secondDir.toString());

        assertEquals(Files.readAllLines(firstFile), Files.readAllLines(secondDir.resolve("Twice.ydk")));
    }

    @Test
    @DisplayName("Real MDPro deck: every code of #main, #extra and !side comes back unchanged (needs the database in the Maven run to be meaningful)")
    void realMdproDeck_keepsEveryCode() throws Exception {
        List<String> main = List.of("62651957", "99249638", "30012506", "70860415", "70860415", "70860415",
                "33744268", "33744268", "6355563", "6355563", "77411244", "3405259");
        List<String> extra = List.of("65172015", "65172015", "75748977", "1561110", "2133971", "65330383");
        List<String> side = List.of("65172015", "84243274", "91998119", "91998120", "91998121", "2111707", "58859575");
        List<String> input = new ArrayList<>(List.of("#created by MDPro4", "#main"));
        input.addAll(main);
        input.add("#extra");
        input.addAll(extra);
        input.add("!side");
        input.addAll(side);
        Path file = write("RealDeck.ydk", input, "\n");

        List<String> saved = reSave(file);

        int extraAt = saved.indexOf("#extra");
        int sideAt = saved.indexOf("!side");
        assertEquals(main, saved.subList(saved.indexOf("#main") + 1, extraAt));
        assertEquals(extra, saved.subList(extraAt + 1, sideAt));
        assertEquals(side, saved.subList(sideAt + 1, saved.size()));
    }
}
