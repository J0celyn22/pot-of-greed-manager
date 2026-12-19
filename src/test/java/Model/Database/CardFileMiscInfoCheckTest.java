package Model.Database;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@code desktop_database_changes.md} B1 ({@code [S4-100]}): a held {@code cardinfo.json} downloaded before
 * {@code misc=yes} was asked has no {@code misc_info}; it is marked stale once so that it is downloaded again.
 *
 * <p>Partitions. File: with misc_info near the start; without; missing; empty.</p>
 */
class CardFileMiscInfoCheckTest {

    @TempDir
    Path folder;

    private Path write(String content) throws Exception {
        Path file = folder.resolve("cardinfo.json");
        Files.writeString(file, content, StandardCharsets.UTF_8);
        return file;
    }

    @Test
    @DisplayName("A card file with misc_info in its first card has it")
    void withMiscInfo() throws Exception {
        assertTrue(DataBaseUpdate.cardFileHasMiscInfo(write("{\"data\":[{\"id\":1,\"misc_info\":[{\"konami_id\":7}]}]}")));
    }

    @Test
    @DisplayName("A card file without misc_info does not")
    void withoutMiscInfo() throws Exception {
        assertFalse(DataBaseUpdate.cardFileHasMiscInfo(write("{\"data\":[{\"id\":1,\"name\":\"A\"}]}")));
    }

    @Test
    @DisplayName("A missing file does not (it is downloaded anyway)")
    void missingFile() {
        assertFalse(DataBaseUpdate.cardFileHasMiscInfo(folder.resolve("none.json")));
    }

    @Test
    @DisplayName("An empty file does not")
    void emptyFile() throws Exception {
        assertFalse(DataBaseUpdate.cardFileHasMiscInfo(write("")));
    }
}
