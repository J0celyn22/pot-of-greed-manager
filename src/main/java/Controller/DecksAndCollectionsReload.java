package Controller;

/**
 * The Load button of the Decks and Collections tab: reloads the folder from disk, replacing what is in memory
 * ({@code decks-and-collections.md}, "Points to validate", 3, {@code [S4-89]}). The caller asks for a confirmation
 * first when {@link #hasUnsavedChanges()} is true.
 */
public final class DecksAndCollectionsReload {

    private DecksAndCollectionsReload() {
    }

    /**
     * Tells whether a reload would discard unsaved changes.
     *
     * @return true when a Deck or Collection has been modified since it was loaded or saved
     */
    public static boolean hasUnsavedChanges() {
        return CollectionStateTracker.isAnyDeckOrCollectionDirty();
    }

    /**
     * Reads the Decks and Collections folder again, replaces the loaded list and the unsaved marks, clears the
     * selection (it holds elements of the former list) and regenerates the OuicheList when it already exists. When the
     * folder cannot be read, nothing changes.
     *
     * @throws Exception if no folder is configured or it cannot be read
     */
    public static void reload() throws Exception {
        CollectionFileIO.reloadDecksAndCollectionsDirectory();
        SelectionManager.clearSelection();
        UserInterfaceFunctions.triggerTabDirtyIndicatorUpdate();
        OuicheListRegeneration.regenerateIfGenerated("Decks and Collections reloaded");
    }
}
