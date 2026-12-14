package Model.CardsLists;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Load, save, reload tests for Collection files ({@code .ytc}).
 *
 * <p>Spec basis: {@code decks-and-collections.md} "Files and formats": optional {@code #Global}
 * first line, one card per line ({@code code[,*N][|condition|rarity|tags]}), {@code #Not to add},
 * {@code #Linked decks} with {@code ##} between groups, {@code #Archetypes}. A card that is
 * not recognised keeps its code ({@code [S4-64]} {@code [CONFIRM]}).</p>
 *
 * <p>Partitions: card line shape (plain / artwork / quality / artwork and quality / unknown
 * code), section (cards / not to add / linked decks / archetypes), collection kind (normal /
 * Global), linked decks (none / one group of one / one group of two / several groups).</p>
 */
class ThemeCollectionRoundTripTest {

    @TempDir
    Path folder;

    private static List<String> deckNames(List<Deck> group) {
        List<String> names = new ArrayList<>();
        for (Deck deck : group) {
            names.add(deck.getName());
        }
        return names;
    }

    private Path write(String fileName, String... lines) throws IOException {
        Path file = folder.resolve(fileName);
        Files.write(file, List.of(lines));
        return file;
    }

    private List<String> reSaveAndReadLines(Path source, String name) throws Exception {
        ThemeCollection loaded = new ThemeCollection(source.toString());
        Path saveFolder = Files.createDirectory(folder.resolve("saved_" + name));
        loaded.saveToFile(saveFolder.toString());
        return Files.readAllLines(saveFolder.resolve(loaded.getName() + ".ytc"));
    }

    @Test
    @DisplayName("Cards: plain unknown codes survive load, save, reload")
    void plainUnknownCodes_roundTrip() throws Exception {
        Path source = write("plain.ytc", "TESTCARD1", "TESTCARD2", "TESTCARD1");

        assertEquals(List.of("TESTCARD1", "TESTCARD2", "TESTCARD1"), reSaveAndReadLines(source, "plain"));
    }

    @Test
    @DisplayName("Cards: artwork only (*N) survives")
    void artworkOnly_roundTrips() throws Exception {
        Path source = write("art.ytc", "TESTCARD1,*2");

        assertEquals(List.of("TESTCARD1,*2"), reSaveAndReadLines(source, "art"));
    }

    @Test
    @DisplayName("Cards: quality section only (condition, rarity, tags) survives")
    void qualityOnly_roundTrips() throws Exception {
        Path source = write("quality.ytc", "TESTCARD1|NM|R", "TESTCARD2|NM|", "TESTCARD3||R", "TESTCARD4|||tagA;tagB");

        assertEquals(List.of("TESTCARD1|NM|R", "TESTCARD2|NM|", "TESTCARD3||R", "TESTCARD4|||tagA;tagB"),
                reSaveAndReadLines(source, "quality"));
    }

    @Test
    @DisplayName("Cards: artwork and condition on one line (123456,*2|NM|R) survive - roadmap data loss")
    void artworkAndQuality_roundTrips() throws Exception {
        Path source = write("artquality.ytc", "TESTCARD1,*2|NM|R", "TESTCARD2,*3|EX|SR|tagA");

        assertEquals(List.of("TESTCARD1,*2|NM|R", "TESTCARD2,*3|EX|SR|tagA"),
                reSaveAndReadLines(source, "artquality"));
    }

    @Test
    @DisplayName("Global flag: #Global first line is kept and no linked decks are written")
    void globalCollection_roundTrips() throws Exception {
        Path source = write("global.ytc", "#Global", "TESTCARD1");

        assertEquals(List.of("#Global", "TESTCARD1"), reSaveAndReadLines(source, "global"));
    }

    @Test
    @DisplayName("Global flag: the legacy #Loose first line is read and written back as #Global")
    void legacyLooseCollection_isMigrated() throws Exception {
        Path source = write("legacy.ytc", "#Loose", "TESTCARD1");

        assertEquals(List.of("#Global", "TESTCARD1"), reSaveAndReadLines(source, "legacy"));
    }

    @Test
    @DisplayName("Not to add: section kept with unknown codes and quality section")
    void notToAdd_roundTrips() throws Exception {
        Path source = write("notadd.ytc", "TESTCARD1", "#Not to add", "TESTCARD2", "TESTCARD3|NM|R");

        assertEquals(List.of("TESTCARD1", "#Not to add", "TESTCARD2", "TESTCARD3|NM|R"),
                reSaveAndReadLines(source, "notadd"));
    }

    @Test
    @DisplayName("Archetypes: names kept to the end of the file")
    void archetypes_roundTrip() throws Exception {
        Path source = write("arche.ytc", "TESTCARD1", "#Archetypes", "Blue-Eyes", "Dark Magician");

        List<String> saved = reSaveAndReadLines(source, "arche");

        assertTrue(saved.containsAll(List.of("#Archetypes", "Blue-Eyes", "Dark Magician")));
    }

    @Test
    @DisplayName("Linked decks: one group of two decks stays one group [S4 linked deck groups]")
    void linkedDecks_oneGroupOfTwo_staysOneGroup() throws Exception {
        write("DeckA.ydk", "#main");
        write("DeckB.ydk", "#main");
        Path source = write("groups1.ytc", "TESTCARD1", "#Linked decks", "DeckA", "DeckB");

        ThemeCollection loaded = new ThemeCollection(source.toString());

        assertEquals(1, loaded.getLinkedDecks().size(), "one group expected");
        assertEquals(List.of("DeckA", "DeckB"), deckNames(loaded.getLinkedDecks().get(0)));
    }

    @Test
    @DisplayName("Linked decks: ## separates groups, no empty group appears")
    void linkedDecks_severalGroups_loadAsWritten() throws Exception {
        write("DeckA.ydk", "#main");
        write("DeckB.ydk", "#main");
        write("DeckC.ydk", "#main");
        Path source = write("groups2.ytc", "TESTCARD1", "#Linked decks", "DeckA", "DeckB", "##", "DeckC");

        ThemeCollection loaded = new ThemeCollection(source.toString());

        assertEquals(2, loaded.getLinkedDecks().size(), "two groups expected");
        assertEquals(List.of("DeckA", "DeckB"), deckNames(loaded.getLinkedDecks().get(0)));
        assertEquals(List.of("DeckC"), deckNames(loaded.getLinkedDecks().get(1)));
    }

    @Test
    @DisplayName("Linked decks: group structure survives load, save, reload")
    void linkedDecks_roundTrip() throws Exception {
        write("DeckA.ydk", "#main");
        write("DeckB.ydk", "#main");
        write("DeckC.ydk", "#main");
        Path source = write("groups3.ytc", "TESTCARD1", "#Linked decks", "DeckA", "DeckB", "##", "DeckC");

        List<String> saved = reSaveAndReadLines(source, "groups3");

        assertEquals(List.of("TESTCARD1", "#Linked decks", "DeckA", "DeckB", "##", "DeckC"), saved);
        assertFalse(saved.isEmpty());
    }
}
