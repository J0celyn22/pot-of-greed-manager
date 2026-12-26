package Controller;

import Model.CardsLists.Box;
import Model.CardsLists.CardElement;
import Model.CardsLists.CardsGroup;
import Model.CardsLists.OwnedCardsCollection;
import javafx.application.Platform;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;

/**
 * Handles the "Move" card-menu action: relocating a {@link CardElement} from its current position in the owned
 * collection to an {@link OwnedDestination}.
 * <p>
 * Extracted from {@link MenuActionHandler}, which still exposes {@code handleMove} as a thin delegate.
 * </p>
 */
final class CardMoveHandler {

    private static final Logger logger = LoggerFactory.getLogger(CardMoveHandler.class);

    private CardMoveHandler() {
    }

    /**
     * Moves each element to {@code destination}, then refreshes the My Collection view. Runs on the FX thread.
     */
    static void handleMove(List<CardElement> elements, OwnedDestination destination) {
        if (elements == null || destination == null) {
            return;
        }
        if (!Platform.isFxApplicationThread()) {
            List<CardElement> copy = new ArrayList<>(elements);
            Platform.runLater(() -> handleMove(copy, destination));
            return;
        }
        try {
            boolean boxHadDefaultCategory = defaultCategory(destination.box()) != null;
            boolean moved = false;
            for (CardElement element : elements) {
                moved |= doMove(element, destination);
            }
            if (!moved) {
                return;
            }
            UserInterfaceFunctions.markMyCollectionDirty();
            UserInterfaceFunctions.triggerTabDirtyIndicatorUpdate();
            if (destination.group() == null && !boxHadDefaultCategory) {
                UserInterfaceFunctions.refreshOwnedCollectionStructure();
            } else {
                UserInterfaceFunctions.refreshOwnedCollectionView();
            }
        } catch (RuntimeException exception) {
            logger.warn("Move to {} failed", destination.box().getName(), exception);
        }
    }

    /**
     * Moves one element, identified by its instance. Nothing changes when the element or the destination is no
     * longer in the collection, or when the element cannot be removed from its source.
     *
     * @return true when the element was moved
     */
    static boolean doMove(CardElement element, OwnedDestination destination) {
        OwnedCardsCollection owned = MenuActionHandler.safeGetOwnedCollection();
        MenuActionHandler.SourceLocation source = MenuActionHandler.findSource(element, owned);
        if (source == null || source.element != element) {
            logger.warn("The card to move is not in My Collection; nothing moved");
            return false;
        }
        CardsGroup destinationGroup = resolveGroup(owned, destination);
        if (destinationGroup == null) {
            logger.warn("The destination is no longer in My Collection; nothing moved");
            return false;
        }

        // A Main/Extra Deck destination takes only the cards that belong in it
        if (element.getCard() != null) {
            String redirectSectionName =
                    Utils.DeckCompatibility.redirectSection(element.getCard(), destinationGroup.getName());
            if (redirectSectionName != null) {
                CardsGroup siblingGroup = findSiblingSectionGroup(destination.box(), redirectSectionName);
                if (siblingGroup != null) {
                    destinationGroup = siblingGroup;
                }
            }
        }

        CardGroupRegistry.observableListFor(source.group).remove(source.index);
        CardGroupRegistry.triggerHeightAdjustment(source.group);
        CardGroupRegistry.observableListFor(destinationGroup).add(element);
        CardGroupRegistry.triggerHeightAdjustment(destinationGroup);
        return true;
    }

    private static CardsGroup resolveGroup(OwnedCardsCollection owned, OwnedDestination destination) {
        Box box = destination.box();
        if (OwnedDestination.allBoxes(owned).stream().noneMatch(candidate -> candidate == box)) {
            return null;
        }
        if (destination.group() != null) {
            boolean stillThere = box.getContent() != null
                    && box.getContent().stream().anyMatch(candidate -> candidate == destination.group());
            return stillThere ? destination.group() : null;
        }
        CardsGroup unnamed = defaultCategory(box);
        if (unnamed == null) {
            if (box.getContent() == null) {
                box.setContent(new ArrayList<>());
            }
            unnamed = new CardsGroup("", new ArrayList<>());
            box.getContent().add(unnamed);
        }
        return unnamed;
    }

    private static CardsGroup defaultCategory(Box box) {
        if (box.getContent() != null) {
            for (CardsGroup group : box.getContent()) {
                if (group != null && (group.getName() == null || group.getName().trim().isEmpty())) {
                    return group;
                }
            }
        }
        return null;
    }

    /**
     * Finds the sibling deck-section {@link CardsGroup} (e.g. "Extra Deck") within
     * {@code box}, the same owned-collection Box as the destination; {@code doMove}
     * resolved the original destination from.
     *
     * @param box                the Box the mismatched destination group belongs to
     * @param sectionDisplayName the redirect target, e.g. {@code "Extra Deck"}
     * @return the matching sibling group, or {@code null} if not found
     */
    private static CardsGroup findSiblingSectionGroup(Box box, String sectionDisplayName) {
        if (box == null || box.getContent() == null || sectionDisplayName == null) {
            return null;
        }
        for (CardsGroup cardsGroup : box.getContent()) {
            if (cardsGroup != null && sectionDisplayName.equalsIgnoreCase(cardsGroup.getName())) {
                return cardsGroup;
            }
        }
        return null;
    }
}
