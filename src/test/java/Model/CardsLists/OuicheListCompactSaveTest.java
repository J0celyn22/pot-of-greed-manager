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
 * first line {@code #OuicheList compact format 2}, sections {@code #missing} and {@code #upgrade} (owned but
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

    private List<String> save() throws Exception {
        Path file = folder.resolve("compact.txt");
        OuicheListIO.ouicheListCompactSave(file.toString());
        assertFalse(Files.exists(folder.resolve("compact.txt.tmp")));
        return Files.readAllLines(file, StandardCharsets.UTF_8);
    }

    @Test
    @DisplayName("Compact save: marker, one line per card with an Nx prefix when several copies, upgrade section, only code, artwork, condition, rarity")
    void save_layoutAndContent() throws Exception {
        detailedWith("TESTCARD1", "TESTCARD2,*2D+|NM|R|tagA", "TESTCARD2,*2D+|NM|R|tagA", "TESTCARD2,*2D+|NM|R|tagA",
                "TESTCARD3,SD|NM|R||PL|C", "TESTCARD3,SD|NM|R||PL|C", "TESTCARD4,O|EX|SR");

        assertEquals(List.of("#OuicheList compact format 2",
                "#missing",
                "TESTCARD1",
                "3xTESTCARD2,*2|NM|R",
                "#upgrade",
                "2xTESTCARD3|NM|R"), save());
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

        assertEquals(List.of("#OuicheList compact format 2", "#missing", "#upgrade"), save());
    }

    @Test
    @DisplayName("Compact save: no detailed list is refused, an existing file is replaced, memory is unchanged")
    void save_refusalReplaceAndMemory() throws Exception {
        Path file = folder.resolve("compact.txt");
        Files.writeString(file, "old");
        assertThrows(IllegalStateException.class, () -> OuicheListIO.ouicheListCompactSave(file.toString()));
        assertEquals("old", Files.readString(file));

        detailedWith("TESTCARD1");
        OuicheListIO.ouicheListCompactSave(file.toString());

        assertTrue(Files.readAllLines(file).contains("TESTCARD1"));
        assertTrue(OuicheList.getMaOuicheList().isEmpty());
    }
}
