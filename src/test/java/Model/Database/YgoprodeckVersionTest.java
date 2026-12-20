package Model.Database;

import Model.Database.Store.CardStore;
import Model.Database.Store.InMemoryCardStore;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@code desktop_database_changes.md} A4 ({@code [S4-93]}): {@code checkDBVer.php} returns
 * {@code [{"database_version":"148.34","last_update":"2026-12-13 00:05:44"}]}. A ygoprodeck file is stale when either value
 * differs from the pair stored at the last download (compared as text, no time zone); a file that is held is kept when the
 * check fails.
 *
 * <p>Partitions. Answer: valid; empty array; not JSON; missing field. Staleness: nothing stored; same pair; version differs;
 * date differs. Store (meta table of the card store): record and read back; a second file; a damaged value.</p>
 */
class YgoprodeckVersionTest {

    private static final YgoprodeckVersion CURRENT = new YgoprodeckVersion("148.34", "2026-12-13 00:05:44");
    private final CardStore store = new InMemoryCardStore();

    @Test
    @DisplayName("A valid answer is read")
    void parse_valid() {
        Optional<YgoprodeckVersion> version = YgoprodeckVersion.parse(
                "[{\"database_version\":\"148.34\",\"last_update\":\"2026-12-13 00:05:44\"}]");

        assertEquals(Optional.of(CURRENT), version);
    }

    @Test
    @DisplayName("An empty array, text that is not JSON and a missing field give nothing")
    void parse_invalid() {
        assertTrue(YgoprodeckVersion.parse("[]").isEmpty());
        assertTrue(YgoprodeckVersion.parse("<html>blocked</html>").isEmpty());
        assertTrue(YgoprodeckVersion.parse("[{\"database_version\":\"148.34\"}]").isEmpty());
    }

    @Test
    @DisplayName("Nothing stored: stale")
    void stale_nothingStored() {
        assertTrue(CURRENT.isNewerThan(null));
    }

    @Test
    @DisplayName("The same pair: not stale")
    void stale_samePair() {
        assertFalse(CURRENT.isNewerThan(new YgoprodeckVersion("148.34", "2026-12-13 00:05:44")));
    }

    @Test
    @DisplayName("A different version or a different date: stale")
    void stale_eitherDiffers() {
        assertTrue(CURRENT.isNewerThan(new YgoprodeckVersion("148.33", "2026-12-13 00:05:44")));
        assertTrue(CURRENT.isNewerThan(new YgoprodeckVersion("148.34", "2026-12-12 00:05:44")));
    }

    @Test
    @DisplayName("The pair recorded for a file is read back, and each file has its own")
    void store_roundTrip() {
        YgoprodeckVersionStore versions = new YgoprodeckVersionStore(() -> store);
        versions.record("cardinfo.json", CURRENT);

        YgoprodeckVersionStore reloaded = new YgoprodeckVersionStore(() -> store);
        assertEquals(CURRENT, reloaded.recorded("cardinfo.json"));
        assertNull(reloaded.recorded("archetypes.json"));
    }

    @Test
    @DisplayName("The last version seen is kept apart from the files' pairs")
    void store_lastSeen() {
        YgoprodeckVersionStore versions = new YgoprodeckVersionStore(() -> store);
        assertNull(versions.lastSeen());

        versions.recordLastSeen(CURRENT);

        assertEquals(CURRENT, new YgoprodeckVersionStore(() -> store).lastSeen());
        assertNull(versions.recorded("cardinfo.json"));
    }

    @Test
    @DisplayName("A stored value that is not a pair reads as nothing and is replaced at the next record")
    void store_damagedValue() {
        store.setMeta(StateKeys.VERSION_PREFIX + "cardinfo.json", "not a pair");
        YgoprodeckVersionStore versions = new YgoprodeckVersionStore(() -> store);
        assertNull(versions.recorded("cardinfo.json"));

        versions.record("cardinfo.json", CURRENT);

        assertEquals(CURRENT, new YgoprodeckVersionStore(() -> store).recorded("cardinfo.json"));
    }
}
