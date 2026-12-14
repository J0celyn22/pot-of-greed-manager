package Model.CardsLists;

import java.util.List;
import java.util.Objects;

/**
 * Changes a Collection between regular and Global. A Global Collection has no linked Deck, so a Collection with
 * linked Decks cannot become Global; the reverse change is always allowed. Nothing but the flag is touched.
 */
public final class GlobalCollectionSwitch {

    private GlobalCollectionSwitch() {
    }

    /**
     * Whether at least one Deck is linked to the Collection.
     *
     * @param collection the Collection to inspect
     * @return true when a linked Deck exists in any group
     */
    public static boolean hasLinkedDecks(ThemeCollection collection) {
        Objects.requireNonNull(collection, "collection");
        List<List<Deck>> linkedDecks = collection.getLinkedDecks();
        if (linkedDecks == null) {
            return false;
        }
        for (List<Deck> group : linkedDecks) {
            if (group != null && !group.isEmpty()) {
                return true;
            }
        }
        return false;
    }

    /**
     * Makes the Collection Global, unless it has linked Decks.
     *
     * @param collection the Collection to change
     * @return CHANGED, UNCHANGED when already Global, or REFUSED_HAS_LINKED_DECKS
     */
    public static Outcome makeGlobal(ThemeCollection collection) {
        Objects.requireNonNull(collection, "collection");
        if (collection.isGlobal()) {
            return Outcome.UNCHANGED;
        }
        if (hasLinkedDecks(collection)) {
            return Outcome.REFUSED_HAS_LINKED_DECKS;
        }
        collection.setGlobal(true);
        return Outcome.CHANGED;
    }

    /**
     * Makes the Collection regular.
     *
     * @param collection the Collection to change
     * @return CHANGED, or UNCHANGED when already regular
     */
    public static Outcome makeRegular(ThemeCollection collection) {
        Objects.requireNonNull(collection, "collection");
        if (!collection.isGlobal()) {
            return Outcome.UNCHANGED;
        }
        collection.setGlobal(false);
        return Outcome.CHANGED;
    }

    /**
     * Result of a change request.
     */
    public enum Outcome {
        CHANGED,
        UNCHANGED,
        REFUSED_HAS_LINKED_DECKS
    }
}
