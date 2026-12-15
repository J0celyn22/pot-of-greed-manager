package Model.CardsLists;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * File operations on the Decks and Collections folder: a Deck is the file {@code <name>.ydk}, a Collection the
 * file {@code <name>.ytc}, and a Collection file names its linked Decks, one per line, in its
 * {@code #Linked decks} section. Renaming or deleting a Deck or Collection must follow on disk
 * ({@code decks-and-collections.md}, "Points to validate", 1).
 */
public final class DecksFolderFiles {

    private static final Logger logger = LoggerFactory.getLogger(DecksFolderFiles.class);

    private static final String DECK_EXTENSION = ".ydk";
    private static final String COLLECTION_EXTENSION = ".ytc";
    private static final String LINKED_DECKS_MARKER = "#Linked decks";
    private static final String GROUP_SEPARATOR = "##";

    private DecksFolderFiles() {
    }

    /**
     * Tells whether the Deck file exists.
     *
     * @param folder the Decks and Collections folder
     * @param name   the Deck name
     * @return true when {@code <name>.ydk} exists in the folder
     */
    public static boolean deckFileExists(Path folder, String name) {
        return fileExists(folder, name, DECK_EXTENSION);
    }

    /**
     * Tells whether the Collection file exists.
     *
     * @param folder the Decks and Collections folder
     * @param name   the Collection name
     * @return true when {@code <name>.ytc} exists in the folder
     */
    public static boolean collectionFileExists(Path folder, String name) {
        return fileExists(folder, name, COLLECTION_EXTENSION);
    }

    /**
     * Renames the Deck file.
     *
     * @param folder  the Decks and Collections folder
     * @param oldName the current Deck name
     * @param newName the new Deck name
     * @return the outcome, see {@link Result}
     */
    public static Result renameDeckFile(Path folder, String oldName, String newName) {
        return renameFile(folder, oldName, newName, DECK_EXTENSION);
    }

    /**
     * Renames the Collection file.
     *
     * @param folder  the Decks and Collections folder
     * @param oldName the current Collection name
     * @param newName the new Collection name
     * @return the outcome, see {@link Result}
     */
    public static Result renameCollectionFile(Path folder, String oldName, String newName) {
        return renameFile(folder, oldName, newName, COLLECTION_EXTENSION);
    }

    /**
     * Deletes the Deck file.
     *
     * @param folder the Decks and Collections folder
     * @param name   the Deck name
     * @return the outcome, see {@link Result}
     */
    public static Result deleteDeckFile(Path folder, String name) {
        return deleteFile(folder, name, DECK_EXTENSION);
    }

    /**
     * Deletes the Collection file.
     *
     * @param folder the Decks and Collections folder
     * @param name   the Collection name
     * @return the outcome, see {@link Result}
     */
    public static Result deleteCollectionFile(Path folder, String name) {
        return deleteFile(folder, name, COLLECTION_EXTENSION);
    }

    /**
     * Replaces, in every Collection file of the folder, the line naming the Deck {@code oldName} in the
     * {@code #Linked decks} section by {@code newName}.
     *
     * @param folder  the Decks and Collections folder
     * @param oldName the former Deck name
     * @param newName the new Deck name
     * @return the number of Collection files rewritten
     */
    public static int renameLinkedDeckReference(Path folder, String oldName, String newName) {
        return rewriteLinkedDeckReferences(folder, oldName, newName);
    }

    /**
     * Removes, from every Collection file of the folder, the line naming the Deck {@code name} in the
     * {@code #Linked decks} section.
     *
     * @param folder the Decks and Collections folder
     * @param name   the Deck name
     * @return the number of Collection files rewritten
     */
    public static int removeLinkedDeckReference(Path folder, String name) {
        return rewriteLinkedDeckReferences(folder, name, null);
    }

    private static boolean isUsableName(String name) {
        return name != null
                && !name.isBlank()
                && name.indexOf('/') < 0
                && name.indexOf('\\') < 0
                && !".".equals(name)
                && !"..".equals(name);
    }

    private static boolean fileExists(Path folder, String name, String extension) {
        return folder != null && isUsableName(name) && Files.isRegularFile(folder.resolve(name + extension));
    }

    private static Result renameFile(Path folder, String oldName, String newName, String extension) {
        if (folder == null || !isUsableName(oldName)) {
            return Result.NO_FILE;
        }
        if (!isUsableName(newName)) {
            return Result.FAILED;
        }
        Path source = folder.resolve(oldName + extension);
        Path target = folder.resolve(newName + extension);
        if (!Files.isRegularFile(source)) {
            return Result.NO_FILE;
        }
        try {
            boolean onlyCaseChanges = oldName.equalsIgnoreCase(newName);
            if (Files.exists(target) && !(onlyCaseChanges && Files.isSameFile(source, target))) {
                return Result.TARGET_EXISTS;
            }
            if (onlyCaseChanges) {
                // On a case-insensitive file system a direct move onto the same file does nothing.
                Path temporary = folder.resolve(oldName + extension + ".renaming");
                Files.move(source, temporary);
                Files.move(temporary, target);
            } else {
                Files.move(source, target);
            }
            return Result.DONE;
        } catch (IOException exception) {
            logger.error("Could not rename '{}' to '{}'", source, target, exception);
            return Result.FAILED;
        }
    }

    private static Result deleteFile(Path folder, String name, String extension) {
        if (folder == null || !isUsableName(name)) {
            return Result.NO_FILE;
        }
        Path file = folder.resolve(name + extension);
        if (!Files.isRegularFile(file)) {
            return Result.NO_FILE;
        }
        try {
            Files.delete(file);
            return Result.DONE;
        } catch (IOException exception) {
            logger.error("Could not delete '{}'", file, exception);
            return Result.FAILED;
        }
    }

    private static int rewriteLinkedDeckReferences(Path folder, String deckName, String replacement) {
        if (folder == null || !isUsableName(deckName) || !Files.isDirectory(folder)) {
            return 0;
        }
        List<Path> collectionFiles;
        try (Stream<Path> entries = Files.list(folder)) {
            collectionFiles = entries
                    .filter(entry -> entry.getFileName().toString().endsWith(COLLECTION_EXTENSION))
                    .filter(Files::isRegularFile)
                    .toList();
        } catch (IOException exception) {
            logger.error("Could not list '{}'", folder, exception);
            return 0;
        }
        int rewritten = 0;
        for (Path collectionFile : collectionFiles) {
            if (rewriteOneFile(collectionFile, deckName, replacement)) {
                rewritten++;
            }
        }
        return rewritten;
    }

    private static boolean rewriteOneFile(Path collectionFile, String deckName, String replacement) {
        try {
            List<String> lines = Files.readAllLines(collectionFile);
            List<String> result = new ArrayList<>(lines.size());
            boolean inLinkedDecks = false;
            boolean changed = false;
            for (String line : lines) {
                if (LINKED_DECKS_MARKER.equals(line)) {
                    inLinkedDecks = true;
                } else if (inLinkedDecks && line.startsWith("#") && !GROUP_SEPARATOR.equals(line)) {
                    inLinkedDecks = false;
                } else if (inLinkedDecks && deckName.equals(line)) {
                    changed = true;
                    if (replacement == null) {
                        continue;
                    }
                    result.add(replacement);
                    continue;
                }
                result.add(line);
            }
            if (changed) {
                Files.write(collectionFile, result);
            }
            return changed;
        } catch (IOException exception) {
            logger.error("Could not update the linked Decks of '{}'", collectionFile, exception);
            return false;
        }
    }

    /**
     * Result of a file operation.
     */
    public enum Result {
        /**
         * The file was renamed or deleted.
         */
        DONE,
        /**
         * No file to change: never saved, no folder configured, or a name that cannot be a file name.
         */
        NO_FILE,
        /**
         * The target of a rename already exists as another file.
         */
        TARGET_EXISTS,
        /**
         * The new name cannot be a file name, or the operation failed.
         */
        FAILED
    }
}
