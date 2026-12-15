package View;

import Controller.CollectionFileIO;
import Controller.DecksFolderActions;
import Model.CardsLists.Deck;
import Model.CardsLists.DecksAndCollectionsList;
import Model.CardsLists.ThemeCollection;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;

import java.nio.file.Path;

/**
 * Prompts around renaming and removing a Deck or Collection together with its file: a confirmation before a file is
 * deleted, and a message when the file operation fails (then nothing has changed).
 */
final class DecksFolderUi {

    private DecksFolderUi() {
    }

    private static Path currentFolder() {
        return CollectionFileIO.folderPath == null ? null : CollectionFileIO.folderPath.toPath();
    }

    /**
     * Asks for confirmation when needed, then removes the Deck and its file.
     *
     * @return true when the Deck was removed
     */
    static boolean removeDeck(Deck deck, DecksAndCollectionsList list) {
        Path folder = currentFolder();
        boolean hasFile = DecksFolderActions.hasFile(deck, folder);
        if (hasFile) {
            if (!NavigationContextMenuBuilder.confirmWithCustomMessage(
                    "Do you really want to remove this Deck?\nIts file \"" + deck.getName() + ".ydk\" will be deleted.")) {
                return false;
            }
        } else if (!NavigationContextMenuBuilder.isDeckEmpty(deck) && !NavigationContextMenuBuilder.confirmRemoval("Deck")) {
            return false;
        }
        if (DecksFolderActions.removeDeck(deck, list, folder)) {
            return true;
        }
        showFailure("The file \"" + deck.getName() + ".ydk\" could not be deleted. Nothing was changed.");
        return false;
    }

    /**
     * Asks for confirmation when needed, then removes the Collection and its file; its linked Decks stay as
     * standalone Decks with their files.
     *
     * @return true when the Collection was removed
     */
    static boolean removeCollection(ThemeCollection collection, DecksAndCollectionsList list) {
        Path folder = currentFolder();
        boolean hasFile = DecksFolderActions.hasFile(collection, folder);
        if (hasFile) {
            String message = "Do you really want to remove this Collection?\nIts file \"" + collection.getName()
                    + ".ytc\" will be deleted.";
            if (hasLinkedDecks(collection)) {
                message += "\nIts linked Decks stay as standalone Decks.";
            }
            if (!NavigationContextMenuBuilder.confirmWithCustomMessage(message)) {
                return false;
            }
        } else if (!NavigationContextMenuBuilder.isCollectionEmpty(collection)
                && !NavigationContextMenuBuilder.confirmRemoval("Collection")) {
            return false;
        }
        if (DecksFolderActions.removeCollection(collection, list, folder)) {
            return true;
        }
        showFailure("The file \"" + collection.getName() + ".ytc\" could not be deleted. Nothing was changed.");
        return false;
    }

    /**
     * Renames a Deck or Collection together with its file.
     *
     * @return true when the item was renamed
     */
    static boolean rename(Object modelObject, String newName) {
        Path folder = currentFolder();
        boolean renamed = false;
        String extension = "";
        String oldName = "";
        if (modelObject instanceof Deck deck) {
            oldName = deck.getName();
            extension = ".ydk";
            renamed = DecksFolderActions.renameDeck(deck, newName, folder);
        } else if (modelObject instanceof ThemeCollection collection) {
            oldName = collection.getName();
            extension = ".ytc";
            renamed = DecksFolderActions.renameCollection(collection, newName, folder);
        }
        if (!renamed) {
            showFailure("The file \"" + oldName + extension + "\" could not be renamed to \"" + newName + extension
                    + "\". Nothing was changed.");
        }
        return renamed;
    }

    private static boolean hasLinkedDecks(ThemeCollection collection) {
        return Model.CardsLists.GlobalCollectionSwitch.hasLinkedDecks(collection);
    }

    private static void showFailure(String message) {
        Alert alert = new Alert(Alert.AlertType.WARNING, message, ButtonType.OK);
        alert.setHeaderText(null);
        alert.showAndWait();
    }
}
