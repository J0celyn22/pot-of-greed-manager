package Model.CardsLists;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Lets slots of a Collection share an owned copy that already validates another slot, without taking
 * a further copy from the pool.
 *
 * <p>Sharing counts the maximum, not the sum: each validated source slot covers one target slot,
 * whether that target was already validated or not, so calling it again changes nothing.
 */
final class OuicheListSharing {

    private OuicheListSharing() {
    }

    /**
     * Whether the copy validating {@code source} can also serve {@code target}: same card, and for a
     * target asking for a specific artwork, a source asking for that same artwork.
     */
    static boolean accepts(CardElement source, CardElement target) {
        if (source.getCard() == null || target.getCard() == null) {
            return false;
        }
        String konamiId = target.getCard().getKonamiId();
        if (konamiId == null || !konamiId.equals(source.getCard().getKonamiId())) {
            return false;
        }
        return !wantsSpecificArtwork(target)
                || (wantsSpecificArtwork(source)
                && Objects.equals(source.getCard().getImagePath(), target.getCard().getImagePath()));
    }

    static boolean wantsSpecificArtwork(CardElement slot) {
        return Boolean.TRUE.equals(slot.getSpecificArtwork());
    }

    /**
     * Shares validated copies between the decks of one linked group.
     */
    static void shareWithinGroup(List<Deck> deckGroup) {
        for (Deck source : deckGroup) {
            for (Deck target : deckGroup) {
                if (source != target) {
                    share(slotsOf(source), slotsOf(target));
                }
            }
        }
    }

    /**
     * Validates the Collection's own cards with the copies validating its decks.
     */
    static void shareDecksWithCardsList(ThemeCollection collection) {
        share(deckSlotsOf(collection), collection.getCardsList());
    }

    /**
     * Validates deck slots with the copies validating the specific artwork cards of the Collection's
     * own list, which are served before the deck slots that accept any artwork.
     */
    static void shareSpecificArtworkWithDecks(ThemeCollection collection) {
        List<CardElement> specificCards = collection.getCardsList().stream()
                .filter(OuicheListSharing::wantsSpecificArtwork)
                .toList();
        share(specificCards, deckSlotsOf(collection));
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

    private static void share(List<CardElement> sources, List<CardElement> targets) {
        List<CardElement> available = new ArrayList<>();
        for (CardElement source : sources) {
            if (isShareable(source) && source.getOwnershipStatus() != OwnershipStatus.MISSING) {
                available.add(source);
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
                    if (consume(available, target) && missing) {
                        target.setOwnershipStatus(OwnershipStatus.OWNED);
                    }
                }
            }
        }
    }

    private static boolean consume(List<CardElement> available, CardElement target) {
        for (int i = 0; i < available.size(); i++) {
            if (accepts(available.get(i), target)) {
                available.remove(i);
                return true;
            }
        }
        return false;
    }

    /**
     * A "don't remove" card needs its own copy.
     */
    private static boolean isShareable(CardElement slot) {
        return !Boolean.TRUE.equals(slot.getDontRemove());
    }
}
