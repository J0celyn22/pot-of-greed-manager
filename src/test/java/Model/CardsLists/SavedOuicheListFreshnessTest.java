package Model.CardsLists;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * When the saved OuicheList may be used instead of a regeneration ({@code ouichelist.md}, point 4, {@code [S4-79]}):
 * only if none of My Collection (a file), the Decks and the Collections (a folder, searched in its sub-folders) and
 * the saved file's own sources changed after it, judged from the files' modification dates; no saved file, or a
 * source that cannot be found, means it is not usable.
 *
 * <p>Partitions. Saved file: absent / older than a source / newer than every source / same date as the newest
 * source (usable: nothing changed after it). Sources: a file / a folder with files in sub-folders (newest counts) /
 * an empty folder / a missing path / no source at all (not usable: nothing proves the list is current).</p>
 */
class SavedOuicheListFreshnessTest {

    @TempDir
    Path folder;

    private Path file(String relativePath, long modifiedMillis) throws Exception {
        Path path = folder.resolve(relativePath);
        Files.createDirectories(path.getParent());
        Files.writeString(path, "x");
        path.toFile().setLastModified(modifiedMillis);
        return path;
    }

    @Test
    @DisplayName("Usable when the saved file is newer than every source")
    void newerThanEverySource() throws Exception {
        Path collection = file("collection.ytc", 1_000_000L);
        Path decks = file("decks/Hero/deck.ydk", 2_000_000L).getParent().getParent();
        Path saved = file("OuicheListDetailed.txt", 3_000_000L);

        assertTrue(SavedOuicheListFreshness.isUsable(saved, Arrays.asList(collection, decks)));
    }

    @Test
    @DisplayName("Not usable when My Collection changed after the saved file")
    void collectionNewer() throws Exception {
        Path saved = file("OuicheListDetailed.txt", 1_000_000L);
        Path collection = file("collection.ytc", 2_000_000L);

        assertFalse(SavedOuicheListFreshness.isUsable(saved, Collections.singletonList(collection)));
    }

    @Test
    @DisplayName("Not usable when a file deep in the Decks folder changed after the saved file")
    void deckInSubFolderNewer() throws Exception {
        Path saved = file("OuicheListDetailed.txt", 2_000_000L);
        file("decks/old.ydk", 1_000_000L);
        Path decks = file("decks/Hero/Sub/new.ydk", 3_000_000L).getParent().getParent().getParent();

        assertFalse(SavedOuicheListFreshness.isUsable(saved, Collections.singletonList(decks)));
    }

    @Test
    @DisplayName("Usable when the newest source has exactly the saved file's date")
    void sameDate() throws Exception {
        Path collection = file("collection.ytc", 2_000_000L);
        Path saved = file("OuicheListDetailed.txt", 2_000_000L);

        assertTrue(SavedOuicheListFreshness.isUsable(saved, Collections.singletonList(collection)));
    }

    @Test
    @DisplayName("Not usable: no saved file, a missing source, or no source at all")
    void missingThings() throws Exception {
        Path collection = file("collection.ytc", 1_000_000L);
        Path saved = file("OuicheListDetailed.txt", 2_000_000L);

        assertFalse(SavedOuicheListFreshness.isUsable(folder.resolve("absent.txt"),
                Collections.singletonList(collection)));
        assertFalse(SavedOuicheListFreshness.isUsable(saved, Collections.singletonList(folder.resolve("nowhere"))));
        assertFalse(SavedOuicheListFreshness.isUsable(saved, Collections.emptyList()));
        assertFalse(SavedOuicheListFreshness.isUsable(saved, Collections.singletonList(null)));
    }

    @Test
    @DisplayName("An empty Decks folder is a source that did not change")
    void emptyFolder() throws Exception {
        Path saved = file("OuicheListDetailed.txt", 2_000_000L);
        Path decks = Files.createDirectories(folder.resolve("decks"));
        decks.toFile().setLastModified(1_000_000L);

        assertTrue(SavedOuicheListFreshness.isUsable(saved, Collections.singletonList(decks)));
    }
}
