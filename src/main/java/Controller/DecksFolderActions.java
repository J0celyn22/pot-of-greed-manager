package Controller;

import Model.CardsLists.Deck;
import Model.CardsLists.DecksAndCollectionsList;
import Model.CardsLists.DecksFolderFiles;
import Model.CardsLists.ThemeCollection;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Renames and removes Decks and Collections together with their files
 * ({@code decks-and-collections.md}, "Points to validate", 1): the file follows immediately, a never-saved item has
 * no file to change, and a failed file operation leaves the model untouched.
 *
 * <p>Renaming a linked Deck also updates its reference in the Collection files that name it. Removing a Collection
 * deletes its file only: its linked Decks keep their files and become standalone Decks.</p>
 */
public final class DecksFolderActions {

    private DecksFolderActions() {
    }

    /**
     * Renames a Deck and its file.
     *
     * @param deck    the Deck to rename
     * @param newName the new name
     * @param folder  the Decks and Collections folder, or null when none is configured
     * @return true when the Deck was renamed, false when the file could not be renamed (nothing changed)
     */
    public static boolean renameDeck(Deck deck, String newName, Path folder) {
        String oldName = deck.getName();
        DecksFolderFiles.Result result = DecksFolderFiles.renameDeckFile(folder, oldName, newName);
        if (result == DecksFolderFiles.Result.FAILED || result == DecksFolderFiles.Result.TARGET_EXISTS) {
            return false;
        }
        deck.setName(newName);
        if (result == DecksFolderFiles.Result.DONE) {
            DecksFolderFiles.renameLinkedDeckReference(folder, oldName, newName);
        }
        return true;
    }

    /**
     * Renames a Collection and its file.
     *
     * @param collection the Collection to rename
     * @param newName    the new name
     * @param folder     the Decks and Collections folder, or null when none is configured
     * @return true when the Collection was renamed, false when the file could not be renamed (nothing changed)
     */
    public static boolean renameCollection(ThemeCollection collection, String newName, Path folder) {
        DecksFolderFiles.Result result =
                DecksFolderFiles.renameCollectionFile(folder, collection.getName(), newName);
        if (result == DecksFolderFiles.Result.FAILED || result == DecksFolderFiles.Result.TARGET_EXISTS) {
            return false;
        }
        collection.setName(newName);
        return true;
    }

    /**
     * Tells whether removing the Deck deletes a file.
     *
     * @param deck   the Deck
     * @param folder the Decks and Collections folder, or null when none is configured
     * @return true when the Deck has a file on disk
     */
    public static boolean hasFile(Deck deck, Path folder) {
        return DecksFolderFiles.deckFileExists(folder, deck.getName());
    }

    /**
     * Tells whether removing the Collection deletes a file.
     *
     * @param collection the Collection
     * @param folder     the Decks and Collections folder, or null when none is configured
     * @return true when the Collection has a file on disk
     */
    public static boolean hasFile(ThemeCollection collection, Path folder) {
        return DecksFolderFiles.collectionFileExists(folder, collection.getName());
    }

    /**
     * Removes a Deck, standalone or linked, and deletes its file and its references in Collection files.
     *
     * @param deck   the Deck to remove
     * @param list   the loaded Decks and Collections
     * @param folder the Decks and Collections folder, or null when none is configured
     * @return true when the Deck was removed, false when its file could not be deleted (nothing changed)
     */
    public static boolean removeDeck(Deck deck, DecksAndCollectionsList list, Path folder) {
        DecksFolderFiles.Result result = DecksFolderFiles.deleteDeckFile(folder, deck.getName());
        if (result == DecksFolderFiles.Result.FAILED) {
            return false;
        }
        if (result == DecksFolderFiles.Result.DONE) {
            DecksFolderFiles.removeLinkedDeckReference(folder, deck.getName());
        }
        NavigationDragDrop.removeDeckFromModel(deck, list);
        return true;
    }

    /**
     * Removes a Collection and deletes its file. Its linked Decks become standalone Decks, appended after the
     * existing ones in their order, and keep their files.
     *
     * @param collection the Collection to remove
     * @param list       the loaded Decks and Collections
     * @param folder     the Decks and Collections folder, or null when none is configured
     * @return true when the Collection was removed, false when its file could not be deleted (nothing changed)
     */
    public static boolean removeCollection(ThemeCollection collection, DecksAndCollectionsList list, Path folder) {
        if (DecksFolderFiles.deleteCollectionFile(folder, collection.getName()) == DecksFolderFiles.Result.FAILED) {
            return false;
        }
        if (list.getDecks() == null) {
            list.setDecks(new ArrayList<>());
        }
        if (collection.getLinkedDecks() != null) {
            for (List<Deck> group : collection.getLinkedDecks()) {
                if (group != null) {
                    list.getDecks().addAll(group);
                }
            }
        }
        collection.setLinkedDecks(new ArrayList<>());
        if (list.getCollections() != null) {
            list.getCollections().remove(collection);
        }
        return true;
    }
}
