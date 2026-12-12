package Model.CardsLists;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Load, save, reload coverage of the My Collection file, complementing
 * {@code OwnedCardsCollectionRoundTripTest} (flat boxes, flags, sub-boxes, totals).
 *
 * <p>Spec basis: {@code my-collection.md} "File format": box line {@code =} x (5 + 3 x depth) +
 * name, category line {@code ---name}, card line {@code code[,flags][|condition|rarity|tags]}
 * where the flags are {@code O} owned, {@code D} in deck, {@code +} don't remove, {@code *n}
 * specific artwork; unnamed groups written without a category line; order kept.</p>
 *
 * <p>Partitions. Names (box, category): plain / space / accents / non-Latin / inner {@code -} /
 * inner {@code =} / digits. Structure: empty collection / empty box / empty category / box with
 * several categories / same name used twice. Cards: duplicates / order / every flag combination /
 * quality / large collection. File: LF / CRLF / UTF-8 BOM / only blank lines. Save: once / twice.
 * Cards that appear before the first box line are an open question (see the delivery notes).</p>
 */
class OwnedCardsCollectionFileCoverageTest {

    @TempDir
    Path folder;

    private static String box(String name) {
        return "=====" + name + "=".repeat(Math.max(3, 45 - name.length()));
    }

    private static String category(String name) {
        return "---" + name + "-".repeat(Math.max(3, 47 - name.length()));
    }

    private List<String> reSave(List<String> lines, String lineEnding) throws Exception {
        Path source = folder.resolve("source_" + System.nanoTime() + ".txt");
        Files.writeString(source, String.join(lineEnding, lines) + lineEnding, StandardCharsets.UTF_8);
        OwnedCardsCollection loaded = new OwnedCardsCollection(source.toString());
        Path target = folder.resolve("target_" + System.nanoTime() + ".txt");
        loaded.SaveCollection(target.toString());
        return Files.readAllLines(target);
    }

    @Test
    @DisplayName("Empty file: an empty collection is written back empty")
    void emptyFile_roundTrips() throws Exception {
        assertEquals(List.of(), reSave(List.of(), "\n").stream().filter(l -> !l.isEmpty()).toList());
    }

    @Test
    @DisplayName("Structure: an empty box, an empty category and a box with several categories are kept")
    void emptyBoxAndEmptyCategory_areKept() throws Exception {
        List<String> lines = List.of(box("Empty box"), box("Box"), category("Empty category"), category("Full"),
                "TESTCARD1", category("Second"), "TESTCARD2");

        assertEquals(lines, reSave(lines, "\n"));
    }

    @Test
    @DisplayName("Structure: two boxes and two categories with the same name stay separate")
    void sameNameTwice_staysSeparate() throws Exception {
        List<String> lines = List.of(box("Same"), category("Cat"), "TESTCARD1", category("Cat"), "TESTCARD2",
                box("Same"), category("Cat"), "TESTCARD3");

        assertEquals(lines, reSave(lines, "\n"));
    }

    @ParameterizedTest(name = "name [{0}]")
    @ValueSource(strings = {"Plain", "With Space", "Magicien Sombre", "Dragon Œil-Bleu", "ブルーアイズ", "Yu-Gi-Oh!",
            "A=B", "2025 Boxes", "Hero (new)"})
    @DisplayName("Names: accents, non-Latin text, inner - and = and digits survive in box and category names")
    void names_survive(String name) throws Exception {
        List<String> lines = List.of(box(name), category(name), "TESTCARD1");

        assertEquals(lines, reSave(lines, "\n"));
    }

    @Test
    @DisplayName("Cards: duplicates and order are kept")
    void duplicatesAndOrder_areKept() throws Exception {
        List<String> lines = List.of(box("B"), category("C"), "TESTCARD2", "TESTCARD1", "TESTCARD2", "TESTCARD2");

        assertEquals(lines, reSave(lines, "\n"));
    }

    @ParameterizedTest(name = "flags [{0}]")
    @ValueSource(strings = {"", ",O", ",D", ",+", ",*2", ",OD", ",O+", ",D+", ",OD+", ",*2O", ",*2D", ",*2+",
            ",*2OD", ",*2O+", ",*2D+", ",*2OD+"})
    @DisplayName("Cards: every flag combination, alone and with quality, is written back unchanged")
    void flagCombinations_roundTrip(String flags) throws Exception {
        List<String> lines = new ArrayList<>(List.of(box("B"), category("C"), "TESTCARD1" + flags,
                "TESTCARD2" + flags + "|NM|R|tagA;tagB"));

        assertEquals(lines, reSave(lines, "\n"));
    }

    @Test
    @DisplayName("File: CRLF line endings load like LF")
    void crlf_loadsLikeLf() throws Exception {
        List<String> lines = List.of(box("B"), category("C"), "TESTCARD1,O", "TESTCARD2");

        assertEquals(lines, reSave(lines, "\r\n"));
    }

    @Test
    @DisplayName("File: a UTF-8 BOM before the first box line does not lose the first box")
    void bomBeforeFirstBox_doesNotLoseTheBox() throws Exception {
        Path source = folder.resolve("bom.txt");
        Files.writeString(source, "\uFEFF" + box("First") + "\n" + category("C") + "\nTESTCARD1\n" + box("Second")
                + "\nTESTCARD2\n", StandardCharsets.UTF_8);

        OwnedCardsCollection loaded = new OwnedCardsCollection(source.toString());

        assertEquals(2, loaded.getCardCount(), "cards after a BOM");
        assertEquals("First", loaded.getOwnedCollection().get(0).getName());
    }

    @Test
    @DisplayName("Size: a large collection keeps every card and its position")
    void largeCollection_keepsEverything() throws Exception {
        List<String> lines = new ArrayList<>();
        for (int boxIndex = 0; boxIndex < 20; boxIndex++) {
            lines.add(box("Box" + boxIndex));
            for (int categoryIndex = 0; categoryIndex < 5; categoryIndex++) {
                lines.add(category("Cat" + categoryIndex));
                for (int cardIndex = 0; cardIndex < 30; cardIndex++) {
                    lines.add("TESTCARD" + boxIndex + "X" + categoryIndex + "X" + cardIndex);
                }
            }
        }

        assertEquals(lines, reSave(lines, "\n"));
    }

    @Test
    @DisplayName("Idempotence: saving a loaded collection twice gives the same file")
    void saveTwice_isIdempotent() throws Exception {
        List<String> lines = List.of(box("P"), category("A"), "TESTCARD1,*2O|NM|R", box("Child").replace("=====", "========"),
                "TESTCARD2", box("Other"), "TESTCARD3,OD+");
        Path source = folder.resolve("idem.txt");
        Files.write(source, lines);
        Path first = folder.resolve("first.txt");
        new OwnedCardsCollection(source.toString()).SaveCollection(first.toString());
        Path second = folder.resolve("second.txt");
        new OwnedCardsCollection(first.toString()).SaveCollection(second.toString());

        assertEquals(Files.readAllLines(first), Files.readAllLines(second));
    }
}
