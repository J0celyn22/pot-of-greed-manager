package Controller;

import Model.CardsLists.Box;
import Model.CardsLists.CardsGroup;
import Model.CardsLists.OwnedCardsCollection;
import Utils.CardNameUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * A place of My Collection a card can be moved to, held as the model objects themselves so that two Boxes or
 * categories with the same name stay distinct ({@code [S4-D148]}).
 *
 * @param box   the Box or sub-Box
 * @param group a category of {@code box}, or {@code null} for the Box itself (its unnamed category)
 */
public record OwnedDestination(Box box, CardsGroup group) {

    /**
     * The destination a name designates: the first Box or sub-Box with that name, otherwise the first category
     * with that name. Used where the name is the link, as between a Deck and the category named after it.
     *
     * @return the destination, or {@code null} when nothing has that name
     */
    public static OwnedDestination named(OwnedCardsCollection owned, String name) {
        List<Box> boxes = allBoxes(owned);
        for (Box box : boxes) {
            if (sameName(box.getName(), name)) {
                return new OwnedDestination(box, null);
            }
        }
        for (Box box : boxes) {
            CardsGroup group = categoryNamed(box, name);
            if (group != null) {
                return new OwnedDestination(box, group);
            }
        }
        return null;
    }

    /**
     * The destination for a section of a Deck: the category named after the section in the Box named after the
     * Deck, otherwise whatever is named after the Deck.
     *
     * @return the destination, or {@code null} when nothing has the Deck's name
     */
    public static OwnedDestination deckSection(OwnedCardsCollection owned, String deckName, String sectionName) {
        for (Box box : allBoxes(owned)) {
            if (sameName(box.getName(), deckName)) {
                CardsGroup section = categoryNamed(box, sectionName);
                if (section != null) {
                    return new OwnedDestination(box, section);
                }
            }
        }
        return named(owned, deckName);
    }

    /**
     * Every Box of the collection, each followed by its sub-Boxes.
     */
    static List<Box> allBoxes(OwnedCardsCollection owned) {
        List<Box> boxes = new ArrayList<>();
        if (owned != null && owned.getOwnedCollection() != null) {
            addBoxes(owned.getOwnedCollection(), boxes);
        }
        return boxes;
    }

    private static void addBoxes(List<Box> source, List<Box> target) {
        for (Box box : source) {
            if (box != null) {
                target.add(box);
                if (box.getSubBoxes() != null) {
                    addBoxes(box.getSubBoxes(), target);
                }
            }
        }
    }

    private static CardsGroup categoryNamed(Box box, String name) {
        if (box.getContent() != null) {
            for (CardsGroup group : box.getContent()) {
                if (group != null && sameName(group.getName(), name)) {
                    return group;
                }
            }
        }
        return null;
    }

    private static boolean sameName(String modelName, String wantedName) {
        String wanted = CardNameUtils.sanitize(wantedName);
        return !wanted.isEmpty() && CardNameUtils.sanitize(modelName).equalsIgnoreCase(wanted);
    }
}
