package Model.Database;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@code card-database.md} section 3, "Independent steps" ({@code [S4-100]}): a name a manifest lists marks a file stale
 * only when that file is held; a file that is not held is downloaded when it is first needed, so listing it would only
 * queue a download nobody asked for.
 *
 * <p>Partitions. Name: file held; file not held; unknown to {@code addresses.json}; bare identifier needing an extension
 * ({@code _sets}, a print code).</p>
 */
class ManifestMarkingTest {

    private static final Set<String> HELD = Set.of("/db/en.json", "/db/_sets.txt");
    private final List<String> marked = new ArrayList<>();

    private static String[] addresses(String filename) {
        if (filename.equals("unknown.json")) {
            return new String[0];
        }
        return new String[]{"/db/" + filename, "https://remote/" + filename};
    }

    private String mark(String key) {
        return DataBaseUpdate.markStaleIfHeld(key, ManifestMarkingTest::addresses, HELD::contains, marked::add);
    }

    @Test
    @DisplayName("A held file is marked stale")
    void heldFile_isMarked() {
        assertEquals("/db/en.json", mark("en"));
        assertEquals(List.of("/db/en.json"), marked);
    }

    @Test
    @DisplayName("A file that is not held is not marked")
    void absentFile_isNotMarked() {
        assertNull(mark("LOB-EN"));
        assertTrue(marked.isEmpty());
    }

    @Test
    @DisplayName("A name unknown to addresses.json is not marked")
    void unknownName_isNotMarked() {
        assertNull(mark("unknown"));
        assertTrue(marked.isEmpty());
    }

    @Test
    @DisplayName("A Konami ID file (digits only) is not marked, held or not")
    void konamiIdFile_isNotMarked() {
        assertNull(DataBaseUpdate.markStaleIfHeld("12345", ManifestMarkingTest::addresses, path -> true, marked::add));
        assertTrue(marked.isEmpty());
    }

    @Test
    @DisplayName("_sets becomes _sets.txt")
    void setsFile_getsItsExtension() {
        assertEquals("/db/_sets.txt", mark("_sets"));
    }

    @Test
    @DisplayName("A stale entry is kept when the file is held and is not a Konami ID file")
    void keepStale_heldPrintCodeFile() {
        assertTrue(DataBaseUpdate.keepStale("/db/printcode/LOB-EN.json", path -> true));
    }

    @Test
    @DisplayName("A stale entry is dropped when the file is not held (it is downloaded when first needed)")
    void keepStale_absentFile() {
        assertFalse(DataBaseUpdate.keepStale("/db/printcode/LOB-EN.json", path -> false));
    }

    @Test
    @DisplayName("A stale Konami ID file (digits only) is dropped even when held")
    void keepStale_konamiIdFile() {
        assertFalse(DataBaseUpdate.keepStale("/db/ygoprodeck/konamiId/12345.json", path -> true));
    }

    @Test
    @DisplayName("The card file is kept even when it is not held: it must be downloaded")
    void keepStale_absentCardFile() {
        assertTrue(DataBaseUpdate.keepStale("/db/ygoprodeck/cardinfo.json", path -> false));
    }
}
