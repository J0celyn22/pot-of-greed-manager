package Model.CardsLists;

import java.util.*;

/**
 * Lets slots of a Collection share an owned copy that already validates another slot, without taking
 * a further copy from the pool.
 *
 * <p>Sharing counts the maximum, not the sum: each owned copy held by the source slots covers one
 * target slot, whether that target was already validated or not, so calling it again changes nothing.
 * One instance follows one generation and remembers which copy validates each slot.
 */
final class OuicheListSharing {

    private final Map<CardElement, CardElement> copies = new IdentityHashMap<>();

    /**
     * Whether the copy validating {@code source} can also serve {@code target}: same card, and for a
     * target asking for a specific artwork, a source asking for that same artwork; for a target
     * asking for a print code, a source asking for that same print code.
     */
    static boolean accepts(CardElement source, CardElement target) {
        return accepts(source, source, target);
    }

    /**
     * Same, for a known owned copy: the print code is the copy's, not the one the source asks for.
     */
    private static boolean accepts(CardElement source, CardElement copy, CardElement target) {
        if (source.getCard() == null || target.getCard() == null) {
            return false;
        }
        String konamiId = target.getCard().getKonamiId();
        if (konamiId == null || !konamiId.equals(source.getCard().getKonamiId())) {
            return false;
        }
        if (!OuicheListDemand.printCodeAccepts(target, copy)) {
            return false;
        }
        return !wantsSpecificArtwork(target)
                || (wantsSpecificArtwork(source)
                && Objects.equals(source.getCard().getImagePath(), target.getCard().getImagePath()));
    }

    CardElement copyOf(CardElement slot) {
        return copies.get(slot);
    }

    void recordCopy(CardElement slot, CardElement ownedCopy) {
        copies.put(slot, ownedCopy);
    }

    static boolean wantsSpecificArtwork(CardElement slot) {
        return Boolean.TRUE.equals(slot.getSpecificArtwork());
    }

    /**
     * Shares validated copies between the decks of one linked group.
     */
    void shareWithinGroup(List<Deck> deckGroup, OwnershipStatus round) {
        for (Deck source : deckGroup) {
            for (Deck target : deckGroup) {
                if (source != target) {
                    share(slotsOf(source), slotsOf(target), round);
                }
            }
        }
    }

    /**
     * Validates the Collection's own cards with the copies validating its decks.
     */
    void shareDecksWithCardsList(ThemeCollection collection, OwnershipStatus round) {
        share(deckSlotsOf(collection), collection.getCardsList(), round);
    }

    /**
     * Validates deck slots with the copies validating the Collection's own cards, which may have
     * been served before them because they are more demanding.
     */
    void shareCardsListWithDecks(ThemeCollection collection, OwnershipStatus round) {
        share(collection.getCardsList(), deckSlotsOf(collection), round);
    }

    private static List<CardElement> slotsOf(Deck deck) {
        List<CardElement> slots = new ArrayList<>(deck.getMainDeck());
        slots.addAll(deck.getExtraDeck());
        slots.addAll(deck.getSideDeck());
        return slots;
    }

    private static List<CardElement> deckSlotsOf(ThemeCollection collection) {
        List<CardElement> slots = new ArrayList<>();
        for (List<Deck> deckGroup : collection.getLinkedDecks()) {
            for (Deck deck : deckGroup) {
                slots.addAll(slotsOf(deck));
            }
        }
        return slots;
    }

    private void share(List<CardElement> sources, List<CardElement> targets, OwnershipStatus round) {
        Map<CardElement, CardElement> available = new IdentityHashMap<>();
        List<CardElement> holders = new ArrayList<>();
        for (CardElement source : sources) {
            CardElement copy = copies.get(source);
            if (copy != null && isShareable(source) && available.putIfAbsent(copy, source) == null) {
                holders.add(source);
            }
        }
        // Targets already validated use up their source first; specific artwork before any artwork.
        for (boolean missing : new boolean[]{false, true}) {
            for (boolean specific : new boolean[]{true, false}) {
                for (CardElement target : targets) {
                    if (!isShareable(target)
                            || wantsSpecificArtwork(target) != specific
                            || (target.getOwnershipStatus() == OwnershipStatus.MISSING) != missing) {
                        continue;
                    }
                    if (missing) {
                        validate(target, holders, round);
                    } else {
                        release(target, holders);
                    }
                }
            }
        }
    }

    /**
     * Sets aside the source covering an already validated target: the one holding the same copy,
     * otherwise the first one that could serve it.
     */
    private void release(CardElement target, List<CardElement> holders) {
        CardElement targetCopy = copies.get(target);
        for (int i = 0; i < holders.size(); i++) {
            if (copies.get(holders.get(i)) == targetCopy) {
                holders.remove(i);
                return;
            }
        }
        for (int i = 0; i < holders.size(); i++) {
            if (accepts(holders.get(i), copies.get(holders.get(i)), target)) {
                holders.remove(i);
                return;
            }
        }
    }

    /**
     * Gives a missing target the copy of the first source that can serve it. A copy below the
     * required quality is only shared in the round accepting any copy.
     */
    private void validate(CardElement target, List<CardElement> holders, OwnershipStatus round) {
        for (int i = 0; i < holders.size(); i++) {
            CardElement copy = copies.get(holders.get(i));
            if (!accepts(holders.get(i), copy, target)) {
                continue;
            }
            boolean fits = OuicheListComputer.ownedCopySatisfiesQuality(target, copy);
            if (!fits && round == OwnershipStatus.OWNED) {
                continue;
            }
            target.setOwnershipStatus(fits ? OwnershipStatus.OWNED : OwnershipStatus.OWNED_SUBSTANDARD);
            if (!fits) {
                target.setMatchedOwnedCopy(copy);
            }
            copies.put(target, copy);
            holders.remove(i);
            return;
        }
    }

    /**
     * A "don't remove" card needs its own copy.
     */
    private static boolean isShareable(CardElement slot) {
        return !Boolean.TRUE.equals(slot.getDontRemove());
    }
}
