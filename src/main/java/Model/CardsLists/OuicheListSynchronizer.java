package Model.CardsLists;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;

/**
 * Keeps a generated OuicheList identical to what a new generation would give, without generating it again.
 *
 * <p>The generation treats every card (Konami ID) independently of the others. This class records, for each card,
 * what the generation reads about it (its wanted slots and its owned copies, in order). After a modification, only
 * the cards whose record changed are generated again; their statuses and available copies replace the previous
 * ones, and the structure of the list is made to mirror the Decks and Collections. The list, Collection, Deck and
 * section objects are kept, because the views hold them.
 */
final class OuicheListSynchronizer {

    private static final Logger logger = LoggerFactory.getLogger(OuicheListSynchronizer.class);
    private static final List<OuicheList.ChangedSection> changedSections = new ArrayList<>();
    private static DecksAndCollectionsList trackedList;
    private static DecksAndCollectionsList trackedSources;
    private static Map<String, List<Object>> records;
    private static Map<Object, Integer> containerNumbers;
    private static Map<Object, Object> copiesBySource;

    private OuicheListSynchronizer() {
        /* static utility */
    }

    /**
     * The sections whose display changed in the last synchronisation.
     */
    static List<OuicheList.ChangedSection> changedSections() {
        return List.copyOf(changedSections);
    }

    /**
     * Starts following the list currently in {@link OuicheList}, which must describe the given sources.
     * A list put there afterwards by another way (import of a third-party file) is not followed.
     */
    static void track(OwnedCardsCollection owned, DecksAndCollectionsList wanted) {
        stopTracking();
        DecksAndCollectionsList detailedList = OuicheList.getDetailedOuicheList();
        if (detailedList == null || owned == null || wanted == null) {
            return;
        }
        containerNumbers = new IdentityHashMap<>();
        copiesBySource = new IdentityHashMap<>();
        pairCopies(wanted, detailedList);
        records = buildRecords(owned.toList(), owned.categoryByCard(), sectionsOf(wanted));
        trackedSources = wanted;
        trackedList = detailedList;
    }

    static void stopTracking() {
        trackedList = null;
        trackedSources = null;
        records = null;
        containerNumbers = null;
        copiesBySource = null;
    }

    static boolean isTracking() {
        return trackedList != null && trackedList == OuicheList.getDetailedOuicheList();
    }

    static DecksAndCollectionsList trackedSources() {
        return trackedSources;
    }

    /**
     * Applies to the tracked list every modification of the sources since the previous call.
     *
     * @return what changed
     */
    static Outcome synchronise(OwnedCardsCollection owned, DecksAndCollectionsList wanted) {
        changedSections.clear();
        if (!isTracking() || owned == null || wanted == null) {
            return Outcome.UNCHANGED;
        }
        long startNanos = System.nanoTime();
        List<CardElement> ownedCards = owned.toList();
        List<Section> wantedSections = sectionsOf(wanted);
        Map<CardElement, String> categories = owned.categoryByCard();
        Map<String, List<Object>> currentRecords = buildRecords(ownedCards, categories, wantedSections);
        Map<String, Deque<CardElement>> previousSlots = slotsByCard(sectionsOf(trackedList));
        Set<String> touched = touchedCards(currentRecords, wantedSections, previousSlots);

        OuicheListComputer.Computation computation = OuicheListComputer.compute(
                keepCards(ownedCards, touched), keepCards(wanted, touched), categories);
        boolean structureChanged = rebuild(wanted, wantedSections,
                sectionsOf(computation.detailedList()), touched, previousSlots);
        records = currentRecords;
        trackedSources = wanted;

        boolean changed = structureChanged || !touched.isEmpty();
        if (!touched.isEmpty()) {
            List<CardElement> unusedCards = new ArrayList<>();
            if (OuicheList.getUnusedCards() != null) {
                for (CardElement card : OuicheList.getUnusedCards()) {
                    if (!touched.contains(cardIdentity(card))) {
                        unusedCards.add(card);
                    }
                }
            }
            unusedCards.addAll(computation.unusedCards());
            OuicheList.setUnusedCards(unusedCards);
        }
        if (changed) {
            OuicheList.rebuildCompactLists();
            logger.info("OuicheList synchronised: {} card(s) generated again in {} ms",
                    touched.size(), (System.nanoTime() - startNanos) / 1_000_000);
        } else {
            logger.debug("OuicheList already up to date, checked in {} ms",
                    (System.nanoTime() - startNanos) / 1_000_000);
        }
        if (structureChanged) {
            return Outcome.STRUCTURE;
        }
        if (!changedSections.isEmpty()) {
            return Outcome.SECTIONS;
        }
        return changed ? Outcome.AVAILABLE_ONLY : Outcome.UNCHANGED;
    }

    private static List<Section> sectionsOf(DecksAndCollectionsList list) {
        List<Section> sections = new ArrayList<>();
        addCollectionSections(sections, list, false);
        if (list.getDecks() != null) {
            for (Deck deck : list.getDecks()) {
                addDeckSections(sections, null, null, deck);
            }
        }
        addCollectionSections(sections, list, true);
        return sections;
    }

    private static void addCollectionSections(List<Section> sections, DecksAndCollectionsList list,
                                              boolean global) {
        if (list.getCollections() == null) {
            return;
        }
        for (ThemeCollection collection : list.getCollections()) {
            if (collection.isGlobal() != global) {
                continue;
            }
            for (List<Deck> unit : collection.getLinkedDecks()) {
                for (Deck deck : unit) {
                    addDeckSections(sections, collection, unit, deck);
                }
            }
            sections.add(new Section(collection, null, null, "cards", orEmpty(collection.getCardsList())));
        }
    }

    private static void addDeckSections(List<Section> sections, ThemeCollection collection, List<Deck> unit,
                                        Deck deck) {
        sections.add(new Section(collection, unit, deck, "main", orEmpty(deck.getMainDeck())));
        sections.add(new Section(collection, unit, deck, "extra", orEmpty(deck.getExtraDeck())));
        sections.add(new Section(collection, unit, deck, "side", orEmpty(deck.getSideDeck())));
    }

    private static List<CardElement> orEmpty(List<CardElement> cards) {
        return cards == null ? List.of() : cards;
    }

    /**
     * The identity under which the generation matches a card, or {@code null} for a card it cannot match.
     */
    private static String cardIdentity(CardElement element) {
        if (element == null || element.getCard() == null) {
            return null;
        }
        Card card = element.getCard();
        if (card.getKonamiId() != null) {
            return card.getKonamiId();
        }
        if (card.getImagePath() != null) {
            return "image:" + card.getImagePath();
        }
        if (card.getPassCode() != null) {
            return "pass:" + card.getPassCode();
        }
        return card.getPrintCode() == null ? null : "print:" + card.getPrintCode();
    }

    private static List<Object> attributesOf(CardElement element) {
        Card card = element.getCard();
        return Arrays.asList(card.getImagePath(), card.getPrintCode(), card.getPassCode(), element.getCondition(),
                element.getRarity(), element.getSpecificArtwork(), element.getArtwork(), element.getDontRemove(),
                element.getIsInDeck(),
                element.getCustomTags() == null ? null : List.copyOf(element.getCustomTags()));
    }

    private static int numberOf(Object container) {
        if (container == null) {
            return 0;
        }
        return containerNumbers.computeIfAbsent(container, unused -> containerNumbers.size() + 1);
    }

    private static Map<String, List<Object>> buildRecords(List<CardElement> ownedCards,
                                                          Map<CardElement, String> categories,
                                                          List<Section> sections) {
        Map<String, List<Object>> result = new HashMap<>();
        for (CardElement copy : ownedCards) {
            String identity = cardIdentity(copy);
            if (identity != null) {
                List<Object> cardRecord = result.computeIfAbsent(identity, unused -> new ArrayList<>());
                cardRecord.add(attributesOf(copy));
                cardRecord.add(categories.get(copy));
            }
        }
        for (Section section : sections) {
            List<Object> place = Arrays.asList(numberOf(section.collection()), numberOf(section.unit()),
                    numberOf(section.deck()), section.part(),
                    section.collection() != null && section.collection().isGlobal());
            for (CardElement slot : section.cards()) {
                String identity = cardIdentity(slot);
                if (identity != null) {
                    List<Object> cardRecord = result.computeIfAbsent(identity, unused -> new ArrayList<>());
                    cardRecord.add(place);
                    cardRecord.add(attributesOf(slot));
                }
            }
        }
        return result;
    }

    private static Map<String, Deque<CardElement>> slotsByCard(List<Section> sections) {
        Map<String, Deque<CardElement>> result = new HashMap<>();
        for (Section section : sections) {
            for (CardElement slot : section.cards()) {
                String identity = cardIdentity(slot);
                if (identity != null) {
                    result.computeIfAbsent(identity, unused -> new ArrayDeque<>()).add(slot);
                }
            }
        }
        return result;
    }

    /**
     * Cards whose record changed, plus those whose number of slots differs from the list (a loaded file that does
     * not mirror the sources).
     */
    private static Set<String> touchedCards(Map<String, List<Object>> currentRecords, List<Section> wantedSections,
                                            Map<String, Deque<CardElement>> previousSlots) {
        Set<String> touched = new HashSet<>();
        for (Map.Entry<String, List<Object>> entry : currentRecords.entrySet()) {
            if (!entry.getValue().equals(records.get(entry.getKey()))) {
                touched.add(entry.getKey());
            }
        }
        for (String identity : records.keySet()) {
            if (!currentRecords.containsKey(identity)) {
                touched.add(identity);
            }
        }
        Map<String, Deque<CardElement>> wantedSlots = slotsByCard(wantedSections);
        Set<String> wantedIdentities = new HashSet<>(wantedSlots.keySet());
        wantedIdentities.addAll(previousSlots.keySet());
        for (String identity : wantedIdentities) {
            int wantedCount = wantedSlots.getOrDefault(identity, new ArrayDeque<>()).size();
            if (previousSlots.getOrDefault(identity, new ArrayDeque<>()).size() != wantedCount) {
                touched.add(identity);
            }
        }
        return touched;
    }

    private static List<CardElement> keepCards(List<CardElement> cards, Set<String> identities) {
        List<CardElement> kept = new ArrayList<>();
        if (cards != null) {
            for (CardElement card : cards) {
                String identity = cardIdentity(card);
                if (identity != null && identities.contains(identity)) {
                    kept.add(card);
                }
            }
        }
        return kept;
    }

    /**
     * Same Collections and Decks as {@code wanted}, holding only the slots of the given cards.
     */
    private static DecksAndCollectionsList keepCards(DecksAndCollectionsList wanted, Set<String> identities) {
        DecksAndCollectionsList result = new DecksAndCollectionsList();
        if (wanted.getCollections() != null) {
            for (ThemeCollection collection : wanted.getCollections()) {
                ThemeCollection filtered = new ThemeCollection();
                filtered.setName(collection.getName());
                filtered.setGlobal(collection.isGlobal());
                for (List<Deck> unit : collection.getLinkedDecks()) {
                    List<Deck> filteredUnit = new ArrayList<>();
                    for (Deck deck : unit) {
                        filteredUnit.add(keepCards(deck, identities));
                    }
                    filtered.getLinkedDecks().add(filteredUnit);
                }
                filtered.setCardsList(keepCards(collection.getCardsList(), identities));
                result.addCollection(filtered);
            }
        }
        if (wanted.getDecks() != null) {
            for (Deck deck : wanted.getDecks()) {
                result.addDeck(keepCards(deck, identities));
            }
        }
        return result;
    }

    private static Deck keepCards(Deck deck, Set<String> identities) {
        Deck filtered = new Deck();
        filtered.setName(deck.getName());
        filtered.setMainDeck(keepCards(deck.getMainDeck(), identities));
        filtered.setExtraDeck(keepCards(deck.getExtraDeck(), identities));
        filtered.setSideDeck(keepCards(deck.getSideDeck(), identities));
        return filtered;
    }

    private static void pairCopies(DecksAndCollectionsList wanted, DecksAndCollectionsList detailedList) {
        List<Section> sources = sectionsOf(wanted);
        List<Section> copies = sectionsOf(detailedList);
        if (sources.size() != copies.size()) {
            return;
        }
        for (int i = 0; i < sources.size(); i++) {
            if (sources.get(i).collection() != null) {
                copiesBySource.put(sources.get(i).collection(), copies.get(i).collection());
            }
            if (sources.get(i).deck() != null) {
                copiesBySource.put(sources.get(i).deck(), copies.get(i).deck());
            }
        }
    }

    private static Deck copyOf(Deck source) {
        return (Deck) copiesBySource.computeIfAbsent(source, unused -> new Deck());
    }

    private static ThemeCollection copyOf(ThemeCollection source) {
        return (ThemeCollection) copiesBySource.computeIfAbsent(source, unused -> new ThemeCollection());
    }

    /**
     * Makes the tracked list mirror {@code wanted}: the slots of the touched cards come from the new generation,
     * the others are the previous ones.
     *
     * @return {@code true} when a Collection, a Deck or the content of a section changed
     */
    private static boolean rebuild(DecksAndCollectionsList wanted, List<Section> wantedSections,
                                   List<Section> generatedSections, Set<String> touched,
                                   Map<String, Deque<CardElement>> previousSlots) {
        boolean changed = false;
        for (int i = 0; i < wantedSections.size(); i++) {
            Section section = wantedSections.get(i);
            Iterator<CardElement> generated = generatedSections.get(i).cards().iterator();
            List<CardElement> slots = new ArrayList<>(section.cards().size());
            for (CardElement wantedSlot : section.cards()) {
                String identity = cardIdentity(wantedSlot);
                if (identity == null) {
                    slots.add(new CardElement(wantedSlot));
                } else if (touched.contains(identity)) {
                    slots.add(generated.next());
                } else {
                    slots.add(previousSlots.get(identity).remove());
                }
            }
            changed |= replaceSection(section, slots);
        }

        List<ThemeCollection> collections = new ArrayList<>();
        List<ThemeCollection> globalCollections = new ArrayList<>();
        if (wanted.getCollections() != null) {
            for (ThemeCollection source : wanted.getCollections()) {
                ThemeCollection copy = copyOf(source);
                changed |= !Objects.equals(copy.getName(), source.getName()) || copy.isGlobal() != source.isGlobal();
                copy.setName(source.getName());
                copy.setGlobal(source.isGlobal());
                List<List<Deck>> units = new ArrayList<>();
                for (List<Deck> sourceUnit : source.getLinkedDecks()) {
                    List<Deck> unit = new ArrayList<>();
                    for (Deck deck : sourceUnit) {
                        unit.add(copyOf(deck));
                    }
                    units.add(unit);
                }
                if (!sameUnits(copy.getLinkedDecks(), units)) {
                    copy.getLinkedDecks().clear();
                    copy.getLinkedDecks().addAll(units);
                    changed = true;
                }
                (source.isGlobal() ? globalCollections : collections).add(copy);
            }
        }
        collections.addAll(globalCollections);
        changed |= replaceContent(trackedList.getCollections(), collections);

        List<Deck> decks = new ArrayList<>();
        if (wanted.getDecks() != null) {
            for (Deck source : wanted.getDecks()) {
                decks.add(copyOf(source));
            }
        }
        changed |= replaceContent(trackedList.getDecks(), decks);
        return changed;
    }

    private static boolean replaceSection(Section source, List<CardElement> slots) {
        if (source.deck() == null) {
            ThemeCollection copy = copyOf(source.collection());
            if (copy.getCardsList() == null) {
                copy.setCardsList(new ArrayList<>());
            }
            if (!showsTheSame(copy.getCardsList(), slots)) {
                replaceContent(copy.getCardsList(), slots);
                changedSections.add(new OuicheList.ChangedSection(copy, null));
            }
            return false;
        }
        Deck copy = copyOf(source.deck());
        boolean renamed = !Objects.equals(copy.getName(), source.deck().getName());
        copy.setName(source.deck().getName());
        List<CardElement> target = switch (source.part()) {
            case "main" -> copy.getMainDeck();
            case "extra" -> copy.getExtraDeck();
            default -> copy.getSideDeck();
        };
        if (target == null) {
            target = new ArrayList<>();
            switch (source.part()) {
                case "main" -> copy.setMainDeck(target);
                case "extra" -> copy.setExtraDeck(target);
                default -> copy.setSideDeck(target);
            }
        }
        if (!showsTheSame(target, slots)) {
            replaceContent(target, slots);
            changedSections.add(new OuicheList.ChangedSection(copy, source.part()));
        }
        return renamed;
    }

    /**
     * Whether two lists of slots display identically, in which case the previous elements are kept: the view
     * has nothing to redraw.
     */
    private static boolean showsTheSame(List<CardElement> previous, List<CardElement> next) {
        if (previous.size() != next.size()) {
            return false;
        }
        for (int i = 0; i < previous.size(); i++) {
            if (!displayOf(previous.get(i)).equals(displayOf(next.get(i)))) {
                return false;
            }
        }
        return true;
    }

    private static List<Object> displayOf(CardElement slot) {
        if (slot == null || slot.getCard() == null) {
            return Collections.singletonList(slot);
        }
        CardElement matched = slot.getMatchedOwnedCopy();
        return Arrays.asList(attributesOf(slot), slot.getOwnershipStatus(),
                matched == null || matched.getCard() == null ? null : attributesOf(matched));
    }

    private static boolean sameUnits(List<List<Deck>> first, List<List<Deck>> second) {
        if (first.size() != second.size()) {
            return false;
        }
        for (int i = 0; i < first.size(); i++) {
            if (!sameElements(first.get(i), second.get(i))) {
                return false;
            }
        }
        return true;
    }

    private static <T> boolean sameElements(List<T> first, List<T> second) {
        if (first.size() != second.size()) {
            return false;
        }
        for (int i = 0; i < first.size(); i++) {
            if (first.get(i) != second.get(i)) {
                return false;
            }
        }
        return true;
    }

    private static <T> boolean replaceContent(List<T> target, List<T> content) {
        if (sameElements(target, content)) {
            return false;
        }
        target.clear();
        target.addAll(content);
        return true;
    }

    /**
     * What a synchronisation changed: nothing, the available cards only, what some sections show, or which
     * Collections and Decks the list holds (or their names).
     */
    enum Outcome {UNCHANGED, AVAILABLE_ONLY, SECTIONS, STRUCTURE}

    /**
     * One list of wanted slots, in the order of the generation.
     */
    private record Section(ThemeCollection collection, List<Deck> unit, Deck deck, String part,
                           List<CardElement> cards) {
    }
}
