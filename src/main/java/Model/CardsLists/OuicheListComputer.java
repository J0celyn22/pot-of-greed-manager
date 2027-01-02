package Model.CardsLists;

import java.util.*;
import java.util.function.Predicate;

/**
 * Pure computation for the OuicheList: building the detailed difference list,
 * all ownership-matching passes, the compact summary maps, and the pool index.
 *
 * <p>All persistent state is stored in {@link OuicheList} and accessed via its
 * static getters and setters.  Nothing in this class is saved to disk — that
 * belongs to {@link OuicheListIO}.
 *
 * <p>Package-private: only {@link OuicheList} and its siblings in
 * {@code Model.CardsLists} should call these methods directly.
 */
final class OuicheListComputer {

    private OuicheListComputer() { /* static utility */ }

    /**
     * Creates a detailed OuicheList by making the difference between owned cards and the given decks and collections.
     *
     * <p>This method initializes a new {@link DecksAndCollectionsList} for the detailed OuicheList and
     * populates it with cards from the provided decksList. It then removes all cards that are already
     * owned from this list by comparing with the ownedCardsCollection. The comparisons are performed
     * using artwork and Konami Ids, with certain exceptions considered.
     *
     * <p>The method processes both collections and decks within the decksList, iterating over each
     * main, extra, and side deck. The owned cards are updated after each comparison operation to
     * ensure accurate removal of duplicates.
     *
     * @param ownedCardsCollection the OwnedCardsCollection representing the user's card collection
     * @param decksList            the DecksAndCollectionsList representing the user's decks
     * @return the created detailed OuicheList
     */
    public static DecksAndCollectionsList createDetailedOuicheList(OwnedCardsCollection ownedCardsCollection, DecksAndCollectionsList decksList) {
        OuicheList.setListsIntersection(new ArrayList<>());
        Computation computation = compute(ownedCardsCollection.toList(), decksList,
                ownedCardsCollection.categoryByCard());
        OuicheList.setDetailedOuicheList(computation.detailedList());
        OuicheList.setUnusedCards(computation.unusedCards());
        return computation.detailedList();
    }

    /**
     * Populates {@code targetMap} / {@code targetCounts} with entries from the
     * detailed OuicheList whose {@link OwnershipStatus} equals {@code targetStatus}.
     *
     * <p>The same three counting rules as described in the {@link #CreateOuicheList}
     * Javadoc apply:
     * <ol>
     *   <li>Group-max within a deck group, sum across groups.</li>
     *   <li>Non-dontRemove cardsList shares with decks (max of the two).</li>
     *   <li>Global-Collection keys only added if not already in {@code targetMap}.</li>
     * </ol>
     */
    static void buildCompactMapForStatus(
            OwnershipStatus targetStatus,
            LinkedHashMap<String, CardElement> targetMap,
            LinkedHashMap<String, Integer> targetCounts) {

        // ── Non-Global collections ─────────────────────────────────────────────────
        if (OuicheList.getDetailedOuicheList().getCollections() != null) {
            for (ThemeCollection col : OuicheList.getDetailedOuicheList().getCollections()) {
                if (col.isGlobal()) {
                    continue;
                }

                Map<String, Integer> deckNormalContrib = new LinkedHashMap<>();
                Map<String, Integer> deckDontRemoveContrib = new LinkedHashMap<>();
                Map<String, CardElement> repCards = new LinkedHashMap<>();

                for (List<Deck> group : col.getLinkedDecks()) {
                    Map<String, Integer> groupMaxNormal = new HashMap<>();
                    Map<String, Integer> groupMaxDontRemove = new HashMap<>();

                    for (Deck deck : group) {
                        Map<String, Integer> deckNormal = new HashMap<>();
                        Map<String, Integer> deckDontRemove = new HashMap<>();

                        for (CardElement ce : deck.toList()) {
                            if (ce.getOwnershipStatus() != targetStatus) {
                                continue;
                            }
                            String key = OuicheList.cardKey(ce);
                            if (key == null) {
                                continue;
                            }
                            repCards.putIfAbsent(key, ce);
                            if (Boolean.TRUE.equals(ce.getDontRemove())) {
                                deckDontRemove.merge(key, 1, Integer::sum);
                            } else {
                                deckNormal.merge(key, 1, Integer::sum);
                            }
                        }
                        deckNormal.forEach((k, v) -> groupMaxNormal.merge(k, v, Math::max));
                        deckDontRemove.forEach((k, v) -> groupMaxDontRemove.merge(k, v, Math::max));
                    }
                    groupMaxNormal.forEach((k, v) -> deckNormalContrib.merge(k, v, Integer::sum));
                    groupMaxDontRemove.forEach((k, v) -> deckDontRemoveContrib.merge(k, v, Integer::sum));
                }

                Map<String, Integer> listNormal = new LinkedHashMap<>();
                Map<String, Integer> listDontRemove = new LinkedHashMap<>();
                for (CardElement ce : col.getCardsList()) {
                    if (ce.getOwnershipStatus() != targetStatus) {
                        continue;
                    }
                    String key = OuicheList.cardKey(ce);
                    if (key == null) {
                        continue;
                    }
                    repCards.putIfAbsent(key, ce);
                    if (Boolean.TRUE.equals(ce.getDontRemove())) {
                        listDontRemove.merge(key, 1, Integer::sum);
                    } else {
                        listNormal.merge(key, 1, Integer::sum);
                    }
                }

                // Rule 2: non-dontRemove key needs max(deckContrib, cardsListContrib)
                Set<String> allNormalKeys = new HashSet<>(deckNormalContrib.keySet());
                allNormalKeys.addAll(listNormal.keySet());
                for (String key : allNormalKeys) {
                    int needed = Math.max(
                            deckNormalContrib.getOrDefault(key, 0),
                            listNormal.getOrDefault(key, 0));
                    if (needed <= 0) {
                        continue;
                    }
                    addToMap(targetMap, targetCounts, key, needed, repCards.get(key));
                }

                deckDontRemoveContrib.forEach((key, needed) ->
                        addToMap(targetMap, targetCounts, key, needed, repCards.get(key)));
                listDontRemove.forEach((key, needed) ->
                        addToMap(targetMap, targetCounts, key, needed, repCards.get(key)));
            }
        }

        // ── Standalone decks ─────────────────────────────────────────────────────
        if (OuicheList.getDetailedOuicheList().getDecks() != null) {
            for (Deck deck : OuicheList.getDetailedOuicheList().getDecks()) {
                for (CardElement ce : deck.toList()) {
                    if (ce.getOwnershipStatus() != targetStatus) {
                        continue;
                    }
                    String key = OuicheList.cardKey(ce);
                    if (key == null) {
                        continue;
                    }
                    addToMap(targetMap, targetCounts, key, 1, ce);
                }
            }
        }

        // ── Global Collections (Rule 3) ────────────────────────────────────────────
        if (OuicheList.getDetailedOuicheList().getCollections() != null) {
            for (ThemeCollection col : OuicheList.getDetailedOuicheList().getCollections()) {
                if (!col.isGlobal()) {
                    continue;
                }

                Map<String, Integer> globalContrib = new LinkedHashMap<>();
                // "Don't remove" cards need their own copy: they add to the counts.
                Map<String, Integer> ownCopies = new LinkedHashMap<>();
                Map<String, CardElement> repCards = new LinkedHashMap<>();

                for (List<Deck> group : col.getLinkedDecks()) {
                    Map<String, Integer> groupMax = new HashMap<>();
                    for (Deck deck : group) {
                        Map<String, Integer> deckCounts = new HashMap<>();
                        for (CardElement ce : deck.toList()) {
                            if (ce.getOwnershipStatus() != targetStatus) {
                                continue;
                            }
                            String key = OuicheList.cardKey(ce);
                            if (key == null) {
                                continue;
                            }
                            repCards.putIfAbsent(key, ce);
                            deckCounts.merge(key, 1, Integer::sum);
                        }
                        deckCounts.forEach((k, v) -> groupMax.merge(k, v, Math::max));
                    }
                    groupMax.forEach((k, v) -> globalContrib.merge(k, v, Integer::sum));
                }
                for (CardElement ce : col.getCardsList()) {
                    if (ce.getOwnershipStatus() != targetStatus) {
                        continue;
                    }
                    String key = OuicheList.cardKey(ce);
                    if (key == null) {
                        continue;
                    }
                    repCards.putIfAbsent(key, ce);
                    (Boolean.TRUE.equals(ce.getDontRemove()) ? ownCopies : globalContrib).merge(key, 1, Integer::sum);
                }

                // Rule 3: only add keys not already in the target map
                globalContrib.forEach((key, count) -> {
                    if (!targetMap.containsKey(key)) {
                        targetMap.put(key, new CardElement(repCards.get(key)));
                        targetCounts.put(key, count);
                    }
                });
                ownCopies.forEach((key, count) -> {
                    targetMap.putIfAbsent(key, new CardElement(repCards.get(key)));
                    targetCounts.merge(key, count, Integer::sum);
                });
            }
        }
    }

    /**
     * Adds {@code count} copies of the card identified by {@code key} to the global
     * OuicheList map, delegating to {@link #addToMap}.
     */
    static void addToGlobalMap(String key, int count, CardElement rep) {
        addToMap(OuicheList.getMaOuicheList(), OuicheList.getMaOuicheListCounts(), key, count, rep);
    }

    /**
     * Adds {@code count} copies of the card identified by {@code key} to
     * {@code map} / {@code countsMap}.  Creates a fresh representative entry
     * via the copy constructor (preserving condition, rarity, and artwork flags)
     * on the first insertion, and accumulates counts on subsequent ones.
     */
    static void addToMap(
            LinkedHashMap<String, CardElement> map,
            LinkedHashMap<String, Integer> countsMap,
            String key, int count, CardElement rep) {

        if (!map.containsKey(key)) {
            map.put(key, new CardElement(rep));
            countsMap.put(key, count);
        } else {
            countsMap.merge(key, count, Integer::sum);
        }
    }

    /**
     * The generation itself, without reading or writing the state of {@link OuicheList}, so that it can also be
     * run on a part of the cards.
     *
     * @param ownedCards every owned copy available, in collection order
     * @param decksList  the Decks and Collections that want cards
     * @return the detailed list and the owned copies no slot took
     */
    static Computation compute(List<CardElement> ownedCards, DecksAndCollectionsList decksList) {
        return compute(ownedCards, decksList, Map.of());
    }

    /**
     * Same, knowing the category each owned copy is in.
     */
    static Computation compute(List<CardElement> ownedCards, DecksAndCollectionsList decksList,
                               Map<CardElement, String> categoryByOwnedCard) {
        DecksAndCollectionsList detailedList = new DecksAndCollectionsList();
        // -----------------------------------------------------------------------
        // Deep-copy phase — non-Global collections first, then standalone decks,
        // then Global Collections. This ordering means detailedList.toList()
        // and the UI display already present Global Collections last with no extra work.
        // -----------------------------------------------------------------------

        if (decksList.getCollections() != null) {
            // Non-Global collections first
            for (ThemeCollection originalCollection : decksList.getCollections()) {
                if (originalCollection.isGlobal()) continue;
                ThemeCollection collectionCopy = new ThemeCollection();
                collectionCopy.setName(originalCollection.getName());
                collectionCopy.setGlobal(false);
                // Bug 1 fix: preserve deck-group boundaries so that within-group
                // propagation (Bug 2) can work correctly on the copy.
                for (List<Deck> deckGroup : originalCollection.getLinkedDecks()) {
                    boolean firstInGroup = true;
                    for (Deck originalDeck : deckGroup) {
                        Deck deckCopy = new Deck();
                        deckCopy.setName(originalDeck.getName());
                        deckCopy.setMainDeck(OuicheList.copyCardElements(originalDeck.getMainDeck()));
                        deckCopy.setExtraDeck(OuicheList.copyCardElements(originalDeck.getExtraDeck()));
                        deckCopy.setSideDeck(OuicheList.copyCardElements(originalDeck.getSideDeck()));
                        if (firstInGroup) {
                            collectionCopy.addDeck(deckCopy);
                            firstInGroup = false;
                        } else {
                            collectionCopy.addDeckToExistingUnit(deckCopy, collectionCopy.getLinkedDecks().size() - 1);
                        }
                    }
                }
                collectionCopy.setCardsList(OuicheList.copyCardElements(originalCollection.getCardsList()));
                detailedList.addCollection(collectionCopy);
            }
        }

        if (decksList.getDecks() != null) {
            for (Deck originalDeck : decksList.getDecks()) {
                Deck deckCopy = new Deck();
                deckCopy.setName(originalDeck.getName());
                deckCopy.setMainDeck(OuicheList.copyCardElements(originalDeck.getMainDeck()));
                deckCopy.setExtraDeck(OuicheList.copyCardElements(originalDeck.getExtraDeck()));
                deckCopy.setSideDeck(OuicheList.copyCardElements(originalDeck.getSideDeck()));
                detailedList.addDeck(deckCopy);
            }
        }

        if (decksList.getCollections() != null) {
            // Global Collections last
            for (ThemeCollection originalCollection : decksList.getCollections()) {
                if (!originalCollection.isGlobal()) continue;
                ThemeCollection collectionCopy = new ThemeCollection();
                collectionCopy.setName(originalCollection.getName());
                collectionCopy.setGlobal(true);
                // Bug 1 fix: preserve deck-group boundaries for Global Collections too.
                for (List<Deck> deckGroup : originalCollection.getLinkedDecks()) {
                    boolean firstInGroup = true;
                    for (Deck originalDeck : deckGroup) {
                        Deck deckCopy = new Deck();
                        deckCopy.setName(originalDeck.getName());
                        deckCopy.setMainDeck(OuicheList.copyCardElements(originalDeck.getMainDeck()));
                        deckCopy.setExtraDeck(OuicheList.copyCardElements(originalDeck.getExtraDeck()));
                        deckCopy.setSideDeck(OuicheList.copyCardElements(originalDeck.getSideDeck()));
                        if (firstInGroup) {
                            collectionCopy.addDeck(deckCopy);
                            firstInGroup = false;
                        } else {
                            collectionCopy.addDeckToExistingUnit(deckCopy, collectionCopy.getLinkedDecks().size() - 1);
                        }
                    }
                }
                collectionCopy.setCardsList(OuicheList.copyCardElements(originalCollection.getCardsList()));
                detailedList.addCollection(collectionCopy);
            }
        }

        // -----------------------------------------------------------------------
        // Ownership-removal phase.
        //
        // availableCards starts as a fresh copy of the entire owned collection.
        // The whole phase runs TWICE:
        //   Round 1 (qualityRequired = true,  status = OWNED):
        //     A pool card is only accepted when it meets the wanted slot's
        //     condition/rarity requirements (or when the slot has none).
        //     Matched slots are marked OWNED.
        //   Round 2 (qualityRequired = false, status = OWNED_SUBSTANDARD):
        //     Runs on the slots still MISSING after Round 1, using the pool
        //     cards that were not consumed in Round 1.
        //     Any card match — regardless of quality — is accepted.
        //     Matched slots are marked OWNED_SUBSTANDARD.
        //
        // A round requiring the quality, then a round accepting any copy, so that a copy
        // goes first to a slot it fits. Within a round the slots asking for a specific
        // artwork are served first, across the whole list, then the others; within each,
        // from the most to the least demanding (OuicheListDemand), and for one demand in
        // this order:
        //   (1) Non-Global collections: per collection, per deck group, sharing copies
        //       within the group and with the cardsList, then the cardsList
        //   (2) Standalone decks
        // Global Collections are filled last: globalOwnedPool first, then availableCards.
        // -----------------------------------------------------------------------
        List<CardElement> availableCards = OuicheList.copyCardElements(ownedCards);
        OuicheListPoolIndex unusedPool = new OuicheListPoolIndex(availableCards);
        OuicheListSharing sharing = new OuicheListSharing();
        OuicheListDemand.spareAskedCopies(detailedList, unusedPool);
        OuicheListCategories categories = new OuicheListCategories(detailedList, categoryByOwnedCard);
        for (int i = 0; i < ownedCards.size(); i++) {
            categories.addCopy(availableCards.get(i), categoryByOwnedCard.get(ownedCards.get(i)));
        }
        List<CardElement> pooledCards = List.copyOf(availableCards);

        OwnershipStatus[] rounds = {OwnershipStatus.OWNED, OwnershipStatus.OWNED_SUBSTANDARD};
        List<OuicheListDemand> demands = OuicheListDemand.ordered(detailedList, false, categories);

        for (OwnershipStatus roundStatus : rounds) {
            for (boolean specificArtworkStep : new boolean[]{true, false}) {
                for (OuicheListDemand demand : demands) {
                    Pass pass = new Pass(demand, specificArtworkStep, roundStatus, sharing, categories);

                    // --- (1) Non-Global collections ---
                    if (detailedList.getCollections() != null) {
                        for (ThemeCollection col : detailedList.getCollections()) {
                            if (col.isGlobal()) {
                                continue;
                            }
                            sharing.shareCardsListWithDecks(col, roundStatus);

                            for (List<Deck> deckGroup : col.getLinkedDecks()) {
                                // Sharing before each deck keeps it from taking a copy a linked
                                // deck already holds.
                                for (Deck deck : deckGroup) {
                                    sharing.shareWithinGroup(deckGroup, roundStatus);
                                    applyDeckPass(deck, unusedPool, pass);
                                }
                                sharing.shareWithinGroup(deckGroup, roundStatus);
                            }

                            sharing.shareDecksWithCardsList(col, roundStatus);
                            applySectionPass(col.getCardsList(), unusedPool, pass);

                            // Shared at once: a partial generation has fewer demands, so nothing
                            // may wait for the next one to be shared.
                            sharing.shareCardsListWithDecks(col, roundStatus);
                            col.getLinkedDecks().forEach(
                                    deckGroup -> sharing.shareWithinGroup(deckGroup, roundStatus));
                            sharing.shareDecksWithCardsList(col, roundStatus);
                        }
                    }

                    // --- (2) Standalone decks ---
                    if (detailedList.getDecks() != null) {
                        for (Deck deck : detailedList.getDecks()) {
                            applyDeckPass(deck, unusedPool, pass);
                        }
                    }

                    // --- (3) "Don't remove" cards of Global Collections ---
                    if (demand.dontRemove() && detailedList.getCollections() != null) {
                        for (ThemeCollection col : detailedList.getCollections()) {
                            if (!col.isGlobal()) {
                                continue;
                            }
                            col.getLinkedDecks().forEach(deckGroup ->
                                    deckGroup.forEach(deck -> applyDeckPass(deck, unusedPool, pass)));
                            applySectionPass(col.getCardsList(), unusedPool, pass);
                        }
                    }
                }
            }
        }

        // --- (3) Global Collections ---
        // Each Global Collection validates against a fresh full-ownership pool first
        // (one per quality round). Cards still unvalidated after that fall back to the
        // depleted availableCards from passes 1-2. Both pools shrink as they are used.
        //
        // Unlike non-Global passes, matched slots are REPLACED by the actual owned
        // CardElement instance from the pool, preserving the identity link to the
        // original owned card so CreateOuicheList can deduplicate by instance.
        OuicheListPoolIndex[] globalOwnedPools = new OuicheListPoolIndex[rounds.length];
        for (int round = 0; round < rounds.length; round++) {
            globalOwnedPools[round] = globalOwnedPool(ownedCards, categoryByOwnedCard, categories,
                    copiesKeptByDontRemove(detailedList, pooledCards, sharing));
        }

        OuicheListDemand.spareAskedCopies(detailedList, globalOwnedPools);
        List<OuicheListDemand> globalDemands = OuicheListDemand.ordered(detailedList, true, categories);
        for (int round = 0; round < rounds.length; round++) {
            OuicheListPoolIndex globalOwnedPool = globalOwnedPools[round];
            for (boolean specificArtworkStep : new boolean[]{true, false}) {
                for (OuicheListDemand demand : globalDemands) {
                    Pass pass = new Pass(demand, specificArtworkStep, rounds[round], sharing, categories);
                    applyGlobalCollectionPasses(detailedList, globalOwnedPool, unusedPool, pass);
                }
            }
        }

        return new Computation(detailedList, unusedPool.toList());
    }

    /**
     * Result of one generation.
     */
    record Computation(DecksAndCollectionsList detailedList, List<CardElement> unusedCards) {
    }

    // =========================================================================
    // Quality helpers
    // =========================================================================

    /**
     * Returns {@code true} when {@code ownedCopy} meets the condition and rarity
     * requirements that {@code wantedSlot} specifies.
     *
     * <p>Rules:
     * <ul>
     *   <li>If the wanted slot has no condition requirement, any owned condition is
     *       accepted.</li>
     *   <li>If the wanted slot has a condition requirement, the owned copy must have
     *       a condition whose {@link CardCondition#ordinal()} is less than or equal
     *       to the wanted condition's ordinal (i.e. at least as good: MINT &lt;
     *       NEAR_MINT &lt; … &lt; DAMAGED).</li>
     *   <li>The same rule applies to rarity: if the wanted slot specifies a rarity,
     *       the owned copy must have exactly that rarity (or a higher-ordinal one,
     *       since rarer = lower ordinal for most sets — exact match is safest here,
     *       so we require equality for rarity).</li>
     * </ul>
     *
     * @param wantedSlot the slot in the OuicheList that must be filled
     * @param ownedCopy  the candidate owned {@link CardElement} from the pool
     * @return {@code true} if the owned copy satisfies the quality requirement
     */
    static boolean ownedCopySatisfiesQuality(
            CardElement wantedSlot, CardElement ownedCopy) {

        CardCondition requiredCondition = wantedSlot.getEffectiveCondition();
        CardCondition ownedCondition = ownedCopy.getEffectiveCondition();
        if (ownedCondition.ordinal() > requiredCondition.ordinal()) {
            return false;
        }

        CardRarity requiredRarity = wantedSlot.getRarity();
        if (requiredRarity != null) {
            if (requiredRarity != ownedCopy.getRarity()) {
                return false;
            }
        }

        return true;
    }

    // =========================================================================
    // Pool indexing
    // =========================================================================

    /**
     * The places, in the owned cards, of the copies that "don't remove" cards of Global Collections took: such a
     * copy validates nothing else in a Global Collection.
     */
    private static BitSet copiesKeptByDontRemove(
            DecksAndCollectionsList detailedList, List<CardElement> pooledCards, OuicheListSharing sharing) {

        Map<CardElement, Integer> places = new IdentityHashMap<>();
        for (int i = 0; i < pooledCards.size(); i++) {
            places.put(pooledCards.get(i), i);
        }
        BitSet kept = new BitSet();
        OuicheListDemand.forEachSlot(detailedList, true, slot -> {
            CardElement copy = Boolean.TRUE.equals(slot.getDontRemove()) ? sharing.copyOf(slot) : null;
            if (copy != null) {
                kept.set(places.get(copy));
            }
        });
        return kept;
    }

    private static OuicheListPoolIndex globalOwnedPool(
            List<CardElement> ownedCards, Map<CardElement, String> categoryByOwnedCard,
            OuicheListCategories categories, BitSet kept) {

        List<CardElement> copies = OuicheList.copyCardElements(ownedCards);
        List<CardElement> usable = new ArrayList<>();
        for (int i = 0; i < copies.size(); i++) {
            if (!kept.get(i)) {
                categories.addCopy(copies.get(i), categoryByOwnedCard.get(ownedCards.get(i)));
                usable.add(copies.get(i));
            }
        }
        return new OuicheListPoolIndex(usable);
    }

    /**
     * Gives the slots of {@code section} that {@code pass} serves a copy from {@code pool},
     * matched by artwork for specific artwork slots and by KonamiId for the others.
     */
    private static void applySectionPass(List<CardElement> section, OuicheListPoolIndex pool, Pass pass) {
        for (CardElement wantedSlot : section) {
            if (!pass.serves(wantedSlot)) {
                continue;
            }
            CardElement poolCard = null;
            if (pass.specificArtworkOnly()) {
                String wantedPath = wantedSlot.getCard().getImagePath();
                if (wantedPath != null) {
                    poolCard = pool.takeByImagePath(wantedPath, wantedSlot, pass.qualityRequired(), false,
                            pass.copiesFor(wantedSlot));
                }
            } else {
                poolCard = pool.takeByKonamiId(
                        wantedSlot.getCard().getKonamiId(), wantedSlot, pass.qualityRequired(),
                        pass.copiesFor(wantedSlot));
            }
            if (poolCard != null) {
                markMatchedSlot(wantedSlot, poolCard, pass.status());
                pass.sharing().recordCopy(wantedSlot, poolCard);
            }
        }
    }

    /**
     * Applies one section pass to the main, extra, then side sections of {@code deck}.
     */
    private static void applyDeckPass(Deck deck, OuicheListPoolIndex pool, Pass pass) {
        applySectionPass(deck.getMainDeck(), pool, pass);
        applySectionPass(deck.getExtraDeck(), pool, pass);
        applySectionPass(deck.getSideDeck(), pool, pass);
    }

    /**
     * Marks {@code wantedSlot} with {@code status} after {@code ownedCopy} was taken from the
     * pool for it. A substandard slot keeps the condition and rarity it WANTS and remembers
     * the owned copy, so the owned condition and rarity are not lost.
     */
    private static void markMatchedSlot(
            CardElement wantedSlot, CardElement ownedCopy, OwnershipStatus status) {

        wantedSlot.setOwnershipStatus(status);
        if (status == OwnershipStatus.OWNED_SUBSTANDARD) {
            wantedSlot.setMatchedOwnedCopy(ownedCopy);
        }
    }

    // =========================================================================
    // Section-level pass helpers
    // =========================================================================

    private static void applyGlobalCollectionPasses(
            DecksAndCollectionsList detailedList,
            OuicheListPoolIndex globalPool,
            OuicheListPoolIndex unusedPool,
            Pass pass) {

        if (detailedList.getCollections() == null) {
            return;
        }
        for (ThemeCollection collection : detailedList.getCollections()) {
            if (!collection.isGlobal()) {
                continue;
            }
            for (List<Deck> deckGroup : collection.getLinkedDecks()) {
                for (Deck deck : deckGroup) {
                    deck.setMainDeck(applyGlobalPasses(deck.getMainDeck(), globalPool, unusedPool, pass));
                    deck.setExtraDeck(applyGlobalPasses(deck.getExtraDeck(), globalPool, unusedPool, pass));
                    deck.setSideDeck(applyGlobalPasses(deck.getSideDeck(), globalPool, unusedPool, pass));
                }
            }
            collection.setCardsList(applyGlobalPasses(collection.getCardsList(), globalPool, unusedPool, pass));
        }
    }

    /**
     * Applies one Global pass to {@code section}, trying {@code globalPool} first and falling back
     * to {@code unusedPool} for each unmatched slot. "Don't remove" slots are not matched.
     *
     * <p>Unlike the non-Global pass, matched slots are <em>replaced</em> by the actual pool
     * {@link CardElement} instance so that {@code CreateOuicheList} can deduplicate by instance.
     */
    private static List<CardElement> applyGlobalPasses(
            List<CardElement> section,
            OuicheListPoolIndex globalPool,
            OuicheListPoolIndex unusedPool,
            Pass pass) {

        return globalPassReplace(globalPassReplace(section, globalPool, pass), unusedPool, pass);
    }

    /**
     * Gives each slot of {@code sectionList} that {@code pass} serves a copy from {@code pool}. In
     * the quality round the slot is replaced by the pool instance; otherwise the wanted slot stays
     * in place and remembers the copy.
     */
    private static List<CardElement> globalPassReplace(
            List<CardElement> sectionList, OuicheListPoolIndex pool, Pass pass) {

        List<CardElement> result = new ArrayList<>(sectionList.size());

        for (CardElement sectionCard : sectionList) {
            if (!pass.serves(sectionCard) || pass.demand().dontRemove()) {
                result.add(sectionCard);
                continue;
            }

            CardElement poolCard;
            if (pass.specificArtworkOnly()) {
                String imagePath = sectionCard.getCard().getImagePath();
                poolCard = imagePath != null
                        ? pool.takeByImagePath(imagePath, sectionCard, pass.qualityRequired(), true,
                        pass.copiesFor(sectionCard))
                        : null;
            } else {
                poolCard = pool.takeByKonamiId(
                        sectionCard.getCard().getKonamiId(), sectionCard, pass.qualityRequired(),
                        pass.copiesFor(sectionCard));
            }

            if (poolCard != null && pass.status() == OwnershipStatus.OWNED_SUBSTANDARD) {
                markMatchedSlot(sectionCard, poolCard, pass.status());
                result.add(sectionCard);
            } else if (poolCard != null) {
                poolCard.setOwnershipStatus(pass.status());
                result.add(poolCard);
            } else {
                result.add(sectionCard);
            }
        }

        return result;
    }

    // =========================================================================
    // Global-Collection pass helper
    // =========================================================================

    /**
     * One step of the generation: the slots of one demand, with or without a specific artwork, in
     * one quality round.
     */
    private record Pass(OuicheListDemand demand, boolean specificArtworkOnly, OwnershipStatus status,
                        OuicheListSharing sharing, OuicheListCategories categories) {

        boolean qualityRequired() {
            return status == OwnershipStatus.OWNED;
        }

        boolean serves(CardElement slot) {
            return slot.getOwnershipStatus() == OwnershipStatus.MISSING
                    && slot.getCard() != null
                    && slot.getCard().getKonamiId() != null
                    && specificArtworkOnly == OuicheListSharing.wantsSpecificArtwork(slot)
                    && demand.isThatOf(slot)
                    && (!demand.ownCategory() || categories.hasCategoryFor(slot));
        }

        /**
         * The copies this pass may give to {@code slot}.
         */
        Predicate<CardElement> copiesFor(CardElement slot) {
            return copy -> !demand.ownCategory() || categories.matches(slot, copy);
        }
    }
}
