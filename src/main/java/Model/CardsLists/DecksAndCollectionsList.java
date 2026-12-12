package Model.CardsLists;

import Utils.PriceFormat;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.util.*;

public class DecksAndCollectionsList {
    private static final Logger logger = LoggerFactory.getLogger(DecksAndCollectionsList.class);

    private List<Deck> decks;
    private List<ThemeCollection> collections;

    public DecksAndCollectionsList(String dirPath) throws Exception {
        this.decks = new ArrayList<>();
        this.collections = new ArrayList<>();
        File dir = new File(dirPath);

        // First, import the collections
        for (File file : Objects.requireNonNull(dir.listFiles())) {
            if (file.getPath().endsWith(".ytc")) {
                this.collections.add(new ThemeCollection(file.getPath()));
            }
        }

        // Build the set of deck names already linked to a collection,
        // so they are not imported again as standalone decks.
        Set<String> linkedDeckNames = new HashSet<>();
        for (ThemeCollection collection : this.collections) {
            for (List<Deck> unit : collection.getLinkedDecks()) {
                for (Deck linkedDeck : unit) {
                    linkedDeckNames.add(linkedDeck.getName());
                }
            }
        }

        // Then import standalone decks, excluding those already linked
        for (File file : Objects.requireNonNull(dir.listFiles())) {
            if (file.getPath().endsWith(".ydk")) {
                Deck deck = new Deck(file.getPath());
                if (!linkedDeckNames.contains(deck.getName())) {
                    this.decks.add(deck);
                }
            }
        }

        for (Map.Entry<String, List<String>> conflict : findLinkedDeckConflicts().entrySet()) {
            logger.warn("Deck '{}' is linked by several Collections {} but a Deck belongs to at most one;"
                    + " every Collection keeps its link until the files are fixed", conflict.getKey(), conflict.getValue());
        }
    }

    private static String trimmedName(Deck deck) {
        return deck.getName() == null ? "" : deck.getName().trim();
    }

    /**
     * Finds the Decks linked by more than one Collection (a Deck belongs to at most one Collection).
     * Deck names are compared ignoring case, as the name is the file name.
     *
     * @return for each such Deck its name (first spelling met), mapped to the sorted names of the
     * Collections linking it; empty when there is no conflict. Nothing is modified.
     */
    public Map<String, List<String>> findLinkedDeckConflicts() {
        Map<String, List<String>> collectionsByDeck = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        if (collections == null) {
            return collectionsByDeck;
        }
        for (ThemeCollection collection : collections) {
            if (collection == null || collection.getLinkedDecks() == null) {
                continue;
            }
            for (List<Deck> unit : collection.getLinkedDecks()) {
                if (unit == null) {
                    continue;
                }
                for (Deck linkedDeck : unit) {
                    if (linkedDeck == null || linkedDeck.getName() == null) {
                        continue;
                    }
                    List<String> names = collectionsByDeck.computeIfAbsent(linkedDeck.getName(), key -> new ArrayList<>());
                    if (!names.contains(collection.getName())) {
                        names.add(collection.getName());
                    }
                }
            }
        }
        collectionsByDeck.values().removeIf(names -> names.size() < 2);
        for (List<String> names : collectionsByDeck.values()) {
            names.sort(String.CASE_INSENSITIVE_ORDER);
        }
        return collectionsByDeck;
    }

    /**
     * Tells whether {@code name} cannot be given to a Deck: it is null or blank, or another Deck, standalone
     * or linked, already has it (ignoring case and surrounding spaces, as the name is the file name).
     *
     * @param name   the wanted name
     * @param except the Deck being renamed, which may keep its own name; null when creating
     */
    public boolean isDeckNameTaken(String name, Deck except) {
        if (name == null || name.trim().isEmpty()) {
            return true;
        }
        String wanted = name.trim();
        if (decks != null) {
            for (Deck standalone : decks) {
                if (standalone != except && standalone != null && wanted.equalsIgnoreCase(trimmedName(standalone))) {
                    return true;
                }
            }
        }
        if (collections != null) {
            for (ThemeCollection collection : collections) {
                if (collection == null || collection.getLinkedDecks() == null) {
                    continue;
                }
                for (List<Deck> unit : collection.getLinkedDecks()) {
                    if (unit == null) {
                        continue;
                    }
                    for (Deck linkedDeck : unit) {
                        if (linkedDeck != except && linkedDeck != null && wanted.equalsIgnoreCase(trimmedName(linkedDeck))) {
                            return true;
                        }
                    }
                }
            }
        }
        return false;
    }

    /**
     * Tells whether {@code name} cannot be given to {@code modelObject}: Collections are unique among
     * Collections and Decks among Decks (a Deck and a Collection may share a name, their files differ by
     * extension). Compares model names ignoring case and surrounding spaces, never the displayed label.
     *
     * @param modelObject the Deck or ThemeCollection being named; any other object is never rejected
     * @param name        the wanted name
     * @return true when the name is blank or used by another object of the same kind
     */
    public boolean isNameTakenByAnother(Object modelObject, String name) {
        if (modelObject instanceof Deck) {
            return isDeckNameTaken(name, (Deck) modelObject);
        }
        if (!(modelObject instanceof ThemeCollection)) {
            return false;
        }
        if (name == null || name.trim().isEmpty()) {
            return true;
        }
        String wanted = name.trim();
        if (collections != null) {
            for (ThemeCollection collection : collections) {
                if (collection != modelObject && collection != null && collection.getName() != null
                        && wanted.equalsIgnoreCase(collection.getName().trim())) {
                    return true;
                }
            }
        }
        return false;
    }

    public DecksAndCollectionsList() {
        this.decks = new ArrayList<>();
        this.collections = new ArrayList<>();
    }

    /**
     * Returns all standalone decks (those not linked to any collection).
     */
    public List<Deck> getDecks() {
        return decks;
    }

    public void setDecks(List<Deck> decks) {
        this.decks = decks;
    }

    /**
     * Returns all theme collections.
     */
    public List<ThemeCollection> getCollections() {
        return collections;
    }

    public void setCollections(List<ThemeCollection> collections) {
        this.collections = collections;
    }

    /**
     * Returns a flat list of every CardElement across all collections and standalone decks.
     * <p>
     * The merge logic handles "loose" collections (those with connectToWholeCollection = true)
     * separately: their cards are de-duplicated against the rest of the list, with
     * specific-artwork entries taking priority.
     * </p>
     */
    public List<CardElement> toList() throws Exception {
        List<CardElement> result = new ArrayList<>();

        if (this.collections == null) {
            this.collections = new ArrayList<>();
        }
        if (this.decks == null) {
            this.decks = new ArrayList<>();
        }

        // 1) Non-loose collections: add their explicit card lists directly.
        for (ThemeCollection collection : this.collections) {
            if (collection == null) {
                continue;
            }
            if (!Boolean.TRUE.equals(collection.getConnectToWholeCollection())) {
                List<CardElement> collectionCards = collection.toList();
                if (collectionCards != null) {
                    result.addAll(collectionCards);
                }
            }
        }

        // 2) Standalone decks (constructor already excluded decks linked to collections).
        for (Deck deck : this.decks) {
            if (deck == null) {
                continue;
            }
            List<CardElement> deckCards = deck.toList();
            if (deckCards != null) {
                result.addAll(deckCards);
            }
        }

        // Build quick lookup sets of print/pass codes already present in the result.
        Set<String> presentPrintCodes = new HashSet<>();
        Set<String> presentPassCodes = new HashSet<>();
        for (CardElement cardElement : result) {
            if (cardElement == null || cardElement.getCard() == null) {
                continue;
            }
            String printCode = cardElement.getCard().getPrintCode();
            String passCode = cardElement.getCard().getPassCode();
            if (printCode != null) {
                presentPrintCodes.add(printCode);
            }
            if (passCode != null) {
                presentPassCodes.add(passCode);
            }
        }

        // 3) Loose collections, first pass: add cards that require a specific artwork.
        for (ThemeCollection collection : this.collections) {
            if (collection == null) {
                continue;
            }
            if (!Boolean.TRUE.equals(collection.getConnectToWholeCollection())) {
                continue;
            }

            List<CardElement> collectionCards = collection.getCardsList();
            if (collectionCards == null) {
                continue;
            }

            for (CardElement cardElement : collectionCards) {
                if (cardElement == null || cardElement.getCard() == null) {
                    continue;
                }
                if (!cardElement.getSpecificArtwork()) {
                    continue;
                }

                String printCode = cardElement.getCard().getPrintCode();
                String passCode = cardElement.getCard().getPassCode();
                boolean alreadyPresent = (printCode != null && presentPrintCodes.contains(printCode))
                        || (passCode != null && presentPassCodes.contains(passCode));

                if (!alreadyPresent) {
                    result.add(cardElement);
                    if (printCode != null) {
                        presentPrintCodes.add(printCode);
                    }
                    if (passCode != null) {
                        presentPassCodes.add(passCode);
                    }
                }
            }
        }

        // 4) Loose collections, second pass: add remaining cards (non-specific artwork).
        for (ThemeCollection collection : this.collections) {
            if (collection == null) {
                continue;
            }
            if (!Boolean.TRUE.equals(collection.getConnectToWholeCollection())) {
                continue;
            }

            List<CardElement> collectionCards = collection.getCardsList();
            if (collectionCards == null) {
                continue;
            }

            for (CardElement cardElement : collectionCards) {
                if (cardElement == null || cardElement.getCard() == null) {
                    continue;
                }

                String printCode = cardElement.getCard().getPrintCode();
                String passCode = cardElement.getCard().getPassCode();
                boolean alreadyPresent = (printCode != null && presentPrintCodes.contains(printCode))
                        || (passCode != null && presentPassCodes.contains(passCode));

                if (!alreadyPresent) {
                    result.add(cardElement);
                    if (printCode != null) {
                        presentPrintCodes.add(printCode);
                    }
                    if (passCode != null) {
                        presentPassCodes.add(passCode);
                    }
                } else if (cardElement.getDontRemove()) {
                    // This card is explicitly marked dontRemove: ensure the collection's
                    // CardElement replaces any deck-provided entry for the same card.
                    for (int index = 0; index < result.size(); index++) {
                        CardElement existing = result.get(index);
                        if (existing == null || existing.getCard() == null) {
                            continue;
                        }
                        boolean matchByPrint = (printCode != null
                                && printCode.equals(existing.getCard().getPrintCode()));
                        boolean matchByPass = (passCode != null
                                && passCode.equals(existing.getCard().getPassCode()));
                        if ((matchByPrint || matchByPass) && existing != cardElement) {
                            result.set(index, cardElement);
                            break;
                        }
                    }
                }
            }
        }

        return result;
    }

    /**
     * Returns a flat list of all cards from collections and their linked decks,
     * excluding standalone decks.
     */
    public List<CardElement> toListCollectionsAndLinkedDecks() {
        List<CardElement> result = new ArrayList<>();
        for (ThemeCollection collection : this.getCollections()) {
            result.addAll(collection.toList());
        }
        return result;
    }

    private static Deck findDeckByNameInCollection(ThemeCollection collection, String deckName) {
        if (collection == null || collection.getLinkedDecks() == null) {
            return null;
        }
        for (List<Deck> deckGroup : collection.getLinkedDecks()) {
            if (deckGroup == null) {
                continue;
            }
            for (Deck deck : deckGroup) {
                if (deck != null && deckName.equals(deck.getName())) {
                    return deck;
                }
            }
        }
        return null;
    }

    /**
     * Finds a {@link Deck} by name within this list.
     * <p>
     * If {@code collectionName} is non-{@code null}, only that collection's linked decks
     * are searched. Otherwise, standalone decks are searched first, then every collection's
     * linked decks.
     * </p>
     *
     * @return the matching deck, or {@code null} if none is found
     */
    public Deck findDeckByName(String deckName, String collectionName) {
        if (deckName == null) {
            return null;
        }

        if (collectionName != null) {
            ThemeCollection collection = findCollectionByName(collectionName);
            return collection == null ? null : findDeckByNameInCollection(collection, deckName);
        }

        if (this.decks != null) {
            for (Deck deck : this.decks) {
                if (deck != null && deckName.equals(deck.getName())) {
                    return deck;
                }
            }
        }

        if (this.collections != null) {
            for (ThemeCollection collection : this.collections) {
                Deck found = findDeckByNameInCollection(collection, deckName);
                if (found != null) {
                    return found;
                }
            }
        }

        return null;
    }

    /**
     * Finds a {@link ThemeCollection} by name within this list.
     *
     * @return the matching collection, or {@code null} if none is found
     */
    public ThemeCollection findCollectionByName(String collectionName) {
        if (collectionName == null || this.collections == null) {
            return null;
        }
        for (ThemeCollection collection : this.collections) {
            if (collection != null && collectionName.equals(collection.getName())) {
                return collection;
            }
        }
        return null;
    }

    /**
     * Adds a standalone deck to this list.
     */
    public void addDeck(Deck deckToAdd) {
        this.decks.add(deckToAdd);
    }

    /**
     * Adds a collection to this list.
     */
    public void addCollection(ThemeCollection collectionToAdd) {
        this.collections.add(collectionToAdd);
    }

    /**
     * Returns the total number of cards across all collections and standalone decks.
     */
    public int getCardCount() {
        return getCollectionsCardCount() + getDecksCardCount();
    }

    /**
     * Returns the combined price of all cards across all collections and standalone decks.
     */
    public String getPrice() {
        float total = PriceFormat.parse(getCollectionsPrice()) + PriceFormat.parse(getDecksPrice());
        return PriceFormat.format2(total);
    }

    /**
     * Returns the total number of cards across all collections.
     */
    public int getCollectionsCardCount() {
        int count = 0;
        for (ThemeCollection collection : this.collections) {
            count += collection.getCardCount();
        }
        return count;
    }

    /**
     * Returns the combined price of all cards across all collections.
     */
    public String getCollectionsPrice() {
        float total = 0;
        for (ThemeCollection collection : this.collections) {
            total += PriceFormat.parse(collection.getPrice());
        }
        return PriceFormat.format2(total);
    }

    /**
     * Returns the total number of cards across all standalone decks.
     */
    public int getDecksCardCount() {
        int count = 0;
        for (Deck deck : this.decks) {
            count += deck.getCardCount();
        }
        return count;
    }

    /**
     * Returns the combined price of all cards across all standalone decks.
     */
    public String getDecksPrice() {
        float total = 0;
        for (Deck deck : this.decks) {
            total += PriceFormat.parse(deck.getPrice());
        }
        return PriceFormat.format2(total);
    }

    @Override
    public String toString() {
        StringBuilder sb = new StringBuilder();
        for (Deck deck : this.decks) {
            sb.append(deck.toString()).append('\n');
        }
        return sb.toString();
    }
}