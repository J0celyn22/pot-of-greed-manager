package Controller;

import Model.CardsLists.GlobalCollectionSwitch;
import Model.CardsLists.OuicheList;
import Model.CardsLists.ThemeCollection;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Interface action that makes a Collection Global or regular. The change is a structural edit: the Collection
 * is marked unsaved and, when the OuicheList has already been generated, it is regenerated in full.
 */
public final class GlobalCollectionActions {

    private static final Logger logger = LoggerFactory.getLogger(GlobalCollectionActions.class);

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
        if (outcome == GlobalCollectionSwitch.Outcome.REFUSED_HAS_LINKED_DECKS) {
            showRefusal(collection);
            return false;
        }
        if (outcome == GlobalCollectionSwitch.Outcome.UNCHANGED) {
            return false;
        }
        UserInterfaceFunctions.markDirty(collection);
        UserInterfaceFunctions.triggerTabDirtyIndicatorUpdate();
        regenerateOuicheListIfGenerated();
        return true;
    }

    private static void regenerateOuicheListIfGenerated() {
        if (!OuicheList.isGenerated()) {
            return;
        }
        try {
            OuicheList.setDetailedOuicheList(OuicheList.createDetailedOuicheList(
                    OuicheList.getMyCardsCollection(), CollectionStateTracker.getDecksList()));
            CollectionStateTracker.markOuicheListDirty();
            UserInterfaceFunctions.triggerTabDirtyIndicatorUpdate();
            UserInterfaceFunctions.refreshOuicheListView();
        } catch (Exception exception) {
            logger.error("Global change: the OuicheList could not be regenerated", exception);
        }
    }

    private static void showRefusal(ThemeCollection collection) {
        Alert alert = new Alert(Alert.AlertType.INFORMATION,
                "\"" + collection.getName() + "\" has linked Decks and a Global Collection has none."
                        + "\n\nUnlink or remove its Decks first.",
                ButtonType.OK);
        alert.setTitle("Make Global Collection");
        alert.setHeaderText("This Collection cannot become Global");
        alert.showAndWait();
    }
}
