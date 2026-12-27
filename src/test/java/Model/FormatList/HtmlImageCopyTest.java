package Model.FormatList;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

/**
 * An export copies a card image only when the exported one is missing or outdated.
 */
class HtmlImageCopyTest {

    private static final FileTime OLD = FileTime.from(Instant.parse("2026-01-01T00:00:00Z"));
    private static final FileTime RECENT = FileTime.from(Instant.parse("2026-06-01T00:00:00Z"));

    @TempDir
    Path folder;

    private Path image(String name, String content, FileTime modified) throws IOException {
        Path path = Files.writeString(folder.resolve(name), content);
        Files.setLastModifiedTime(path, modified);
        return path;
    }

    @Test
    void missingImageIsCopied() throws IOException {
        Path source = image("source", "abc", OLD);
        Path target = folder.resolve("target");

        assertTrue(HtmlGenerator.copyImageIfOutdated(source, target));
        assertEquals("abc", Files.readString(target));
    }

    @Test
    void sameSizeAndNotOlderIsKept() throws IOException {
        Path source = image("source", "abc", OLD);

        assertFalse(HtmlGenerator.copyImageIfOutdated(source, image("same-date", "xyz", OLD)));
        assertFalse(HtmlGenerator.copyImageIfOutdated(source, image("newer", "xyz", RECENT)));
    }

    @Test
    void differentSizeIsCopiedAgain() throws IOException {
        Path source = image("source", "abcd", OLD);
        Path target = image("target", "xyz", RECENT);

        assertTrue(HtmlGenerator.copyImageIfOutdated(source, target));
        assertEquals("abcd", Files.readString(target));
    }

    @Test
    void olderImageOfTheSameSizeIsCopiedAgain() throws IOException {
        Path source = image("source", "abc", RECENT);
        Path target = image("target", "xyz", OLD);

        assertTrue(HtmlGenerator.copyImageIfOutdated(source, target));
        assertEquals("abc", Files.readString(target));
    }
}
