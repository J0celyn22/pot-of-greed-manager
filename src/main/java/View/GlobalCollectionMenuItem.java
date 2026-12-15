package View;

import Controller.GlobalCollectionActions;
import Model.CardsLists.GlobalCollectionSwitch;
import Model.CardsLists.ThemeCollection;
import javafx.scene.control.MenuItem;

/**
 * Context-menu entry of a Collection that makes it Global or regular again. The label follows the current kind.
 * The entry is hidden on a regular Collection with linked Decks, which cannot become Global.
 */
final class GlobalCollectionMenuItem {

    static final String MAKE_GLOBAL_LABEL = "Make Global Collection";
    static final String MAKE_REGULAR_LABEL = "Make regular Collection";

    private GlobalCollectionMenuItem() {
    }

    static String labelFor(ThemeCollection collection) {
        return collection.isGlobal() ? MAKE_REGULAR_LABEL : MAKE_GLOBAL_LABEL;
    }

    static MenuItem create(ThemeCollection collection) {
        MenuItem menuItem = NavigationContextMenuBuilder.makeActionItem(labelFor(collection), () -> {
            if (GlobalCollectionActions.toggle(collection)) {
                NavigationContextMenuBuilder.refreshDecksAndCollectionsView();
            }
        });
        menuItem.setVisible(collection.isGlobal() || !GlobalCollectionSwitch.hasLinkedDecks(collection));
        return menuItem;
    }
}
