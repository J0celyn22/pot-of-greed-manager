package Model.CardsLists;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

/**
 * Decides whether the saved OuicheList may be used instead of a regeneration: only if none of its sources
 * (My Collection, the Decks and the Collections folder) changed after it, judged from the modification dates of
 * the files. Nothing is read from the files.
 */
public final class SavedOuicheListFreshness {

    private static final Logger logger = LoggerFactory.getLogger(SavedOuicheListFreshness.class);

    private SavedOuicheListFreshness() {
        /* static utility */
    }

    /**
     * @param savedFile the saved OuicheList
     * @param sources   the files and folders the list is computed from; a folder counts through the newest file
     *                  it contains, sub-folders included
     * @return {@code true} when the saved file exists and no source is newer; {@code false} when it does not
     * exist, when a source cannot be found, or when there is no source at all (nothing then proves that the
     * list is current)
     */
    public static boolean isUsable(Path savedFile, List<Path> sources) {
        if (savedFile == null || !Files.isRegularFile(savedFile) || sources == null || sources.isEmpty()) {
            return false;
        }
        try {
            long savedMillis = Files.getLastModifiedTime(savedFile).toMillis();
            for (Path source : sources) {
                if (source == null || !Files.exists(source)) {
                    logger.info("Saved OuicheList not used: source {} not found", source);
                    return false;
                }
                long sourceMillis = newestModification(source);
                if (sourceMillis > savedMillis) {
                    logger.info("Saved OuicheList not used: {} changed after it", source);
                    return false;
                }
            }
            return true;
        } catch (IOException exception) {
            logger.warn("Saved OuicheList not used: file dates cannot be read", exception);
            return false;
        }
    }

    private static long newestModification(Path source) throws IOException {
        if (!Files.isDirectory(source)) {
            return Files.getLastModifiedTime(source).toMillis();
        }
        long newest = Long.MIN_VALUE;
        try (Stream<Path> walk = Files.walk(source)) {
            for (Path path : (Iterable<Path>) walk.filter(Files::isRegularFile)::iterator) {
                newest = Math.max(newest, Files.getLastModifiedTime(path).toMillis());
            }
        }
        return newest;
    }
}
