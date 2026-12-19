package Model.Database;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * {@code desktop_database_changes.md} A4 ({@code [S4-93]}): a ygoprodeck file is stale when the version pair differs from the one
 * stored at its last download; if the check fails and the file is held, it is kept; a file that is not held is always
 * to be downloaded. This replaces the daily time rule.
 *
 * <p>Partitions. File: not held; held with the same pair; held with another pair; held with nothing stored. Check: made;
 * failed.</p>
 */
class VersionedFilesTest {

    private static final YgoprodeckVersion REMOTE = new YgoprodeckVersion("148.34", "2026-12-13 00:05:44");
    private static final List<String> FILES = List.of("cardinfo.json", "archetypes.json");

    private static List<String> stale(Set<String> held, YgoprodeckVersion remote, Map<String, YgoprodeckVersion> recorded) {
        return DataBaseUpdate.versionedFilesToMarkStale(FILES, held::contains, remote, recorded::get);
    }

    @Test
    @DisplayName("Same pair: nothing is stale")
    void samePair() {
        assertEquals(List.of(), stale(Set.of("cardinfo.json", "archetypes.json"), REMOTE,
                Map.of("cardinfo.json", REMOTE, "archetypes.json", REMOTE)));
    }

    @Test
    @DisplayName("Another pair, or nothing stored: stale")
    void anotherPair() {
        assertEquals(List.of("cardinfo.json", "archetypes.json"), stale(Set.of("cardinfo.json", "archetypes.json"), REMOTE,
                Map.of("cardinfo.json", new YgoprodeckVersion("148.33", "2026-12-12 00:00:00"))));
    }

    @Test
    @DisplayName("A file that is not held is stale even when the check failed")
    void notHeld() {
        assertEquals(List.of("archetypes.json"), stale(Set.of("cardinfo.json"), null, Map.of()));
    }

    @Test
    @DisplayName("The check failed and the files are held: they are kept")
    void checkFailed_keepsHeldFiles() {
        assertEquals(List.of(), stale(Set.of("cardinfo.json", "archetypes.json"), null, Map.of()));
    }
}
