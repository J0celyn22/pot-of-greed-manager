package Model.Database;

import Model.Database.Store.CardStore;
import Model.Database.Store.InMemoryCardStore;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@code card-database.md} sections 3 and 5 ({@code [S4-93]}): the update state lives in the card store; the files of the
 * earlier versions ({@code versions.json}, {@code revision.txt}, {@code invalidated_paths.txt},
 * {@code not_found_cache.json}) are imported once and then left alone.
 *
 * <p>Partitions. Files: all present; none present; a damaged versions file; a not-found file in the old timestamp format
 * (not an answer). Run: first; second (nothing is read again).</p>
 */
class LegacyStateImportTest {

    @TempDir
    Path folder;

    private void write(String relativePath, String content) throws IOException {
        Path file = folder.resolve(relativePath);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
    }

    @Test
    @DisplayName("The four state files are imported once into the store")
    void allFiles_areImported() throws IOException {
        write("ygoprodeck/versions.json", "{\"cardinfo.json\":{\"database_version\":\"148.34\",\"last_update\":\"2026-12-13 00:05:44\"},"
                + "\"_lastSeen\":{\"database_version\":\"148.35\",\"last_update\":\"2026-12-14 00:00:00\"}}");
        write("ygoresources/revision.txt", "33650\n");
        write("ygoresources/invalidated_paths.txt", "a.json\n\nb.json\n");
        write("ygoprodeck/konamiId/not_found_cache.json", "{\"9248\":\"148.34\",\"9249\":1766000000000}");
        CardStore store = new InMemoryCardStore();

        LegacyStateImport.run(store, folder);

        assertEquals(new YgoprodeckVersion("148.34", "2026-12-13 00:05:44"),
                new YgoprodeckVersionStore(() -> store).recorded("cardinfo.json"));
        assertEquals(new YgoprodeckVersion("148.35", "2026-12-14 00:00:00"),
                new YgoprodeckVersionStore(() -> store).lastSeen());
        assertEquals("33650", store.meta(StateKeys.REVISION));
        assertEquals("a.json\nb.json", store.meta(StateKeys.STALE_PATHS));
        assertEquals(Map.of("9248", "148.34"), store.loadNegatives(), "an old timestamp is not an answer");
    }

    @Test
    @DisplayName("A second run reads nothing: the store wins over the files")
    void secondRun_changesNothing() throws IOException {
        write("ygoresources/revision.txt", "10");
        CardStore store = new InMemoryCardStore();
        LegacyStateImport.run(store, folder);
        store.setMeta(StateKeys.REVISION, "20");
        write("ygoresources/revision.txt", "30");

        LegacyStateImport.run(store, folder);

        assertEquals("20", store.meta(StateKeys.REVISION));
    }

    @Test
    @DisplayName("No file and a damaged versions file import nothing and do not fail")
    void missingOrDamaged_importNothing() throws IOException {
        write("ygoprodeck/versions.json", "not json");
        CardStore store = new InMemoryCardStore();

        LegacyStateImport.run(store, folder);

        assertNull(store.meta(StateKeys.REVISION));
        assertNull(store.meta(StateKeys.STALE_PATHS));
        assertTrue(store.loadNegatives().isEmpty());
        assertEquals("1", store.meta(StateKeys.LEGACY_IMPORTED));
    }
}
