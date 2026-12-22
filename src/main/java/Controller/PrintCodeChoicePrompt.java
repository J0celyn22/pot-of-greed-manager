package Controller;

import Model.CardsLists.Box;
import Model.CardsLists.CardElement;
import Model.CardsLists.CardsGroup;
import Model.CardsLists.OwnedCardsCollection;
import View.CardEditPopup;
import javafx.application.Platform;
import javafx.stage.Window;

import java.util.ArrayList;
import java.util.List;

/**
 * After the collection is loaded, opens the card editor once for each card whose print code names several cards
 * ({@code [S4-131]}), one after the other. A card left unchosen stays marked in the middle pane.
 */
final class PrintCodeChoicePrompt {

    private PrintCodeChoicePrompt() {
    }

    static void askAfterLoading(OwnedCardsCollection collection) {
        List<CardElement> waiting = findCardsAwaitingChoice(collection);
        if (!waiting.isEmpty()) {
            Platform.runLater(() -> ask(waiting, 0));
        }
    }

    static List<CardElement> findCardsAwaitingChoice(OwnedCardsCollection collection) {
        List<CardElement> waiting = new ArrayList<>();
        if (collection != null && collection.getOwnedCollection() != null) {
            for (Box box : collection.getOwnedCollection()) {
                collect(box, waiting);
            }
        }
        return waiting;
    }

    private static void collect(Box box, List<CardElement> waiting) {
        for (CardsGroup group : box.getContent()) {
            for (CardElement element : group.getCardList()) {
                if (element.isAwaitingCardChoice()) {
                    waiting.add(element);
                }
            }
        }
        if (box.getSubBoxes() != null) {
            for (Box subBox : box.getSubBoxes()) {
                collect(subBox, waiting);
            }
        }
    }

    private static void ask(List<CardElement> waiting, int index) {
        Window owner = Window.getWindows().stream().filter(Window::isShowing).findFirst().orElse(null);
        CardEditPopup popup = new CardEditPopup(waiting.get(index));
        popup.setOnOk(UserInterfaceFunctions::refreshOwnedCollectionView);
        if (index + 1 < waiting.size()) {
            popup.setOnHidden(event -> Platform.runLater(() -> ask(waiting, index + 1)));
        }
        popup.showCenteredOn(owner);
    }
}
