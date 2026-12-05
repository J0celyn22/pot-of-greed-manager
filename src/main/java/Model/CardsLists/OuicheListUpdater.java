package Model.CardsLists;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

/**
 * Incremental-update helpers for {@link OuicheList}.
 *
 * <p>These methods keep an already-generated {@link OuicheList#getDetailedOuicheList()}
 * (and the derived compact maps) close to what a full
 * {@link OuicheList#CreateOuicheList} regeneration would produce, after a single card
 * is added to or removed from the {@link OwnedCardsCollection} (My Collection tab) or
 * from a {@link Deck} / {@link ThemeCollection#getCardsList()} (Decks and Collections
 * tab).
 *
 * <p>All methods are no-ops when called with a {@code null} detailed OuicheList; callers
 * (see {@link OuicheList#onOwnedCardAdded} and siblings) already guard for this.
 */
final class OuicheListUpdater {

    private OuicheListUpdater() {
    }

    // =========================================================================
    // My Collection — card added
    // =========================================================================

    /**
     * Handles a card being added to the {@link OwnedCardsCollection}.
     *
     * <p>Tries to fill the first eligible MISSING slot in the detailed OuicheList,
     * walking the slots in the same order as {@link OuicheList#CreateDetailedOuicheList}:
     * non-loose collections (linked decks then cardsList), standalone decks, then loose
     * collections (linked decks then cardsList). Round 1 requires the slot's quality
     * requirement to be met (marks {@link OwnershipStatus#OWNED}); round 2 accepts any
     * match (marks {@link OwnershipStatus#OWNED_SUBSTANDARD}).
     *
     * <p>If no slot can be filled, {@code addedCard} is appended to
     * {@link OuicheList#getUnusedCards()} (the "Available cards" list).
     *
     * @param addedCard the newly-owned {@link CardElement}
     * @return the {@link Deck} section or {@link ThemeCollection} whose slot was
     *         filled, or {@code null} if nothing was filled
     */
    static OuicheList.OuicheListSlotFill onOwnedCardAdded(CardElement addedCard) {
        if (addedCard.getCard() == null || addedCard.getCard().getKonamiId() == null) {
            addToUnusedCards(addedCard);
            return null;
        }

        // Round 1: quality-respecting match → OWNED.
        OuicheList.OuicheListSlotFill filled = findFillableSlot(addedCard, true);
        if (filled != null) {
            filled.slot.setOwnershipStatus(OwnershipStatus.OWNED);
            moveSlotBetweenCompactMaps(filled.slot, OwnershipStatus.MISSING, OwnershipStatus.OWNED);
            return filled;
        }

        // Round 2: any match (ignores quality) → OWNED_SUBSTANDARD.
        OuicheList.OuicheListSlotFill substandardFilled = findFillableSlot(addedCard, false);
        if (substandardFilled != null) {
            substandardFilled.slot.setOwnershipStatus(OwnershipStatus.OWNED_SUBSTANDARD);
            substandardFilled.slot.setMatchedOwnedCopy(addedCard);
            moveSlotBetweenCompactMaps(
                    substandardFilled.slot, OwnershipStatus.MISSING, OwnershipStatus.OWNED_SUBSTANDARD);
            return substandardFilled;
        }

        // Nothing to fill — the new copy becomes (or stays) available.
        addToUnusedCards(addedCard);
        return null;
    }

    /**
     * Appends {@code card} to {@link OuicheList#getUnusedCards()} if not {@code null}.
     */
    private static void addToUnusedCards(CardElement card) {
        List<CardElement> unusedCards = OuicheList.getUnusedCards();
        if (unusedCards != null) {
            unusedCards.add(card);
        }
    }

    /**
     * Walks the detailed OuicheList in generation order and returns the first MISSING
     * slot that {@code ownedCopy} can fill.
     *
     * @param ownedCopy       the newly-owned card
     * @param qualityRequired {@code true} to only accept slots whose quality requirement
     *                        {@code ownedCopy} satisfies (round 1); {@code false} to
     *                        accept any matching slot regardless of quality (round 2)
     * @return the matching slot paired with its owning deck section or collection,
     *         or {@code null} if none was found
     */
    private static OuicheList.OuicheListSlotFill findFillableSlot(CardElement ownedCopy, boolean qualityRequired) {
        DecksAndCollectionsList detailedOuicheList = OuicheList.getDetailedOuicheList();

        // (1) Non-loose collections: linked decks then cardsList.
        if (detailedOuicheList.getCollections() != null) {
            for (ThemeCollection collection : detailedOuicheList.getCollections()) {
                if (Boolean.TRUE.equals(collection.getConnectToWholeCollection())) {
                    continue;
                }
                OuicheList.OuicheListSlotFill found =
                        findFillableSlotInCollection(collection, ownedCopy, qualityRequired);
                if (found != null) {
                    return found;
                }
            }
        }

        // (2) Standalone decks.
        if (detailedOuicheList.getDecks() != null) {
            for (Deck deck : detailedOuicheList.getDecks()) {
                OuicheList.OuicheListSlotFill found = findFillableSlotInDeck(deck, ownedCopy, qualityRequired);
                if (found != null) {
                    return found;
                }
            }
        }

        // (3) Loose collections: linked decks then cardsList.
        if (detailedOuicheList.getCollections() != null) {
            for (ThemeCollection collection : detailedOuicheList.getCollections()) {
                if (!Boolean.TRUE.equals(collection.getConnectToWholeCollection())) {
                    continue;
                }
                OuicheList.OuicheListSlotFill found =
                        findFillableSlotInCollection(collection, ownedCopy, qualityRequired);
                if (found != null) {
                    return found;
                }
            }
        }

        return null;
    }

    /**
     * Searches the linked-deck groups (in order) and then the cardsList of a single
     * collection for the first fillable MISSING slot.
     */
    private static OuicheList.OuicheListSlotFill findFillableSlotInCollection(
            ThemeCollection collection, CardElement ownedCopy, boolean qualityRequired) {

        if (collection.getLinkedDecks() != null) {
            for (List<Deck> deckGroup : collection.getLinkedDecks()) {
                if (deckGroup == null) {
                    continue;
                }
                for (Deck deck : deckGroup) {
                    OuicheList.OuicheListSlotFill found = findFillableSlotInDeck(deck, ownedCopy, qualityRequired);
                    if (found != null) {
                        return found;
                    }
                }
            }
        }

        CardElement found = findFillableSlotInSection(collection.getCardsList(), ownedCopy, qualityRequired);
        return found == null ? null : new OuicheList.OuicheListSlotFill(found, null, null, collection);
    }

    /**
     * Searches the main, extra, then side sections of {@code deck} for the first
     * fillable MISSING slot.
     */
    private static OuicheList.OuicheListSlotFill findFillableSlotInDeck(
            Deck deck, CardElement ownedCopy, boolean qualityRequired) {
        if (deck == null) {
            return null;
        }
        CardElement found = findFillableSlotInSection(deck.getMainDeck(), ownedCopy, qualityRequired);
        if (found != null) {
            return new OuicheList.OuicheListSlotFill(found, deck, "main", null);
        }
        found = findFillableSlotInSection(deck.getExtraDeck(), ownedCopy, qualityRequired);
        if (found != null) {
            return new OuicheList.OuicheListSlotFill(found, deck, "extra", null);
        }
        found = findFillableSlotInSection(deck.getSideDeck(), ownedCopy, qualityRequired);
        if (found != null) {
            return new OuicheList.OuicheListSlotFill(found, deck, "side", null);
        }
        return null;
    }

    /**
     * Searches {@code section} for the first MISSING slot that {@code ownedCopy}
     * can fill, mirroring the artwork-then-KonamiId sub-pass order of
     * {@link OuicheList#CreateDetailedOuicheList}.
     */
    private static CardElement findFillableSlotInSection(
            List<CardElement> section, CardElement ownedCopy, boolean qualityRequired) {

        if (section == null) {
            return null;
        }

        // Artwork sub-pass: only slots that request a specific artwork.
        for (CardElement wantedSlot : section) {
            if (!isEligibleMissingSlot(wantedSlot)) {
                continue;
            }
            if (!wantedSlot.toString().contains("*")) {
                continue;
            }
            String wantedImagePath = wantedSlot.getCard().getImagePath();
            String ownedImagePath = ownedCopy.getCard().getImagePath();
            if (wantedImagePath == null || ownedImagePath == null
                    || !wantedImagePath.equals(ownedImagePath)) {
                continue;
            }
            if (qualityRequired && !OuicheList.ownedCopySatisfiesQuality(wantedSlot, ownedCopy)) {
                continue;
            }
            return wantedSlot;
        }

        // KonamiId sub-pass: every remaining MISSING slot.
        for (CardElement wantedSlot : section) {
            if (!isEligibleMissingSlot(wantedSlot)) {
                continue;
            }
            String wantedKonamiId = wantedSlot.getCard().getKonamiId();
            String ownedKonamiId = ownedCopy.getCard().getKonamiId();
            if (wantedKonamiId == null || !wantedKonamiId.equals(ownedKonamiId)) {
                continue;
            }
            if (qualityRequired && !OuicheList.ownedCopySatisfiesQuality(wantedSlot, ownedCopy)) {
                continue;
            }
            return wantedSlot;
        }

        return null;
    }

    /**
     * Returns {@code true} when {@code slot} is a valid MISSING slot with a
     * resolvable {@link Card} and {@code KonamiId}.
     */
    private static boolean isEligibleMissingSlot(CardElement slot) {
        return slot != null
                && slot.getOwnershipStatus() == OwnershipStatus.MISSING
                && slot.getCard() != null
                && slot.getCard().getKonamiId() != null;
    }

    // =========================================================================
    // My Collection — card removed
    // =========================================================================

    /**
     * Handles a card being removed from the {@link OwnedCardsCollection}.
     *
     * <p>Looks for the last occurrence (in detailed-OuicheList generation order) of a
     * slot owned/substandard by a card matching {@code removedCard}:
     * <ul>
     *   <li>If that slot is the actual instance being removed (loose-collection slots
     *       hold the real pool {@link CardElement}), it is unmarked immediately
     *       ({@link OwnershipStatus#MISSING}).</li>
     *   <li>Otherwise, the deck/collection containing that slot is checked against the
     *       user's {@link OwnedCardsCollection}: if a {@link CardsGroup} named after
     *       that deck/collection still contains a matching card, the resolution is
     *       still valid (skip to the previous occurrence). If not, the slot is
     *       unmarked.</li>
     * </ul>
     * If the removed copy was substandard, the substandard compact map is also
     * updated. Finally, {@code removedCard} is removed from
     * {@link OuicheList#getUnusedCards()} if it was present there (it was never
     * occupying a slot).
     *
     * @param removedCard the {@link CardElement} that was just removed from My Collection
     */
    static void onOwnedCardRemoved(CardElement removedCard) {
        // The removed copy might simply have been sitting in the "Available cards" list
        // (an exact-attribute copy, since unusedCards holds copies built from the owned
        // collection — see OuicheList.CreateDetailedOuicheList).
        List<CardElement> unusedCards = OuicheList.getUnusedCards();
        if (unusedCards != null && removeMatchingCopy(unusedCards, removedCard)) {
            return;
        }

        List<OccupiedSlot> occupiedSlots = collectOccupiedSlots();

        for (int index = occupiedSlots.size() - 1; index >= 0; index--) {
            OccupiedSlot occupied = occupiedSlots.get(index);
            CardElement slot = occupied.slot;

            if (!sameCard(slot, removedCard)) {
                continue;
            }

            if (occupied.isLoose) {
                // Loose-collection slots hold a copy of the owned card with the same
                // condition/rarity as the original — an exact cardKey match identifies
                // this specific occurrence.
                if (sameCardKey(slot, removedCard)) {
                    unmarkSlot(slot);
                    return;
                }
                continue;
            }

            // Non-loose slot: check whether the deck/collection's matching named
            // category in the owned collection still contains a copy of this card.
            if (ownedCategoryStillHasCard(occupied.contextName, removedCard)) {
                // Still covered by another owned copy — leave this slot marked and
                // continue looking at the previous occurrence.
                continue;
            }

            unmarkSlot(slot);
            return;
        }

        // No occupied slot matched: the removed card was never represented in the
        // detailed OuicheList (e.g. not needed by any deck/collection). Nothing to do.
    }

    /**
     * Removes the first element of {@code list} whose {@link OuicheList#cardKey} equals
     * that of {@code target} (same artwork/printCode/condition/rarity).
     *
     * @return {@code true} if an element was removed
     */
    private static boolean removeMatchingCopy(List<CardElement> list, CardElement target) {
        if (target == null || target.getCard() == null) {
            return false;
        }
        String targetKey = OuicheList.cardKey(target);
        if (targetKey == null) {
            return false;
        }
        for (int index = 0; index < list.size(); index++) {
            CardElement candidate = list.get(index);
            if (candidate == null || candidate.getCard() == null) {
                continue;
            }
            if (targetKey.equals(OuicheList.cardKey(candidate))) {
                list.remove(index);
                return true;
            }
        }
        return false;
    }

    /**
     * Returns {@code true} when {@code a} and {@code b} have the same
     * {@link OuicheList#cardKey} (same artwork/printCode/condition/rarity) — i.e. they
     * represent the same specific physical copy.
     */
    private static boolean sameCardKey(CardElement a, CardElement b) {
        if (a == null || a.getCard() == null || b == null || b.getCard() == null) {
            return false;
        }
        String keyA = OuicheList.cardKey(a);
        String keyB = OuicheList.cardKey(b);
        return keyA != null && keyA.equals(keyB);
    }

    /**
     * Sets {@code slot} back to {@link OwnershipStatus#MISSING} and moves its
     * representation from the OWNED / OWNED_SUBSTANDARD compact map back to the
     * MISSING compact map.
     */
    private static void unmarkSlot(CardElement slot) {
        OwnershipStatus previousStatus = slot.getOwnershipStatus();
        slot.setOwnershipStatus(OwnershipStatus.MISSING);
        moveSlotBetweenCompactMaps(slot, previousStatus, null);
    }

    /**
     * Returns {@code true} when {@code candidate} represents the same physical card as
     * {@code removedCard} (same KonamiId, and same artwork when the candidate slot
     * requests a specific artwork).
     */
    private static boolean sameCard(CardElement candidate, CardElement removedCard) {
        if (candidate == null || candidate.getCard() == null
                || removedCard == null || removedCard.getCard() == null) {
            return false;
        }
        String candidateKonamiId = candidate.getCard().getKonamiId();
        String removedKonamiId = removedCard.getCard().getKonamiId();
        if (candidateKonamiId == null || !candidateKonamiId.equals(removedKonamiId)) {
            return false;
        }
        if (candidate.toString().contains("*")) {
            String candidateImagePath = candidate.getCard().getImagePath();
            String removedImagePath = removedCard.getCard().getImagePath();
            return candidateImagePath != null && candidateImagePath.equals(removedImagePath);
        }
        return true;
    }

    /**
     * Checks whether the user's {@link OwnedCardsCollection} still has a
     * {@link CardsGroup} (category) named {@code contextName} containing a card
     * matching {@code removedCard}.
     *
     * <p>Used after removing a copy of a card to decide whether a deck/collection's
     * OWNED slot for that card is still backed by another owned copy filed under the
     * same-named category (e.g. a category that mirrors the deck/collection name in
     * My Collection).
     *
     * @param contextName the deck or collection name to look for as a category name,
     *                     or {@code null} if unknown (in which case this returns
     *                     {@code false})
     * @param removedCard the card that was just removed (used for matching)
     * @return {@code true} if a matching category with a matching card still exists
     */
    private static boolean ownedCategoryStillHasCard(String contextName, CardElement removedCard) {
        if (contextName == null) {
            return false;
        }
        OwnedCardsCollection ownedCardsCollection = OuicheList.getMyCardsCollection();
        if (ownedCardsCollection == null || ownedCardsCollection.getOwnedCollection() == null) {
            return false;
        }

        for (Box box : ownedCardsCollection.getOwnedCollection()) {
            if (box == null) {
                continue;
            }
            if (categoryListHasMatchingCard(box.getContent(), contextName, removedCard)) {
                return true;
            }
            if (box.getSubBoxes() != null) {
                for (Box subBox : box.getSubBoxes()) {
                    if (subBox == null) {
                        continue;
                    }
                    if (categoryListHasMatchingCard(subBox.getContent(), contextName, removedCard)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static boolean categoryListHasMatchingCard(
            List<CardsGroup> categories, String contextName, CardElement removedCard) {
        if (categories == null) {
            return false;
        }
        for (CardsGroup group : categories) {
            if (group == null || group.getCardList() == null) {
                continue;
            }
            if (group.getName() == null || !group.getName().equalsIgnoreCase(contextName)) {
                continue;
            }
            for (CardElement ownedElement : group.getCardList()) {
                if (sameCard(ownedElement, removedCard)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Collects every OWNED / OWNED_SUBSTANDARD slot in the detailed OuicheList,
     * in the same generation order as {@link OuicheList#CreateDetailedOuicheList}:
     * non-loose collections (linked decks then cardsList), standalone decks, then
     * loose collections (linked decks then cardsList).
     *
     * <p>Each slot is paired with the name of its owning deck (preferred) or
     * collection, used by {@link #ownedCategoryStillHasCard}.
     */
    private static List<OccupiedSlot> collectOccupiedSlots() {
        List<OccupiedSlot> occupiedSlots = new ArrayList<>();
        DecksAndCollectionsList detailedOuicheList = OuicheList.getDetailedOuicheList();

        if (detailedOuicheList.getCollections() != null) {
            for (ThemeCollection collection : detailedOuicheList.getCollections()) {
                if (Boolean.TRUE.equals(collection.getConnectToWholeCollection())) {
                    continue;
                }
                collectOccupiedSlotsInCollection(collection, occupiedSlots, false);
            }
        }

        if (detailedOuicheList.getDecks() != null) {
            for (Deck deck : detailedOuicheList.getDecks()) {
                collectOccupiedSlotsInSection(deck.getMainDeck(), deck.getName(), occupiedSlots, false);
                collectOccupiedSlotsInSection(deck.getExtraDeck(), deck.getName(), occupiedSlots, false);
                collectOccupiedSlotsInSection(deck.getSideDeck(), deck.getName(), occupiedSlots, false);
            }
        }

        if (detailedOuicheList.getCollections() != null) {
            for (ThemeCollection collection : detailedOuicheList.getCollections()) {
                if (!Boolean.TRUE.equals(collection.getConnectToWholeCollection())) {
                    continue;
                }
                collectOccupiedSlotsInCollection(collection, occupiedSlots, true);
            }
        }

        return occupiedSlots;
    }

    /**
     * Handles a wanted-card slot being repositioned within the same {@link Deck} section or
     * {@link ThemeCollection#getCardsList()} (an intra-group reorder in the Decks and
     * Collections tab — no card left or entered the section, only its position changed).
     *
     * <p>Locates the matching slot in {@code detailedOuicheList} — using {@code sourceIndex}
     * to disambiguate when the section holds two or more slots that are indistinguishable by
     * value alone (see {@link #removeFromSection}) — then reinserts that exact slot object at
     * {@code newIndex}. The relocated slot's own {@link OwnershipStatus} is otherwise left
     * untouched, with one exception: if the relocated slot is MISSING and is displacing a
     * <em>different</em>, still-present slot for the same card that is OWNED or
     * OWNED_SUBSTANDARD, the two slots swap statuses (see
     * {@link #swapStatusIfDisplacingOwnership}). Without this, dragging one of several
     * identical slots would be indistinguishable from a no-op, since ownership has no
     * meaningful attachment to a specific duplicate slot versus another.
     *
     * @param newIndex    the card's new position within the target section; values at or
     *                    beyond the section's current size clamp to the end
     * @param sourceIndex the slot's index within the target section immediately before this
     *                    move, or {@code -1} if unknown
     */
    static void onDeckCardMoved(CardElement movedCard, String deckName, String section,
                                String collectionName, int newIndex, int sourceIndex) {

        List<CardElement> targetSection = resolveTargetSection(deckName, section, collectionName);
        if (targetSection == null) {
            return;
        }

        CardElement destinationOccupant = findDestinationOccupant(targetSection, newIndex);

        CardElement existingSlot = removeFromSection(targetSection, movedCard, sourceIndex);
        if (existingSlot == null) {
            // No matching detailed slot for this card in this section (e.g. the detailed
            // OuicheList hasn't been generated, or this card has no slot here) — nothing
            // to reposition.
            return;
        }

        swapStatusIfDisplacingOwnership(existingSlot, destinationOccupant);

        int clampedIndex = Math.max(0, Math.min(newIndex, targetSection.size()));
        targetSection.add(clampedIndex, existingSlot);
    }

    /**
     * Returns the slot currently occupying position {@code index} in {@code section}
     * (clamped to the last valid index), or {@code null} if {@code section} is empty.
     * Must be called before {@code section} is mutated by the move this index refers to.
     */
    private static CardElement findDestinationOccupant(List<CardElement> section, int index) {
        if (section.isEmpty()) {
            return null;
        }
        int clampedIndex = Math.max(0, Math.min(index, section.size() - 1));
        return section.get(clampedIndex);
    }

    /**
     * When a MISSING slot is dragged into the position of a <em>different</em> slot for the
     * same card that currently holds real ownership (OWNED or OWNED_SUBSTANDARD), swaps their
     * statuses: the dragged slot takes on the displaced slot's ownership, and the displaced
     * slot becomes MISSING in its place.
     *
     * <p>This models ownership as belonging to the position the person dragged a slot
     * <em>into</em>, not to a specific interchangeable duplicate slot — dragging a MISSING
     * copy of a card to where an OWNED copy of the same card sits is how a person marks
     * "this is actually the one I have". Moving an OWNED/OWNED_SUBSTANDARD slot never
     * triggers this: real ownership isn't reassigned by dragging it around, only by
     * dragging a MISSING slot onto it.
     *
     * <p>No-ops when {@code destinationOccupant} is {@code null}, is the same instance as
     * {@code movedSlot}, doesn't represent the same card, or when either status doesn't fit
     * the "MISSING displacing real ownership" shape.
     */
    private static void swapStatusIfDisplacingOwnership(CardElement movedSlot, CardElement destinationOccupant) {
        if (destinationOccupant == null || destinationOccupant == movedSlot) {
            return;
        }
        if (movedSlot.getOwnershipStatus() != OwnershipStatus.MISSING) {
            return;
        }
        OwnershipStatus destinationStatus = destinationOccupant.getOwnershipStatus();
        if (destinationStatus != OwnershipStatus.OWNED && destinationStatus != OwnershipStatus.OWNED_SUBSTANDARD) {
            return;
        }
        if (!sameCard(movedSlot, destinationOccupant)) {
            return;
        }

        removeOneFromCompactMap(movedSlot, OwnershipStatus.MISSING);
        removeOneFromCompactMap(destinationOccupant, destinationStatus);
        CardElement transferredOwnedCopy = destinationOccupant.getMatchedOwnedCopy();
        movedSlot.setOwnershipStatus(destinationStatus);
        movedSlot.setMatchedOwnedCopy(transferredOwnedCopy);
        destinationOccupant.setOwnershipStatus(OwnershipStatus.MISSING);
        addOneToCompactMap(movedSlot, destinationStatus);
        addOneToCompactMap(destinationOccupant, OwnershipStatus.MISSING);
    }

    /**
     * Handles a wanted-card slot being removed from a {@link Deck} section or from a
     * {@link ThemeCollection#getCardsList()}.
     *
     * <p>The slot is removed from {@code detailedOuicheList} (matched by reference
     * first, falling back to the same-card identity check used elsewhere in this
     * class). Behaviour then depends on the removed slot's ownership status:
     * <ul>
     *   <li>{@link OwnershipStatus#MISSING}: the slot is dropped from the MISSING
     *       compact map.</li>
     *   <li>{@link OwnershipStatus#OWNED} or {@link OwnershipStatus#OWNED_SUBSTANDARD}:
     *       the slot is dropped from the corresponding compact map, and the freed
     *       "ownership" is propagated to the next eligible MISSING slot across the
     *       whole detailed OuicheList that shares the same KonamiId — that slot is
     *       marked {@link OwnershipStatus#OWNED} (a substandard slot's ownership is
     *       always promoted to full OWNED on the receiving slot, mirroring "mark the
     *       next missing one as owned"). If a substandard slot existed for this card,
     *       its substandard marking moves to the next eligible MISSING slot, if any.</li>
     * </ul>
     *
     * @param sourceIndex the slot's index within the target section immediately before this
     *                    removal, or {@code -1} if unknown. See {@link #removeFromSection}.
     */
    static void onDeckCardRemoved(CardElement removedCard, String deckName, String section,
                                  String collectionName, int sourceIndex) {

        List<CardElement> targetSection = resolveTargetSection(deckName, section, collectionName);
        if (targetSection == null) {
            return;
        }

        CardElement removedSlot = removeFromSection(targetSection, removedCard, sourceIndex);
        if (removedSlot == null) {
            return;
        }

        OwnershipStatus removedStatus = removedSlot.getOwnershipStatus();

        if (removedStatus == OwnershipStatus.MISSING) {
            removeOneFromCompactMap(removedSlot, OwnershipStatus.MISSING);
            return;
        }

        // The removed slot was OWNED or OWNED_SUBSTANDARD: drop it from its compact
        // map, then propagate the freed ownership to the next eligible MISSING slot
        // sharing the same KonamiId.
        removeOneFromCompactMap(removedSlot, removedStatus);

        if (removedSlot.getCard() == null || removedSlot.getCard().getKonamiId() == null) {
            return;
        }

        CardElement nextMissing = findNextMissingSlotByKonamiId(removedSlot.getCard().getKonamiId());
        if (nextMissing == null) {
            // No other slot in the OuicheList needs this copy right now. Put the
            // physical card back into unusedCards so it can immediately fill any
            // slot added next (e.g. when this call is the "remove" half of a MOVE
            // drag from one deck/collection to another — the subsequent
            // onDeckCardAdded call for the same card will find it here and mark
            // the new slot OWNED rather than MISSING).
            addToUnusedCards(removedCard);
            return;
        }

        // "Mark the next missing one as owned" — a freed substandard slot also
        // promotes the receiving slot to OWNED, since the freed copy is, by
        // definition, the same physical card the receiving slot would otherwise
        // need to find independently.
        nextMissing.setOwnershipStatus(OwnershipStatus.OWNED);
        moveSlotBetweenCompactMaps(nextMissing, OwnershipStatus.MISSING, OwnershipStatus.OWNED);
    }

    private static void collectOccupiedSlotsInCollection(
            ThemeCollection collection, List<OccupiedSlot> occupiedSlots, boolean isLoose) {

        if (collection.getLinkedDecks() != null) {
            for (List<Deck> deckGroup : collection.getLinkedDecks()) {
                if (deckGroup == null) {
                    continue;
                }
                for (Deck deck : deckGroup) {
                    if (deck == null) {
                        continue;
                    }
                    collectOccupiedSlotsInSection(deck.getMainDeck(), deck.getName(), occupiedSlots, isLoose);
                    collectOccupiedSlotsInSection(deck.getExtraDeck(), deck.getName(), occupiedSlots, isLoose);
                    collectOccupiedSlotsInSection(deck.getSideDeck(), deck.getName(), occupiedSlots, isLoose);
                }
            }
        }

        collectOccupiedSlotsInSection(collection.getCardsList(), collection.getName(), occupiedSlots, isLoose);
    }

    private static void collectOccupiedSlotsInSection(
            List<CardElement> section, String contextName, List<OccupiedSlot> occupiedSlots, boolean isLoose) {
        if (section == null) {
            return;
        }
        for (CardElement element : section) {
            if (element == null) {
                continue;
            }
            if (element.getOwnershipStatus() == OwnershipStatus.OWNED
                    || element.getOwnershipStatus() == OwnershipStatus.OWNED_SUBSTANDARD) {
                occupiedSlots.add(new OccupiedSlot(element, contextName, isLoose));
            }
        }
    }

    // =========================================================================
    // Decks and Collections — card added
    // =========================================================================

    /**
     * Handles a new wanted-card slot being added to a {@link Deck} section or to a
     * {@link ThemeCollection#getCardsList()}.
     *
     * <p>{@code addedCard} is inserted directly into the corresponding live list
     * (it is the caller's responsibility to have created it as a fresh, MISSING
     * {@link CardElement}). If it is already present in the target list — a
     * duplicate or re-entrant call on the same slot object — this method is a
     * complete no-op: no re-insertion, and no re-attempt at satisfying it from the
     * unused pool, since that would silently consume a second real copy for a slot
     * that was already resolved.
     *
     * <p>After insertion, an attempt is made to satisfy the new slot from
     * {@link OuicheList#getUnusedCards()}: round 1 (quality-respecting, by artwork
     * then KonamiId) marks it {@link OwnershipStatus#OWNED}; round 2 (any quality)
     * marks it {@link OwnershipStatus#OWNED_SUBSTANDARD}. If neither round finds a
     * match, the slot is left {@link OwnershipStatus#MISSING}. The compact maps are
     * updated accordingly.
     *
     * <p>Exception: if {@code addedCard} arrives already marked {@code OWNED} or
     * {@code OWNED_SUBSTANDARD} — the "add" half of a move, where the same live
     * object was just removed elsewhere — its existing status is preserved as-is
     * instead of being re-derived; see the inline comment at that check for why.
     *
     * @param insertionIndex the position within the target section to insert
     *                        {@code addedCard} at, mirroring where it landed in the live
     *                        Decks and Collections list; values at or beyond the
     *                        section's current size (including {@link Integer#MAX_VALUE})
     *                        clamp to an append at the end
     */
    static void onDeckCardAdded(CardElement addedCard, String deckName, String section,
                                String collectionName, int insertionIndex) {

        List<CardElement> targetSection = resolveTargetSection(deckName, section, collectionName);
        if (targetSection == null) {
            return;
        }

        if (targetSection.contains(addedCard)) {
            // Already inserted and resolved by an earlier call on this same slot object
            // (a duplicate/re-entrant invocation) -- nothing left to do. Running the
            // matching logic again here would silently consume a second real unused copy
            // for a slot that has already been satisfied once.
            return;
        }

        int clampedIndex = Math.max(0, Math.min(insertionIndex, targetSection.size()));
        targetSection.add(clampedIndex, addedCard);

        if (addedCard.getCard() == null || addedCard.getCard().getKonamiId() == null) {
            addNewMissingSlotToCompactMap(addedCard);
            return;
        }

        List<CardElement> unusedCards = OuicheList.getUnusedCards();
        if (unusedCards == null) {
            unusedCards = new ArrayList<>();
            OuicheList.setUnusedCards(unusedCards);
        }

        // If this exact live object is sitting in unusedCards, onDeckCardRemoved parked
        // it there moments ago as the "remove" half of a MOVE whose freed copy had
        // nowhere else to go -- addedCard is the "add" half of that same move. Preserve
        // whatever ownership status it already had instead of re-deriving it via
        // findUnusedMatch: comparing the object's own fields to itself in
        // #ownedCopySatisfiesQuality always trivially satisfies the strict (round 1)
        // check, which would silently upgrade a substandard match to a full one on every
        // move. The physical card's actual quality hasn't changed just because it was
        // relocated.
        //
        // Presence in unusedCards (checked by reference, since CardElement uses identity
        // equality) is the correct signal here -- not addedCard's own status field. That
        // field can be stale: when onDeckCardRemoved instead finds another MISSING slot
        // elsewhere to absorb the freed copy (see its "nextMissing" path), it promotes
        // that other slot and never touches removedCard's own status at all. Trusting the
        // field alone would wrongly treat a brand-new slot as still backed by a free copy
        // that has, in fact, already been spent on a different slot.
        if (unusedCards.remove(addedCard)) {
            OwnershipStatus preservedStatus = addedCard.getOwnershipStatus();
            if (preservedStatus != OwnershipStatus.OWNED && preservedStatus != OwnershipStatus.OWNED_SUBSTANDARD) {
                // Defensive: an object parked in unusedCards represents a free physical
                // copy, so treat it as fully OWNED even if its status field was never
                // explicitly set to reflect that.
                preservedStatus = OwnershipStatus.OWNED;
                addedCard.setOwnershipStatus(preservedStatus);
            }
            addNewOwnedSlotToCompactMap(addedCard, preservedStatus);
            propagateWithinDeckGroup(addedCard, deckName, collectionName);
            return;
        }

        CardElement ownedMatch = findUnusedMatch(unusedCards, addedCard, true);
        if (ownedMatch != null) {
            unusedCards.remove(ownedMatch);
            addedCard.setOwnershipStatus(OwnershipStatus.OWNED);
            addNewOwnedSlotToCompactMap(addedCard, OwnershipStatus.OWNED);
            propagateWithinDeckGroup(addedCard, deckName, collectionName);
            return;
        }

        CardElement substandardMatch = findUnusedMatch(unusedCards, addedCard, false);
        if (substandardMatch != null) {
            unusedCards.remove(substandardMatch);
            addedCard.setOwnershipStatus(OwnershipStatus.OWNED_SUBSTANDARD);
            addedCard.setMatchedOwnedCopy(substandardMatch);
            addNewOwnedSlotToCompactMap(addedCard, OwnershipStatus.OWNED_SUBSTANDARD);
            propagateWithinDeckGroup(addedCard, deckName, collectionName);
            return;
        }

        addedCard.setOwnershipStatus(OwnershipStatus.MISSING);
        addNewMissingSlotToCompactMap(addedCard);
    }

    /**
     * Deck-group free propagation for the incremental path — the single-card
     * counterpart to {@link OuicheListComputer#applySectionPass}'s call to its
     * {@code propagateGroupValidation} (documented there as "Bug 2 fix").
     *
     * <p>{@code resolvedCard} has just become {@link OwnershipStatus#OWNED} or
     * {@link OwnershipStatus#OWNED_SUBSTANDARD} inside the deck named
     * {@code deckName}. If that deck belongs to a non-loose collection's linked-deck
     * group (see {@link ThemeCollection#getLinkedDecks()}), this propagates that
     * resolution for free to the first matching {@link OwnershipStatus#MISSING},
     * non-{@code dontRemove} slot (same KonamiId, main then extra then side) in
     * <em>each other</em> deck of the same group — no additional owned copy is
     * consumed, and the propagated slot always becomes fully {@code OWNED} regardless
     * of whether {@code resolvedCard} itself was only {@code OWNED_SUBSTANDARD},
     * exactly matching the full-regeneration behavior.
     *
     * <p>Loose collections ({@code connectToWholeCollection == true}) use an entirely
     * different, shared-pool mechanism ({@code applyLoosePasses}) and are skipped here.
     * A standalone deck, or a slot belonging to a collection's cards list rather than
     * one of its decks, has no group to propagate within.
     *
     * <p>Known asymmetry, not addressed here: there is no inverse operation run on
     * removal. Full regeneration recomputes group propagation from scratch every time,
     * so a card leaving a deck simply isn't counted as a source on the next pass; the
     * incremental path has no equivalent snapshot to recompute from, so a sibling slot
     * that received free ownership this way can remain marked OWNED even after the
     * card that justified it is later removed from the source deck, until the next
     * full regeneration reconciles it.
     */
    private static void propagateWithinDeckGroup(CardElement resolvedCard, String deckName, String collectionName) {
        if (deckName == null || collectionName == null) {
            return;
        }
        if (Boolean.TRUE.equals(resolvedCard.getDontRemove())) {
            return; // dontRemove cards never act as propagation sources
        }
        if (resolvedCard.getCard() == null || resolvedCard.getCard().getKonamiId() == null) {
            return;
        }
        String konamiId = resolvedCard.getCard().getKonamiId();

        ThemeCollection collection = findCollectionByName(OuicheList.getDetailedOuicheList(), collectionName);
        if (collection == null || Boolean.TRUE.equals(collection.getConnectToWholeCollection())
                || collection.getLinkedDecks() == null) {
            return;
        }

        for (List<Deck> group : collection.getLinkedDecks()) {
            if (group == null || group.size() <= 1
                    || group.stream().noneMatch(d -> d != null && deckName.equals(d.getName()))) {
                continue;
            }
            for (Deck sibling : group) {
                if (sibling == null || deckName.equals(sibling.getName())) {
                    continue;
                }
                propagateOneMatchingSlot(sibling, konamiId);
            }
            return; // a deck belongs to at most one group
        }
    }

    /**
     * Finds the first {@link OwnershipStatus#MISSING}, non-{@code dontRemove} slot
     * matching {@code konamiId} across {@code sibling}'s main, extra, then side
     * sections (in that order) and marks it {@link OwnershipStatus#OWNED} — the
     * single-KonamiId counterpart to {@code OuicheListComputer#propagateToSections}.
     */
    private static void propagateOneMatchingSlot(Deck sibling, String konamiId) {
        if (propagateOneMatchingSlotInSection(sibling.getMainDeck(), konamiId)) {
            return;
        }
        if (propagateOneMatchingSlotInSection(sibling.getExtraDeck(), konamiId)) {
            return;
        }
        propagateOneMatchingSlotInSection(sibling.getSideDeck(), konamiId);
    }

    private static boolean propagateOneMatchingSlotInSection(List<CardElement> section, String konamiId) {
        if (section == null) {
            return false;
        }
        for (CardElement candidate : section) {
            if (candidate.getOwnershipStatus() != OwnershipStatus.MISSING) {
                continue;
            }
            if (Boolean.TRUE.equals(candidate.getDontRemove())) {
                continue;
            }
            if (candidate.getCard() == null || !konamiId.equals(candidate.getCard().getKonamiId())) {
                continue;
            }
            candidate.setOwnershipStatus(OwnershipStatus.OWNED);
            addNewOwnedSlotToCompactMap(candidate, OwnershipStatus.OWNED);
            return true;
        }
        return false;
    }

    /**
     * Searches {@code unusedCards} for a card that can fill {@code wantedSlot},
     * trying artwork match first (for specific-artwork slots), then KonamiId.
     * {@code wantedSlot} itself is never considered a candidate, even if it happens
     * to be present in {@code unusedCards} — this matters because
     * {@link #onDeckCardRemoved} can place the exact same live object it was called
     * with back into the pool, and that same object is then often passed straight
     * back into {@link #onDeckCardAdded} as the other half of a move; without this
     * exclusion a slot would trivially "satisfy" itself.
     *
     * @param qualityRequired {@code true} to require {@link OuicheList#ownedCopySatisfiesQuality}
     * @return the matching pool card, or {@code null} if none found
     */
    private static CardElement findUnusedMatch(
            List<CardElement> unusedCards, CardElement wantedSlot, boolean qualityRequired) {

        if (wantedSlot.getCard() == null || wantedSlot.getCard().getKonamiId() == null) {
            return null;
        }

        if (wantedSlot.toString().contains("*")) {
            String wantedImagePath = wantedSlot.getCard().getImagePath();
            if (wantedImagePath != null) {
                for (CardElement candidate : unusedCards) {
                    if (candidate == wantedSlot
                            || candidate.getCard() == null
                            || candidate.getCard().getKonamiId() == null
                            || !wantedImagePath.equals(candidate.getCard().getImagePath())) {
                        continue;
                    }
                    if (qualityRequired && !OuicheList.ownedCopySatisfiesQuality(wantedSlot, candidate)) {
                        continue;
                    }
                    return candidate;
                }
            }
            // Specific-artwork slot: no owned copy carries that artwork (or the slot's own
            // artwork is unexpectedly unset). Never fall back to a KonamiId-only match — a
            // different-artwork copy must not satisfy this slot, mirroring the artwork
            // exactness rule already enforced by #sameCard.
            return null;
        }

        String wantedKonamiId = wantedSlot.getCard().getKonamiId();
        for (CardElement candidate : unusedCards) {
            if (candidate == wantedSlot
                    || candidate.getCard() == null
                    || candidate.getCard().getKonamiId() == null
                    || !wantedKonamiId.equals(candidate.getCard().getKonamiId())) {
                continue;
            }
            if (qualityRequired && !OuicheList.ownedCopySatisfiesQuality(wantedSlot, candidate)) {
                continue;
            }
            return candidate;
        }

        return null;
    }

    // =========================================================================
    // Decks and Collections — card removed
    // =========================================================================

    /**
     * Pairs an OWNED / OWNED_SUBSTANDARD slot in the detailed OuicheList with the
     * name of the deck or collection it belongs to (used to look up a matching
     * category in the owned collection).
     */
    private static final class OccupiedSlot {
        final CardElement slot;
        final String contextName;
        final boolean isLoose;

        OccupiedSlot(CardElement slot, String contextName, boolean isLoose) {
            this.slot = slot;
            this.contextName = contextName;
            this.isLoose = isLoose;
        }
    }

    /**
     * Removes the slot corresponding to {@code removedCard} from {@code section}.
     *
     * <p>When {@code sourceIndex} is a valid index into {@code section} whose slot still
     * matches {@code removedCard} by value, that exact slot is removed — this is the only
     * way to tell apart two or more slots that are indistinguishable by value alone (same
     * card, same condition/rarity/artwork: genuine duplicates). When {@code sourceIndex} is
     * unknown ({@code -1}) or stale (no longer matching), this falls back to matching by
     * {@link #sameCardKey} first (exact artwork/printCode/condition/rarity match) and then
     * {@link #sameCard} (KonamiId / artwork only), taking the first match found. Note that
     * {@code section} comes from the detailed OuicheList, which holds independent copies
     * of the live deck/collection {@link CardElement}s, so reference equality is never
     * meaningful here.
     *
     * @return the removed {@link CardElement}, or {@code null} if no match was found
     */
    private static CardElement removeFromSection(List<CardElement> section, CardElement removedCard, int sourceIndex) {
        if (sourceIndex >= 0 && sourceIndex < section.size()) {
            CardElement hinted = section.get(sourceIndex);
            if (sameCardKey(hinted, removedCard) || sameCard(hinted, removedCard)) {
                return section.remove(sourceIndex);
            }
        }
        for (int index = 0; index < section.size(); index++) {
            if (sameCardKey(section.get(index), removedCard)) {
                return section.remove(index);
            }
        }
        for (int index = 0; index < section.size(); index++) {
            if (sameCard(section.get(index), removedCard)) {
                return section.remove(index);
            }
        }
        return null;
    }

    /**
     * Searches the whole detailed OuicheList, in generation order, for the first
     * MISSING slot whose card's KonamiId equals {@code konamiId}.
     */
    private static CardElement findNextMissingSlotByKonamiId(String konamiId) {
        DecksAndCollectionsList detailedOuicheList = OuicheList.getDetailedOuicheList();

        if (detailedOuicheList.getCollections() != null) {
            for (ThemeCollection collection : detailedOuicheList.getCollections()) {
                if (Boolean.TRUE.equals(collection.getConnectToWholeCollection())) {
                    continue;
                }
                CardElement found = findMissingByKonamiIdInCollection(collection, konamiId);
                if (found != null) {
                    return found;
                }
            }
        }

        if (detailedOuicheList.getDecks() != null) {
            for (Deck deck : detailedOuicheList.getDecks()) {
                CardElement found = findMissingByKonamiIdInDeck(deck, konamiId);
                if (found != null) {
                    return found;
                }
            }
        }

        if (detailedOuicheList.getCollections() != null) {
            for (ThemeCollection collection : detailedOuicheList.getCollections()) {
                if (!Boolean.TRUE.equals(collection.getConnectToWholeCollection())) {
                    continue;
                }
                CardElement found = findMissingByKonamiIdInCollection(collection, konamiId);
                if (found != null) {
                    return found;
                }
            }
        }

        return null;
    }

    private static CardElement findMissingByKonamiIdInCollection(ThemeCollection collection, String konamiId) {
        if (collection.getLinkedDecks() != null) {
            for (List<Deck> deckGroup : collection.getLinkedDecks()) {
                if (deckGroup == null) {
                    continue;
                }
                for (Deck deck : deckGroup) {
                    CardElement found = findMissingByKonamiIdInDeck(deck, konamiId);
                    if (found != null) {
                        return found;
                    }
                }
            }
        }
        return findMissingByKonamiIdInSection(collection.getCardsList(), konamiId);
    }

    private static CardElement findMissingByKonamiIdInDeck(Deck deck, String konamiId) {
        if (deck == null) {
            return null;
        }
        CardElement found = findMissingByKonamiIdInSection(deck.getMainDeck(), konamiId);
        if (found != null) {
            return found;
        }
        found = findMissingByKonamiIdInSection(deck.getExtraDeck(), konamiId);
        if (found != null) {
            return found;
        }
        return findMissingByKonamiIdInSection(deck.getSideDeck(), konamiId);
    }

    private static CardElement findMissingByKonamiIdInSection(List<CardElement> section, String konamiId) {
        if (section == null) {
            return null;
        }
        for (CardElement element : section) {
            if (!isEligibleMissingSlot(element)) {
                continue;
            }
            if (konamiId.equals(element.getCard().getKonamiId())) {
                return element;
            }
        }
        return null;
    }

    // =========================================================================
    // Shared helpers
    // =========================================================================

    /**
     * Resolves the live list (within the detailed OuicheList) that backs the section
     * named {@code section} ({@code "main"}, {@code "extra"}, or {@code "side"}) of the
     * deck named {@code deckName}, or the {@code cardsList} of the collection named
     * {@code collectionName} when {@code deckName} is {@code null}.
     *
     * <p>When {@code deckName} is non-{@code null}, the deck is searched first among
     * standalone decks ({@link DecksAndCollectionsList#getDecks()}), then among the
     * linked decks of every collection. {@code collectionName}, if also provided,
     * narrows the search to that collection's linked decks.
     *
     * @return the resolved list, or {@code null} when no matching deck/collection/section
     * could be found in the detailed OuicheList
     */
    private static List<CardElement> resolveTargetSection(
            String deckName, String section, String collectionName) {

        DecksAndCollectionsList detailedOuicheList = OuicheList.getDetailedOuicheList();

        if (deckName != null) {
            if (section == null) {
                return null;
            }
            Deck deck = findDeckByName(detailedOuicheList, deckName, collectionName);
            if (deck == null) {
                return null;
            }
            switch (section.toLowerCase()) {
                case "main":
                    return deck.getMainDeck();
                case "extra":
                    return deck.getExtraDeck();
                case "side":
                    return deck.getSideDeck();
                default:
                    return null;
            }
        }

        if (collectionName != null) {
            ThemeCollection collection = findCollectionByName(detailedOuicheList, collectionName);
            if (collection != null) {
                return collection.getCardsList();
            }
        }

        return null;
    }

    /**
     * Finds a {@link Deck} by name within the detailed OuicheList.
     *
     * <p>If {@code collectionName} is non-{@code null}, only that collection's linked decks
     * are searched. Otherwise, standalone decks are searched first, then every collection's
     * linked decks.
     */
    private static Deck findDeckByName(
            DecksAndCollectionsList detailedOuicheList, String deckName, String collectionName) {

        if (collectionName != null) {
            ThemeCollection collection = findCollectionByName(detailedOuicheList, collectionName);
            return collection == null ? null : findDeckByNameInCollection(collection, deckName);
        }

        if (detailedOuicheList.getDecks() != null) {
            for (Deck deck : detailedOuicheList.getDecks()) {
                if (deck != null && deckName.equals(deck.getName())) {
                    return deck;
                }
            }
        }

        if (detailedOuicheList.getCollections() != null) {
            for (ThemeCollection collection : detailedOuicheList.getCollections()) {
                Deck found = findDeckByNameInCollection(collection, deckName);
                if (found != null) {
                    return found;
                }
            }
        }

        return null;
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
     * Finds a {@link ThemeCollection} by name within the detailed OuicheList, searching
     * non-loose collections first, then loose collections.
     */
    private static ThemeCollection findCollectionByName(
            DecksAndCollectionsList detailedOuicheList, String collectionName) {
        if (detailedOuicheList.getCollections() == null) {
            return null;
        }
        for (ThemeCollection collection : detailedOuicheList.getCollections()) {
            if (collection != null && collectionName.equals(collection.getName())) {
                return collection;
            }
        }
        return null;
    }

    /**
     * Moves a single representative + count for {@code slot} from the compact map
     * corresponding to {@code fromStatus} to the compact map corresponding to
     * {@code toStatus}.
     *
     * <p>{@code toStatus == null} means "the slot becomes {@link OwnershipStatus#MISSING}"
     * and re-adds it to the "cards to acquire" map ({@link OuicheList#getMaOuicheList()}).
     * For a slot that is leaving the detailed OuicheList entirely (no replacement
     * status), call {@link #removeOneFromCompactMap} directly instead of this method.
     *
     * <p>Only {@link OwnershipStatus#OWNED_SUBSTANDARD} has its own dedicated compact map
     * ({@link OuicheList#getMaOuicheListSubstandard()}); {@link OwnershipStatus#MISSING}
     * (and the {@code null} shorthand for it) corresponds to
     * {@link OuicheList#getMaOuicheList()}, the "cards to acquire" map.
     * {@link OwnershipStatus#OWNED} has no compact map: a slot becoming OWNED is removed
     * from whichever map it was in and nothing is added.
     */
    private static void moveSlotBetweenCompactMaps(CardElement slot, OwnershipStatus fromStatus, OwnershipStatus toStatus) {
        removeOneFromCompactMap(slot, fromStatus);
        addOneToCompactMap(slot, toStatus);
    }

    /**
     * Decrements (or removes) the entry for {@code slot} in the compact map
     * corresponding to {@code status}.
     *
     * <p>Map correspondence, mirroring {@link #addOneToCompactMap}'s symmetric
     * treatment of {@code OWNED} as untracked:
     * <ul>
     *   <li>{@link OwnershipStatus#OWNED}: no-op. A fully-owned slot was never added to
     *       either compact map in the first place (see {@link #addOneToCompactMap}), so
     *       it has no entry of its own to remove here. Treating it as equivalent to
     *       {@code MISSING} would decrement whatever <em>other</em>, unrelated slot
     *       happens to share the same card key in the "cards to acquire" map.</li>
     *   <li>{@link OwnershipStatus#OWNED_SUBSTANDARD}: {@link OuicheList#getMaOuicheListSubstandard()}.</li>
     *   <li>{@code null} or {@link OwnershipStatus#MISSING}: {@link OuicheList#getMaOuicheList()}
     *       (the "cards to acquire" map).</li>
     * </ul>
     */
    private static void removeOneFromCompactMap(CardElement slot, OwnershipStatus status) {
        if (status == null || status == OwnershipStatus.OWNED || slot.getCard() == null) {
            return;
        }
        String key = OuicheList.cardKey(slot);
        if (key == null) {
            return;
        }
        if (status == OwnershipStatus.OWNED_SUBSTANDARD) {
            decrementOrRemove(OuicheList.getMaOuicheListSubstandard(), OuicheList.getMaOuicheListSubstandardCounts(), key);
        } else {
            // MISSING — the "cards to acquire" map.
            decrementOrRemove(OuicheList.getMaOuicheList(), OuicheList.getMaOuicheListCounts(), key);
        }
    }

    /**
     * Increments (or inserts) the entry for {@code slot} in the compact map
     * corresponding to {@code status}, using the same map correspondence as
     * {@link #removeOneFromCompactMap}.
     */
    private static void addOneToCompactMap(CardElement slot, OwnershipStatus status) {
        if (status == OwnershipStatus.OWNED || slot.getCard() == null) {
            return;
        }
        String key = OuicheList.cardKey(slot);
        if (key == null) {
            return;
        }
        if (status == OwnershipStatus.OWNED_SUBSTANDARD) {
            LinkedHashMap<String, CardElement> substandardMap = OuicheList.getMaOuicheListSubstandard();
            LinkedHashMap<String, Integer> substandardCounts = OuicheList.getMaOuicheListSubstandardCounts();
            if (substandardMap == null || substandardCounts == null) {
                return;
            }
            OuicheList.addToMap(substandardMap, substandardCounts, key, 1, slot);
        } else {
            // null or MISSING — back on the "cards to acquire" list.
            LinkedHashMap<String, CardElement> missingMap = OuicheList.getMaOuicheList();
            LinkedHashMap<String, Integer> missingCounts = OuicheList.getMaOuicheListCounts();
            if (missingMap == null || missingCounts == null) {
                return;
            }
            OuicheList.addToMap(missingMap, missingCounts, key, 1, slot);
        }
    }

    private static void decrementOrRemove(
            LinkedHashMap<String, CardElement> map, LinkedHashMap<String, Integer> countsMap, String key) {
        if (map == null || countsMap == null) {
            return;
        }
        Integer currentCount = countsMap.get(key);
        if (currentCount == null) {
            return;
        }
        if (currentCount <= 1) {
            countsMap.remove(key);
            map.remove(key);
        } else {
            countsMap.put(key, currentCount - 1);
        }
    }

    /**
     * Adds a brand-new MISSING slot's representation to the "cards to acquire" compact
     * map (used by {@link #onDeckCardAdded} when the new slot could not be filled).
     */
    private static void addNewMissingSlotToCompactMap(CardElement slot) {
        addOneToCompactMap(slot, OwnershipStatus.MISSING);
    }

    /**
     * Adds a brand-new OWNED / OWNED_SUBSTANDARD slot's representation to the
     * corresponding compact map (used by {@link #onDeckCardAdded} when the new slot
     * was immediately filled from {@link OuicheList#getUnusedCards()}).
     *
     * <p>For {@link OwnershipStatus#OWNED}, this is a no-op: a fully-owned new slot is
     * not "missing" and therefore has no entry to add.
     */
    private static void addNewOwnedSlotToCompactMap(CardElement slot, OwnershipStatus status) {
        addOneToCompactMap(slot, status);
    }
}