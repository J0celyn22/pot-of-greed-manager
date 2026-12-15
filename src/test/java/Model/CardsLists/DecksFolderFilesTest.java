package Model.CardsLists;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * File operations behind renaming and deleting a Deck or Collection ({@code decks-and-collections.md}, "Points to
 * validate", 1, {@code [S4-88]}): the file follows the action, a never-saved item has no file, and the references to a
 * linked Deck in Collection files follow its rename or deletion.
 *
 * <p>Partitions. Source file: exists / missing. Target file: free / taken / only the case differs. Names: plain,
 * accented, containing a space, blank, null, with a path separator, ".." . Folder: given / null. Kind: Deck
 * ({@code .ydk}) / Collection ({@code .ytc}), including both kinds sharing a name. References: in the
 * {@code #Linked decks} section / elsewhere in the file (another section, a prefix of another name) / in no file / in
 * several files / in a group of several Decks / the only Deck of its group; file with a BOM.</p>
 */
class DecksFolderFilesTest {

    @TempDir
    Path folder;

    private Path create(String fileName, String... lines) throws IOException {
        Path file = folder.resolve(fileName);
        Files.write(file, List.of(lines));
        return file;
    }

    // ── Rename ───────────────────────────────────────────────────────────────

    @Test
    @DisplayName("Rename Deck: the file takes the new name and keeps its content")
    void renameDeck_existingFile_isMoved() throws IOException {
        create("Old.ydk", "#main", "111");

        assertEquals(DecksFolderFiles.Result.DONE, DecksFolderFiles.renameDeckFile(folder, "Old", "New"));

        assertFalse(Files.exists(folder.resolve("Old.ydk")));
        assertEquals(List.of("#main", "111"), Files.readAllLines(folder.resolve("New.ydk")));
    }

    @Test
    @DisplayName("Rename Collection: the .ytc file takes the new name")
    void renameCollection_existingFile_isMoved() throws IOException {
        create("Old.ytc", "111");

        assertEquals(DecksFolderFiles.Result.DONE, DecksFolderFiles.renameCollectionFile(folder, "Old", "New"));

        assertFalse(Files.exists(folder.resolve("Old.ytc")));
        assertTrue(Files.exists(folder.resolve("New.ytc")));
    }

    @Test
    @DisplayName("Rename Deck: a Collection with the same name is left alone")
    void renameDeck_sameNamedCollection_isUntouched() throws IOException {
        create("Hero.ydk", "#main");
        create("Hero.ytc", "111");

        DecksFolderFiles.renameDeckFile(folder, "Hero", "Villain");

        assertTrue(Files.exists(folder.resolve("Hero.ytc")));
        assertTrue(Files.exists(folder.resolve("Villain.ydk")));
    }

    @Test
    @DisplayName("Rename: a never-saved item has no file, nothing happens on disk")
    void rename_missingFile_isNoFile() {
        assertEquals(DecksFolderFiles.Result.NO_FILE, DecksFolderFiles.renameDeckFile(folder, "Ghost", "New"));
        assertEquals(DecksFolderFiles.Result.NO_FILE, DecksFolderFiles.renameCollectionFile(folder, "Ghost", "New"));
        assertFalse(Files.exists(folder.resolve("New.ydk")));
    }

    @Test
    @DisplayName("Rename: an existing target file is never overwritten")
    void rename_targetTaken_isRefusedAndBothFilesKept() throws IOException {
        create("Old.ydk", "#main", "111");
        create("New.ydk", "#main", "222");

        assertEquals(DecksFolderFiles.Result.TARGET_EXISTS, DecksFolderFiles.renameDeckFile(folder, "Old", "New"));

        assertEquals(List.of("#main", "111"), Files.readAllLines(folder.resolve("Old.ydk")));
        assertEquals(List.of("#main", "222"), Files.readAllLines(folder.resolve("New.ydk")));
    }

    @Test
    @DisplayName("Rename: only the case changes, the file still ends up with the new spelling")
    void rename_caseOnly_isDone() throws IOException {
        create("hero.ydk", "#main", "111");

        assertEquals(DecksFolderFiles.Result.DONE, DecksFolderFiles.renameDeckFile(folder, "hero", "Hero"));

        try (var entries = Files.list(folder)) {
            assertEquals(List.of("Hero.ydk"), entries.map(entry -> entry.getFileName().toString()).toList());
        }
    }

    @Test
    @DisplayName("Rename: accented names and names with spaces")
    void rename_accentsAndSpaces_areMoved() throws IOException {
        create("Dragon Œil.ydk", "#main");

        assertEquals(DecksFolderFiles.Result.DONE,
                DecksFolderFiles.renameDeckFile(folder, "Dragon Œil", "Éclair du Dragon"));

        assertTrue(Files.exists(folder.resolve("Éclair du Dragon.ydk")));
    }

    @Test
    @DisplayName("Rename: a new name that cannot be a file name is refused and nothing moves")
    void rename_unusableNewName_isFailed() throws IOException {
        create("Old.ydk", "#main");

        for (String badName : new String[]{null, "", "   ", "a/b", "a\\b", "..", "."}) {
            assertEquals(DecksFolderFiles.Result.FAILED, DecksFolderFiles.renameDeckFile(folder, "Old", badName),
                    "name: " + badName);
        }
        assertTrue(Files.exists(folder.resolve("Old.ydk")));
    }

    @Test
    @DisplayName("Rename: no folder configured, or an old name that cannot be a file, is NO_FILE")
    void rename_noFolderOrUnusableOldName_isNoFile() {
        assertEquals(DecksFolderFiles.Result.NO_FILE, DecksFolderFiles.renameDeckFile(null, "Old", "New"));
        assertEquals(DecksFolderFiles.Result.NO_FILE, DecksFolderFiles.renameDeckFile(folder, null, "New"));
        assertEquals(DecksFolderFiles.Result.NO_FILE, DecksFolderFiles.renameDeckFile(folder, "../x", "New"));
    }

    // ── Delete ───────────────────────────────────────────────────────────────

    @Test
    @DisplayName("Delete: the Deck file or the Collection file is removed, and only that one")
    void delete_existingFile_isRemoved() throws IOException {
        create("Hero.ydk", "#main");
        create("Hero.ytc", "111");

        assertEquals(DecksFolderFiles.Result.DONE, DecksFolderFiles.deleteDeckFile(folder, "Hero"));
        assertFalse(Files.exists(folder.resolve("Hero.ydk")));
        assertTrue(Files.exists(folder.resolve("Hero.ytc")));

        assertEquals(DecksFolderFiles.Result.DONE, DecksFolderFiles.deleteCollectionFile(folder, "Hero"));
        assertFalse(Files.exists(folder.resolve("Hero.ytc")));
    }

    @Test
    @DisplayName("Delete: a never-saved item, no folder or an unusable name is NO_FILE")
    void delete_noFile_isNoFile() {
        assertEquals(DecksFolderFiles.Result.NO_FILE, DecksFolderFiles.deleteDeckFile(folder, "Ghost"));
        assertEquals(DecksFolderFiles.Result.NO_FILE, DecksFolderFiles.deleteCollectionFile(folder, "Ghost"));
        assertEquals(DecksFolderFiles.Result.NO_FILE, DecksFolderFiles.deleteDeckFile(null, "Ghost"));
        assertEquals(DecksFolderFiles.Result.NO_FILE, DecksFolderFiles.deleteDeckFile(folder, ""));
        assertEquals(DecksFolderFiles.Result.NO_FILE, DecksFolderFiles.deleteDeckFile(folder, "../Hero"));
    }

    @Test
    @DisplayName("Existence checks follow the kind of file")
    void exists_followsKind() throws IOException {
        create("Hero.ydk", "#main");

        assertTrue(DecksFolderFiles.deckFileExists(folder, "Hero"));
        assertFalse(DecksFolderFiles.collectionFileExists(folder, "Hero"));
        assertFalse(DecksFolderFiles.deckFileExists(null, "Hero"));
        assertFalse(DecksFolderFiles.deckFileExists(folder, null));
    }

    // ── References to a linked Deck ──────────────────────────────────────────

    @Test
    @DisplayName("Reference rename: the line of the Deck changes in its group, the other lines are untouched")
    void renameReference_inGroup_changesOnlyThatLine() throws IOException {
        Path file = create("Col.ytc", "111", "#Linked decks", "A", "B", "##", "C", "#Archetypes", "Arch");

        assertEquals(1, DecksFolderFiles.renameLinkedDeckReference(folder, "B", "B2"));

        assertEquals(List.of("111", "#Linked decks", "A", "B2", "##", "C", "#Archetypes", "Arch"),
                Files.readAllLines(file));
    }

    @Test
    @DisplayName("Reference rename: several Collection files, only those naming the Deck are rewritten")
    void renameReference_severalFiles_countsRewrittenOnes() throws IOException {
        create("One.ytc", "#Linked decks", "A");
        create("Two.ytc", "#Linked decks", "A", "B");
        Path other = create("Three.ytc", "#Linked decks", "B");

        assertEquals(2, DecksFolderFiles.renameLinkedDeckReference(folder, "A", "A2"));

        assertEquals(List.of("#Linked decks", "A2"), Files.readAllLines(folder.resolve("One.ytc")));
        assertEquals(List.of("#Linked decks", "A2", "B"), Files.readAllLines(folder.resolve("Two.ytc")));
        assertEquals(List.of("#Linked decks", "B"), Files.readAllLines(other));
    }

    @Test
    @DisplayName("Reference rename: the same text outside the linked-Decks section, or only as a prefix, is kept")
    void renameReference_outsideSection_isKept() throws IOException {
        Path file = create("Col.ytc", "A", "#Not to add", "A", "#Linked decks", "A Long", "#Archetypes", "A");

        assertEquals(0, DecksFolderFiles.renameLinkedDeckReference(folder, "A", "Z"));

        assertEquals(List.of("A", "#Not to add", "A", "#Linked decks", "A Long", "#Archetypes", "A"),
                Files.readAllLines(file));
    }

    @Test
    @DisplayName("Reference rename: no match, a Global Collection and a missing folder change nothing")
    void renameReference_nothingToDo_returnsZero() throws IOException {
        create("Global.ytc", "#Global", "111");
        create("Col.ytc", "#Linked decks", "A");

        assertEquals(0, DecksFolderFiles.renameLinkedDeckReference(folder, "Nobody", "Z"));
        assertEquals(0, DecksFolderFiles.renameLinkedDeckReference(null, "A", "Z"));
        assertEquals(0, DecksFolderFiles.renameLinkedDeckReference(folder.resolve("missing"), "A", "Z"));
        assertEquals(List.of("#Global", "111"), Files.readAllLines(folder.resolve("Global.ytc")));
    }

    @Test
    @DisplayName("Reference rename: a file starting with a BOM keeps it and is still rewritten")
    void renameReference_withBom_keepsTheBom() throws IOException {
        Path file = create("Col.ytc", "﻿111", "#Linked decks", "A");

        assertEquals(1, DecksFolderFiles.renameLinkedDeckReference(folder, "A", "Z"));

        assertEquals(List.of("﻿111", "#Linked decks", "Z"), Files.readAllLines(file));
    }

    @Test
    @DisplayName("Reference removal: the line disappears and the Collection reloads without that Deck, no empty group")
    void removeReference_reloadHasNoEmptyDeck() throws Exception {
        Path file = create("Col.ytc", "#Linked decks", "A", "##", "B", "##", "C");
        create("A.ydk", "#main");
        create("C.ydk", "#main");

        assertEquals(1, DecksFolderFiles.removeLinkedDeckReference(folder, "B"));

        ThemeCollection reloaded = new ThemeCollection(file.toString());
        assertEquals(2, reloaded.getLinkedDecks().size());
        assertEquals("A", reloaded.getLinkedDecks().get(0).get(0).getName());
        assertEquals("C", reloaded.getLinkedDecks().get(1).get(0).getName());
    }

    @Test
    @DisplayName("Reference removal: the Deck was the only one of its Collection")
    void removeReference_onlyDeck_leavesNoLinkedDeck() throws Exception {
        Path file = create("Col.ytc", "111", "#Linked decks", "A");

        DecksFolderFiles.removeLinkedDeckReference(folder, "A");

        assertTrue(new ThemeCollection(file.toString()).getLinkedDecks().isEmpty());
    }

    @Test
    @DisplayName("Reference rename: the Collection reloads with the Deck under its new name and its content")
    void renameReference_reloadFindsTheRenamedDeck() throws Exception {
        Path file = create("Col.ytc", "#Linked decks", "A");
        create("A.ydk", "#main", "111");

        DecksFolderFiles.renameDeckFile(folder, "A", "B");
        DecksFolderFiles.renameLinkedDeckReference(folder, "A", "B");

        ThemeCollection reloaded = new ThemeCollection(file.toString());
        assertEquals("B", reloaded.getLinkedDecks().get(0).get(0).getName());
    }
}
