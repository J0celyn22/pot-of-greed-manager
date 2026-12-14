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

import static org.junit.jupiter.api.Assertions.*;

/**
 * Load, save, reload coverage of Collection files ({@code .ytc}), complementing
 * {@code ThemeCollectionRoundTripTest} (card line shapes, unknown codes, linked-deck groups).
 *
 * <p>Spec basis: {@code decks-and-collections.md} "Files and formats": optional first line
 * {@code #Global} (the old {@code #Loose} is still read, never written); cards until the first section marker; {@code #Not to add} (only written if not
 * empty); {@code #Linked decks} (not for Global Collections, {@code ##} between groups);
 * {@code #Archetypes} (only if not empty, to the end of the file); the name is the file name
 * without extension.</p>
 *
 * <p>Partitions. Kind: normal / Global / legacy Loose marker. Cards: none / one / many / duplicates / order. Each
 * section: absent / marker with no entry / one entry / several entries. Sections combined: all
 * five present at once. Names (collection, linked deck, archetype): plain / space / accents /
 * non-Latin / dot. Linked deck file: present / missing. File: LF / CRLF / UTF-8 BOM / empty.
 * Save: once / twice (idempotence).</p>
 */
class ThemeCollectionFileCoverageTest {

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
        ThemeCollection loaded = new ThemeCollection(source.toString());
        Path out = Files.createDirectories(folder.resolve("out_" + System.nanoTime()));
        loaded.saveToFile(out.toString());
        return Files.readAllLines(out.resolve(loaded.getName() + ".ytc"));
    }

    // ── Cards ───────────────────────────────────────────────────────────────

    @Test
    @DisplayName("Cards: duplicates and order are kept")
    void duplicatesAndOrder_areKept() throws Exception {
        Path file = write("Dup.ytc", List.of("TESTCARD2", "TESTCARD1", "TESTCARD2", "TESTCARD2", "TESTCARD3"), "\n");

        assertEquals(List.of("TESTCARD2", "TESTCARD1", "TESTCARD2", "TESTCARD2", "TESTCARD3"), reSave(file));
    }

    @Test
    @DisplayName("File: an empty file loads as an empty Collection and is written back empty")
    void emptyFile_roundTrips() throws Exception {
        Path file = folder.resolve("Empty.ytc");
        Files.writeString(file, "");

        ThemeCollection loaded = new ThemeCollection(file.toString());

        assertEquals(0, loaded.getCardsList().size());
        assertFalse(loaded.isGlobal());
        assertEquals(List.of(), reSave(file));
    }

    // ── Kind: Global ────────────────────────────────────────────────────────

    @Test
    @DisplayName("Global: #Global with only the marker loads as a Global Collection with no card")
    void globalMarkerOnly_loads() throws Exception {
        Path file = write("OnlyGlobal.ytc", List.of("#Global"), "\n");

        ThemeCollection loaded = new ThemeCollection(file.toString());

        assertTrue(loaded.isGlobal());
        assertEquals(List.of("#Global"), reSave(file));
    }

    @Test
    @DisplayName("Legacy: #Loose still loads as a Global Collection and is written back as #Global")
    void legacyLooseMarker_loadsAndIsMigratedOnSave() throws Exception {
        Path file = write("OnlyLoose.ytc", List.of("#Loose", "TESTCARD1"), "\n");

        ThemeCollection loaded = new ThemeCollection(file.toString());

        assertTrue(loaded.isGlobal());
        assertEquals(List.of("#Global", "TESTCARD1"), reSave(file));
    }

    @Test
    @DisplayName("Global: a UTF-8 BOM before either marker does not lose the Global flag nor the first card")
    void bomBeforeMarker_isTolerated() throws Exception {
        for (String marker : List.of("#Global", "#Loose")) {
            Path file = folder.resolve("BomGlobal.ytc");
            Files.writeString(file, "\uFEFF" + marker + "\nTESTCARD1\n", StandardCharsets.UTF_8);

            ThemeCollection loaded = new ThemeCollection(file.toString());

            assertTrue(loaded.isGlobal(), marker);
            assertEquals(List.of("TESTCARD1"), codes(loaded.getCardsList()), marker);
        }
    }

    @Test
    @DisplayName("Global: cards, Not to add and Archetypes are written, Linked decks are not")
    void globalCollection_writesAllButLinkedDecks() throws Exception {
        Path file = write("Global.ytc", List.of("#Global", "TESTCARD1", "#Not to add", "TESTCARD2", "#Archetypes",
                "Blue-Eyes"), "\n");

        assertEquals(List.of("#Global", "TESTCARD1", "#Not to add", "TESTCARD2", "#Archetypes", "Blue-Eyes"),
                reSave(file));
    }

    @Test
    @DisplayName("Global: a Global marker with linked decks listed writes none of them")
    void globalCollection_dropsLinkedDecksOnSave() throws Exception {
        Path file = write("GlobalLinked.ytc", List.of("#Global", "TESTCARD1", "#Linked decks", "Deck A"), "\n");

        assertEquals(List.of("#Global", "TESTCARD1"), reSave(file));
    }

    // ── Sections ────────────────────────────────────────────────────────────

    @Test
    @DisplayName("Not to add: a marker with no entry is dropped, not turned into a card")
    void notToAddMarkerWithoutEntry_addsNoCard() throws Exception {
        Path file = write("NoEntry.ytc", List.of("TESTCARD1", "#Not to add"), "\n");

        ThemeCollection loaded = new ThemeCollection(file.toString());

        assertEquals(List.of("TESTCARD1"), codes(loaded.getCardsList()));
        assertEquals(0, loaded.getExceptionsToNotAdd().size());
        assertEquals(List.of("TESTCARD1"), reSave(file));
    }

    @Test
    @DisplayName("Not to add: artwork and quality survive")
    void notToAdd_keepsArtworkAndQuality() throws Exception {
        Path file = write("NotAdd.ytc", List.of("TESTCARD1", "#Not to add", "TESTCARD2,*2|NM|R", "TESTCARD3|||tagA",
                "TESTCARD2,*2|NM|R"), "\n");

        assertEquals(List.of("TESTCARD1", "#Not to add", "TESTCARD2,*2|NM|R", "TESTCARD3|||tagA",
                "TESTCARD2,*2|NM|R"), reSave(file));
    }

    @Test
    @DisplayName("Archetypes: marker with no entry loads empty; entries keep order, duplicates, case and spaces")
    void archetypes_keepOrderDuplicatesAndSpaces() throws Exception {
        Path file = write("Arche.ytc", List.of("TESTCARD1", "#Archetypes", "Blue-Eyes", "Dark Magician", "Blue-Eyes",
                "hero", "Hero"), "\n");

        ThemeCollection loaded = new ThemeCollection(file.toString());

        assertEquals(List.of("Blue-Eyes", "Dark Magician", "Blue-Eyes", "hero", "Hero"), loaded.getArchetypes());
        assertEquals(List.of("TESTCARD1", "#Archetypes", "Blue-Eyes", "Dark Magician", "Blue-Eyes", "hero", "Hero"),
                reSave(file));
    }

    @ParameterizedTest(name = "archetype [{0}]")
    @ValueSource(strings = {"Magicien Sombre", "Dragon Œil-Bleu", "ブルーアイズ", "Yu-Gi-Oh!", "A.B"})
    @DisplayName("Archetypes: accents, non-Latin text and punctuation survive in UTF-8")
    void archetypeNames_surviveUtf8(String archetype) throws Exception {
        Path file = write("Names.ytc", List.of("TESTCARD1", "#Archetypes", archetype), "\n");

        assertEquals(List.of("TESTCARD1", "#Archetypes", archetype), reSave(file));
    }

    @Test
    @DisplayName("All sections: cards, Not to add, two linked groups and archetypes together, written canonically")
    void allSectionsTogether_roundTrip() throws Exception {
        Files.write(folder.resolve("Deck A.ydk"), List.of("#main", "111"));
        Files.write(folder.resolve("Deck B.ydk"), List.of("#main", "222"));
        Files.write(folder.resolve("Deck C.ydk"), List.of("#main", "333"));
        List<String> lines = List.of("TESTCARD1", "TESTCARD1,*2|NM|R", "TESTCARD2|||tagA;tagB", "#Not to add",
                "TESTCARD3", "#Linked decks", "Deck A", "Deck B", "##", "Deck C", "#Archetypes", "Blue-Eyes",
                "Dark Magician");
        Path file = write("Everything.ytc", lines, "\n");

        assertEquals(lines, reSave(file));
    }

    @Test
    @DisplayName("Linked decks: a deck whose file is missing keeps its name through load and save")
    void linkedDeckWithMissingFile_keepsItsName() throws Exception {
        Path file = write("Missing.ytc", List.of("TESTCARD1", "#Linked decks", "Ghost", "##", "Other Ghost"), "\n");

        assertEquals(List.of("TESTCARD1", "#Linked decks", "Ghost", "##", "Other Ghost"), reSave(file));
    }

    @ParameterizedTest(name = "linked deck name [{0}]")
    @ValueSource(strings = {"Deck Éclair", "Deck v1.2", "デッキ"})
    @DisplayName("Linked decks: names with accents, dots and non-Latin text survive")
    void linkedDeckNames_survive(String deckName) throws Exception {
        Files.write(folder.resolve(deckName + ".ydk"), List.of("#main", "111"));
        Path file = write("Links.ytc", List.of("TESTCARD1", "#Linked decks", deckName), "\n");

        assertEquals(List.of("TESTCARD1", "#Linked decks", deckName), reSave(file));
    }

    // ── File shape and name ─────────────────────────────────────────────────

    @Test
    @DisplayName("Line endings: CRLF files load like LF files")
    void crlf_loadsLikeLf() throws Exception {
        Path file = write("Crlf.ytc", List.of("TESTCARD1", "#Not to add", "TESTCARD2", "#Archetypes", "Hero"),
                "\r\n");

        assertEquals(List.of("TESTCARD1", "#Not to add", "TESTCARD2", "#Archetypes", "Hero"), reSave(file));
    }

    @ParameterizedTest(name = "collection name [{0}]")
    @ValueSource(strings = {"Plain", "With Space", "Magicien Sombre Éternel", "v1.2 Final", "コレクション"})
    @DisplayName("Name: the name is the file name without extension and survives load and save")
    void name_roundTrips(String name) throws Exception {
        Path file = write(name + ".ytc", List.of("TESTCARD1"), "\n");

        ThemeCollection loaded = new ThemeCollection(file.toString());
        Path out = Files.createDirectories(folder.resolve("named"));
        loaded.saveToFile(out.toString());

        assertEquals(name, loaded.getName());
        assertEquals(List.of("TESTCARD1"), Files.readAllLines(out.resolve(name + ".ytc")));
    }

    @Test
    @DisplayName("Idempotence: saving a loaded Collection twice gives the same file")
    void saveTwice_isIdempotent() throws Exception {
        Files.write(folder.resolve("Deck A.ydk"), List.of("#main", "111"));
        Path file = write("Twice.ytc", List.of("#Global", "TESTCARD1,*3|EX|SR|t", "#Not to add", "TESTCARD2",
                "#Archetypes", "Hero"), "\n");
        Path firstDir = Files.createDirectories(folder.resolve("first"));
        new ThemeCollection(file.toString()).saveToFile(firstDir.toString());
        Path secondDir = Files.createDirectories(folder.resolve("second"));
        new ThemeCollection(firstDir.resolve("Twice.ytc").toString()).saveToFile(secondDir.toString());

        assertEquals(Files.readAllLines(firstDir.resolve("Twice.ytc")),
                Files.readAllLines(secondDir.resolve("Twice.ytc")));
    }
}
