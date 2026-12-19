package Model.Database;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@code desktop_database_changes.md} A6 ({@code [S4-93]}): a "not found" answer is kept until the source changes: it is keyed
 * with the ygoprodeck {@code database_version}, a new version allows one more try, a manifest naming the Konami ID clears it,
 * and there is no timer.
 *
 * <p>Partitions. Same version; new version; cleared by id; cleared entirely; persisted; old format (timestamps, from the
 * 7-day timer); no version known yet.</p>
 */
class NotFoundAnswersTest {

    @TempDir
    Path folder;

    private String version = "148.34";

    private NotFoundAnswers answers() {
        return new NotFoundAnswers(folder.resolve("not_found.json"), () -> version);
    }

    @Test
    @DisplayName("An answer stays for the same version, however old it is")
    void sameVersion_stays() {
        NotFoundAnswers answers = answers();
        answers.markAsNotFound(9248);

        assertTrue(answers.isKnownNotFound(9248));
        assertFalse(answers.isKnownNotFound(1));
    }

    @Test
    @DisplayName("A new version allows one more try")
    void newVersion_allowsAnotherTry() {
        NotFoundAnswers answers = answers();
        answers.markAsNotFound(9248);

        version = "148.35";

        assertFalse(answers.isKnownNotFound(9248));
    }

    @Test
    @DisplayName("A manifest naming the Konami ID clears its answer; the others stay")
    void clearedByManifest() {
        NotFoundAnswers answers = answers();
        answers.markAsNotFound(9248);
        answers.markAsNotFound(9249);

        answers.clear(java.util.Set.of(9248));

        assertFalse(answers.isKnownNotFound(9248));
        assertTrue(answers.isKnownNotFound(9249));
    }

    @Test
    @DisplayName("clearAll forgets every answer")
    void clearAll() {
        NotFoundAnswers answers = answers();
        answers.markAsNotFound(9248);

        answers.clearAll();

        assertFalse(answers.isKnownNotFound(9248));
        assertEquals(0, answers.size());
    }

    @Test
    @DisplayName("The answers survive a restart")
    void persisted() {
        answers().markAsNotFound(9248);

        assertTrue(answers().isKnownNotFound(9248));
    }

    @Test
    @DisplayName("An entry of the old format (a timestamp) is not an answer")
    void oldFormat_isIgnored() throws Exception {
        Files.writeString(folder.resolve("not_found.json"), "{\"9248\": 1766000000000}");

        assertFalse(answers().isKnownNotFound(9248));
    }

    @Test
    @DisplayName("Without a known version nothing is recorded as an answer (the next run will ask again)")
    void noVersion_nothingKept() {
        version = null;
        NotFoundAnswers answers = answers();

        answers.markAsNotFound(9248);

        assertFalse(answers.isKnownNotFound(9248));
    }
}
