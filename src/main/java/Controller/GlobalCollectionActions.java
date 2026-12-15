package Controller;

import Model.CardsLists.GlobalCollectionSwitch;
import Model.CardsLists.ThemeCollection;

/**
 * Interface action that makes a Collection Global or regular. The change is a structural edit: the Collection
 * is marked unsaved and, when the OuicheList has already been generated, it is regenerated in full.
 */
public final class GlobalCollectionActions {

    private GlobalCollectionActions() {
    }

    /**
     * Switches the Collection to the other kind.
     *
     * @param collection the Collection to switch
     * @return true when the Collection changed, false when the change was refused
     */
    public static boolean toggle(ThemeCollection collection) {
        GlobalCollectionSwitch.Outcome outcome = collection.isGlobal()
                ? GlobalCollectionSwitch.makeRegular(collection)
                : GlobalCollectionSwitch.makeGlobal(collection);
        if (outcome != GlobalCollectionSwitch.Outcome.CHANGED) {
            return false;
        }
        UserInterfaceFunctions.markDirty(collection);
        UserInterfaceFunctions.triggerTabDirtyIndicatorUpdate();
        OuicheListRegeneration.regenerateIfGenerated("Global change");
        return true;
    }
}
