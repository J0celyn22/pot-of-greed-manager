package Model.CardsLists;

import java.util.*;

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
        Computation computation = compute(ownedCardsCollection.toList(), decksList);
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
                    globalContrib.merge(key, 1, Integer::sum);
                }

                // Rule 3: only add keys not already in the target map
                globalContrib.forEach((key, count) -> {
                    if (!targetMap.containsKey(key)) {
                        targetMap.put(key, new CardElement(repCards.get(key)));
                        targetCounts.put(key, count);
                    }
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
        // The slots asking for a specific artwork are served first, across the whole
        // list, then the slots accepting any artwork. Each of these two steps runs a
        // round requiring the quality, then a round accepting any copy:
        //   (1) Non-Global collections: per collection, per deck group
        //       (a) non-dontRemove pass  (b) sharing within the group  (c) dontRemove pass
        //       (d) sharing with the cardsList, then cardsList passes
        //   (2) Standalone decks: non-dontRemove then dontRemove
        //   (3) Global Collections, filled last: globalOwnedPool first, then availableCards
        // -----------------------------------------------------------------------
        List<CardElement> availableCards = OuicheList.copyCardElements(ownedCards);
        OuicheListPoolIndex unusedPool = new OuicheListPoolIndex(availableCards);

        OwnershipStatus[] rounds = {OwnershipStatus.OWNED, OwnershipStatus.OWNED_SUBSTANDARD};

        for (boolean specificArtworkStep : new boolean[]{true, false}) {
            for (OwnershipStatus roundStatus : rounds) {
                boolean qualityRequired = (roundStatus == OwnershipStatus.OWNED);

                // --- (1) Non-Global collections ---
                if (detailedList.getCollections() != null) {
                    for (ThemeCollection col : detailedList.getCollections()) {
                        if (col.isGlobal()) {
                            continue;
                        }
                        if (!specificArtworkStep) {
                            OuicheListSharing.shareSpecificArtworkWithDecks(col);
                        }

                        for (List<Deck> deckGroup : col.getLinkedDecks()) {
                            // Sharing before each deck keeps it from taking a copy a linked
                            // deck already holds.
                            for (Deck deck : deckGroup) {
                                OuicheListSharing.shareWithinGroup(deckGroup);
                                applyDeckPass(deck, unusedPool, false, specificArtworkStep,
                                        qualityRequired, roundStatus);
                            }
                            OuicheListSharing.shareWithinGroup(deckGroup);
                            for (Deck deck : deckGroup) {
                                applyDeckPass(deck, unusedPool, true, specificArtworkStep,
                                        qualityRequired, roundStatus);
                            }
                        }

                        OuicheListSharing.shareDecksWithCardsList(col);
                        col.setCardsList(applySectionPass(col.getCardsList(), unusedPool, false,
                                specificArtworkStep, qualityRequired, roundStatus));
                        col.setCardsList(applySectionPass(col.getCardsList(), unusedPool, true,
                                specificArtworkStep, qualityRequired, roundStatus));
                    }
                }

                // --- (2) Standalone decks ---
                if (detailedList.getDecks() != null) {
                    for (Deck deck : detailedList.getDecks()) {
                        applyDeckPass(deck, unusedPool, false, specificArtworkStep, qualityRequired, roundStatus);
                        applyDeckPass(deck, unusedPool, true, specificArtworkStep, qualityRequired, roundStatus);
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
            globalOwnedPools[round] = new OuicheListPoolIndex(OuicheList.copyCardElements(ownedCards));
        }

        for (boolean specificArtworkStep : new boolean[]{true, false}) {
            for (int round = 0; round < rounds.length; round++) {
                OwnershipStatus roundStatus = rounds[round];
                boolean qualityRequired = (roundStatus == OwnershipStatus.OWNED);
                OuicheListPoolIndex globalOwnedPool = globalOwnedPools[round];

                if (detailedList.getCollections() != null) {
                    for (ThemeCollection col : detailedList.getCollections()) {
                        if (!col.isGlobal()) {
                            continue;
                        }

                        for (List<Deck> deckGroup : col.getLinkedDecks()) {
                            for (Deck deck : deckGroup) {
                                deck.setMainDeck(applyGlobalPasses(
                                        deck.getMainDeck(), globalOwnedPool, unusedPool,
                                        specificArtworkStep, qualityRequired, roundStatus));
                                deck.setExtraDeck(applyGlobalPasses(
                                        deck.getExtraDeck(), globalOwnedPool, unusedPool,
                                        specificArtworkStep, qualityRequired, roundStatus));
                                deck.setSideDeck(applyGlobalPasses(
                                        deck.getSideDeck(), globalOwnedPool, unusedPool,
                                        specificArtworkStep, qualityRequired, roundStatus));
                            }
                        }

                        col.setCardsList(applyGlobalPasses(
                                col.getCardsList(), globalOwnedPool, unusedPool,
                                specificArtworkStep, qualityRequired, roundStatus));
                    }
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
     * Applies one pass, by artwork or by KonamiId, to a single
     * {@code section} list, consuming matching cards from {@code pool}.
     *
     * <p>Each slot in the section is eligible only if:
     * <ul>
     *   <li>Its {@link CardElement#toString()} does NOT contain {@code "+"} when
     *       {@code dontRemoveOnly} is {@code false} (normal pass).</li>
     *   <li>Its {@link CardElement#toString()} DOES contain {@code "+"} when
     *       {@code dontRemoveOnly} is {@code true} (Bug-4 dontRemove pass).</li>
     *   <li>It is not already marked {@link OwnershipStatus#OWNED} or
     *       {@link OwnershipStatus#OWNED_SUBSTANDARD} from a previous round.</li>
     * </ul>
     *
     * <p>When a pool card matches:
     * <ul>
     *   <li>If {@code qualityRequired} is {@code true}, the pool card is only
     *       accepted when {@link #ownedCopySatisfiesQuality} returns {@code true}
     *       for the (wanted slot, pool card) pair.</li>
     *   <li>The matched slot is marked with {@code status} and the pool card is
     *       consumed.</li>
     * </ul>
     *
     * @param section         the wanted-card section to process (modified in place
     *                        via the returned replacement list)
     * @param pool            the available owned cards, indexed by artwork and
     *                        KonamiId for O(1) average lookups (mutated in place)
     * @param dontRemoveOnly  {@code true} to process only {@code "+"}-flagged slots
     * @param specificArtworkOnly {@code true} to process only specific artwork slots, matched by
     *                        artwork; {@code false} for the others, matched by KonamiId
     * @param qualityRequired {@code true} to enforce quality matching
     * @param status          the {@link OwnershipStatus} to assign on a match
     * @return the updated section list
     */
    private static List<CardElement> applySectionPass(
            List<CardElement> section,
            OuicheListPoolIndex pool,
            boolean dontRemoveOnly,
            boolean specificArtworkOnly,
            boolean qualityRequired,
            OwnershipStatus status) {

        List<CardElement> updatedSection = new ArrayList<>(section.size());

        for (CardElement wantedSlot : section) {
            // Already resolved in this round or a previous one — skip.
            if (wantedSlot.getOwnershipStatus() != OwnershipStatus.MISSING) {
                updatedSection.add(wantedSlot);
                continue;
            }
            if (wantedSlot.getCard() == null
                    || wantedSlot.getCard().getKonamiId() == null) {
                updatedSection.add(wantedSlot);
                continue;
            }

            // Eligibility: dontRemoveOnly controls which flag set is processed.
            String slotString = wantedSlot.toString();
            boolean hasDontRemove = slotString.contains("+");
            if (dontRemoveOnly != hasDontRemove) {
                updatedSection.add(wantedSlot);
                continue;
            }

            if (specificArtworkOnly != OuicheListSharing.wantsSpecificArtwork(wantedSlot)) {
                updatedSection.add(wantedSlot);
                continue;
            }

            CardElement poolCard = null;
            if (specificArtworkOnly) {
                String wantedPath = wantedSlot.getCard().getImagePath();
                if (wantedPath != null) {
                    poolCard = pool.takeByImagePath(wantedPath, wantedSlot, qualityRequired);
                }
            } else {
                poolCard = pool.takeByKonamiId(wantedSlot.getCard().getKonamiId(), wantedSlot, qualityRequired);
            }
            if (poolCard != null) {
                markMatchedSlot(wantedSlot, poolCard, status);
            }

            updatedSection.add(wantedSlot);
        }

        return updatedSection;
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
    // Section-level pass helpers (non-Global collections and standalone decks)
    // =========================================================================

    /**
     * Applies one section pass to the main, extra, then side sections of {@code deck}.
     */
    private static void applyDeckPass(
            Deck deck,
            OuicheListPoolIndex pool,
            boolean dontRemoveOnly,
            boolean specificArtworkOnly,
            boolean qualityRequired,
            OwnershipStatus status) {

        deck.setMainDeck(applySectionPass(deck.getMainDeck(), pool, dontRemoveOnly,
                specificArtworkOnly, qualityRequired, status));
        deck.setExtraDeck(applySectionPass(deck.getExtraDeck(), pool, dontRemoveOnly,
                specificArtworkOnly, qualityRequired, status));
        deck.setSideDeck(applySectionPass(deck.getSideDeck(), pool, dontRemoveOnly,
                specificArtworkOnly, qualityRequired, status));
    }

    /**
     * Applies one Global pass, by artwork or by KonamiId, to {@code section}, trying
     * {@code globalPool} first and falling back to {@code unusedPool} for each
     * unmatched slot.
     *
     * <p>Unlike the non-Global pass, matched slots are <em>replaced</em> by the
     * actual pool {@link CardElement} instance (marked with {@code status}) so
     * that {@code CreateOuicheList} can deduplicate by instance identity.
     *
     * <p>Slots already resolved from a previous round (status ≠ {@code MISSING})
     * are passed through unchanged.
     *
     * @param section         the wanted-card section (artwork pass only touches
     *                        {@code "*"}-flagged slots; KonamiId pass touches the rest)
     * @param globalPool       the fresh per-collection owned pool, indexed for O(1)
     *                        average lookups (preferred source, mutated in place)
     * @param unusedPool      the depleted global pool, indexed for O(1) average
     *                        lookups (fallback source, mutated in place)
     * @param qualityRequired {@code true} to enforce quality matching
     * @param status          the {@link OwnershipStatus} to assign on a match
     * @return the updated section list
     */
    private static List<CardElement> applyGlobalPasses(
            List<CardElement> section,
            OuicheListPoolIndex globalPool,
            OuicheListPoolIndex unusedPool,
            boolean specificArtworkOnly,
            boolean qualityRequired,
            OwnershipStatus status) {

        List<String> mustContain = specificArtworkOnly ? List.of("*") : null;
        List<String> mustNotContain = specificArtworkOnly ? List.of("+") : List.of("+", "*");

        List<CardElement> afterGlobalPool = globalPassReplace(
                section, globalPool, specificArtworkOnly,
                mustContain, mustNotContain, qualityRequired, status);

        return globalPassReplace(
                afterGlobalPool, unusedPool, specificArtworkOnly,
                mustContain, mustNotContain, qualityRequired, status);
    }

    // =========================================================================
    // Global-Collection pass helper
    // =========================================================================

    /**
     * Global-Collection pass: for each element in {@code sectionList}, tries to find
     * a matching element in {@code pool}. On a match the owned copy is removed from the
     * pool; for {@link OwnershipStatus#OWNED} the sectionList slot is replaced by the
     * actual pool instance (marked with {@code status}), whereas for
     * {@link OwnershipStatus#OWNED_SUBSTANDARD} the wanted slot stays in place, marked
     * and remembering the pool copy. Unmatched slots are left as-is.
     *
     * <p>{@code mustContain} / {@code mustNotContain} filter which sectionList
     * elements are eligible for this pass (same semantics as the old
     * {@code ListDifIntersect} helpers). Already-resolved elements (status ≠
     * {@code MISSING}) are always passed through unchanged.
     *
     * @param byArtwork       {@code true} to match by imagePath (and require a
     *                        KonamiId on the candidate), {@code false} to match
     *                        by KonamiId
     * @param qualityRequired when {@code true} a pool card is only accepted when
     *                        {@link #ownedCopySatisfiesQuality} returns {@code true}
     * @param status          the {@link OwnershipStatus} to assign to the pool
     *                        instance on a match
     * @return the updated sectionList
     */
    private static List<CardElement> globalPassReplace(
            List<CardElement> sectionList,
            OuicheListPoolIndex pool,
            boolean byArtwork,
            List<String> mustContain,
            List<String> mustNotContain,
            boolean qualityRequired,
            OwnershipStatus status) {

        List<CardElement> result = new ArrayList<>(sectionList.size());

        for (CardElement sectionCard : sectionList) {
            // Already resolved in this round or a previous one — keep as-is.
            if (sectionCard.getOwnershipStatus() != OwnershipStatus.MISSING) {
                result.add(sectionCard);
                continue;
            }
            if (sectionCard.getCard() == null
                    || sectionCard.getCard().getKonamiId() == null) {
                result.add(sectionCard);
                continue;
            }

            String valueA = sectionCard.toString();
            boolean eligible =
                    (mustContain == null
                            || mustContain.stream().allMatch(valueA::contains))
                            && (mustNotContain == null
                            || mustNotContain.stream().noneMatch(valueA::contains));

            if (!eligible) {
                result.add(sectionCard);
                continue;
            }

            // Try to find a match in the pool.
            CardElement poolCard;
            if (byArtwork) {
                String imagePath = sectionCard.getCard().getImagePath();
                poolCard = imagePath != null
                        ? pool.takeByImagePath(imagePath, sectionCard, qualityRequired, true)
                        : null;
            } else {
                poolCard = pool.takeByKonamiId(sectionCard.getCard().getKonamiId(), sectionCard, qualityRequired);
            }

            if (poolCard != null && status == OwnershipStatus.OWNED_SUBSTANDARD) {
                // The wanted slot stays in place (it carries the wanted condition, rarity,
                // artwork and print code) and remembers the owned copy.
                markMatchedSlot(sectionCard, poolCard, status);
                result.add(sectionCard);
            } else if (poolCard != null) {
                poolCard.setOwnershipStatus(status);
                result.add(poolCard);   // replace the slot with the real pool instance
            } else {
                result.add(sectionCard);    // no match — keep the MISSING slot as-is
            }
        }

        return result;
    }
}