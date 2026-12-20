package Model.Database;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@code desktop_database_changes.md} B7 ({@code [S4-93]}): the two Genesys overlay files follow the card file's update
 * rules. They are read as streams only (never as a JSON tree), are always worth a download when not held (a stale entry
 * is kept), and have a version pair of their own in {@code versions.json}.
 *
 * <p>Partitions. File: card file; overlay; name index; set file. Held: yes; no.</p>
 */
class OverlayFilesTest {

    @Test
    @DisplayName("the card file and both overlays are streamed files, other files are not")
    void streamedFiles() {
        assertTrue(StreamedCardFiles.isStreamed("cardinfo.json"));
        assertTrue(StreamedCardFiles.isStreamed("cardinfo_genesys.json"));
        assertTrue(StreamedCardFiles.isStreamed("cardinfo_genesys_ocg.json"));
        assertFalse(StreamedCardFiles.isStreamed("archetypes.json"));
        assertFalse(StreamedCardFiles.isStreamed("en.json"));
    }

    @Test
    @DisplayName("only the two overlays are overlays")
    void overlays() {
        assertTrue(StreamedCardFiles.isOverlay("cardinfo_genesys.json"));
        assertTrue(StreamedCardFiles.isOverlay("cardinfo_genesys_ocg.json"));
        assertFalse(StreamedCardFiles.isOverlay("cardinfo.json"));
    }

    @Test
    @DisplayName("a stale overlay that is not held is kept in the list to download, like the card file")
    void staleOverlayIsKept() {
        assertTrue(DataBaseUpdate.keepStale("/data/ygoprodeck/cardinfo_genesys.json", path -> false));
        assertTrue(DataBaseUpdate.keepStale("/data/ygoprodeck/cardinfo_genesys_ocg.json", path -> false));
    }

    @Test
    @DisplayName("a stale archetype file that is not held is still dropped")
    void staleArchetypesNotHeldIsDropped() {
        assertFalse(DataBaseUpdate.keepStale("/data/ygoprodeck/archetypes.json", path -> false));
    }

    @Test
    @DisplayName("an overlay that is not held is stale, one with the same pair is not")
    void overlayVersionRules() {
        YgoprodeckVersion remote = new YgoprodeckVersion("148.34", "2026-12-13 00:05:44");
        List<String> files = List.of("cardinfo.json", "cardinfo_genesys.json", "cardinfo_genesys_ocg.json");
        Set<String> held = Set.of("cardinfo.json", "cardinfo_genesys.json");
        Map<String, YgoprodeckVersion> recorded = Map.of("cardinfo.json", remote, "cardinfo_genesys.json", remote);

        assertEquals(List.of("cardinfo_genesys_ocg.json"),
                DataBaseUpdate.versionedFilesToMarkStale(files, held::contains, remote, recorded::get));
    }
}
