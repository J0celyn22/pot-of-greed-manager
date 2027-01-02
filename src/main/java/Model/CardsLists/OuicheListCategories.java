package Model.CardsLists;

import Utils.CardNameUtils;

import java.util.*;

/**
 * Links owned copies to wanted slots by name: a copy in a category named like a Deck or a Collection, or directly in
 * a Box named like it, is validated there first. Built before a generation, for the slots and copies of that generation.
 */
final class OuicheListCategories {

    private final Map<CardElement, String> categoryByCopy = new IdentityHashMap<>();
    private final Map<CardElement, Set<String>> namesBySlot = new IdentityHashMap<>();
    private final Set<String> usedCategories = new HashSet<>();

    /**
     * @param list       the lists whose slots are to be filled
     * @param categories category name of each copy; a copy without one is absent
     */
    OuicheListCategories(DecksAndCollectionsList list, Map<CardElement, String> categories) {
        categories.values().forEach(category -> usedCategories.add(normalize(category)));
        usedCategories.remove("");
        if (usedCategories.isEmpty()) {
            return;
        }
        if (list.getCollections() != null) {
            for (ThemeCollection collection : list.getCollections()) {
                collection.getCardsList().forEach(slot -> addSlot(slot, collection.getName()));
                for (List<Deck> deckGroup : collection.getLinkedDecks()) {
                    deckGroup.forEach(deck -> addDeck(deck, deck.getName(), collection.getName()));
                }
            }
        }
        if (list.getDecks() != null) {
            list.getDecks().forEach(deck -> addDeck(deck, deck.getName()));
        }
    }

    private static String normalize(String name) {
        return name == null ? "" : CardNameUtils.sanitize(name).toLowerCase(java.util.Locale.ROOT);
    }

    /**
     * Records that the copy the pools will hand out, {@code pooledCopy}, is in {@code category}.
     */
    void addCopy(CardElement pooledCopy, String category) {
        if (category != null) {
            categoryByCopy.put(pooledCopy, normalize(category));
        }
    }

    /**
     * Whether some category is named after the Deck or Collection of {@code slot}.
     */
    boolean hasCategoryFor(CardElement slot) {
        return namesBySlot.containsKey(slot);
    }

    /**
     * Whether {@code copy} is in a category named after the Deck or Collection of {@code slot}.
     */
    boolean matches(CardElement slot, CardElement copy) {
        Set<String> names = namesBySlot.get(slot);
        String category = categoryByCopy.get(copy);
        return names != null && category != null && names.contains(category);
    }

    private void addDeck(Deck deck, String... names) {
        deck.getMainDeck().forEach(slot -> addSlot(slot, names));
        deck.getExtraDeck().forEach(slot -> addSlot(slot, names));
        deck.getSideDeck().forEach(slot -> addSlot(slot, names));
    }

    private void addSlot(CardElement slot, String... names) {
        Set<String> matching = new HashSet<>();
        for (String name : names) {
            if (usedCategories.contains(normalize(name))) {
                matching.add(normalize(name));
            }
        }
        if (!matching.isEmpty()) {
            namesBySlot.put(slot, matching);
        }
    }
}
