package Model.CardsLists;

import java.util.*;
import java.util.function.Predicate;

/**
 * Indexed view over a pool of owned {@link CardElement} instances, allowing
 * artwork (imagePath) and KonamiId lookups in O(1) average instead of the
 * O(pool size) linear scans previously performed for every wanted slot.
 *
 * <p>Both indexes preserve the original pool ordering for each key, so that
 * "first eligible match" semantics are identical to the previous
 * implementation. Removing a card updates both indexes and the backing list
 * consistently.
 *
 * <p>Package-private: only {@link OuicheList} and its siblings in
 * {@code Model.CardsLists} should instantiate this class.
 */
final class OuicheListPoolIndex {

    private final List<CardElement> cards;
    private final LinkedHashMap<String, LinkedList<CardElement>> byImagePath;
    private final LinkedHashMap<String, LinkedList<CardElement>> byKonamiId;

    private Set<String> askedArtworks = Set.of();
    private Set<String> askedPrintCodes = Set.of();

    /**
     * Makes a slot that can choose leave the copies with an artwork or a print code some slot asks
     * for.
     */
    void spare(Set<String> artworks, Set<String> printCodes) {
        askedArtworks = artworks;
        askedPrintCodes = printCodes;
    }

    private boolean isAskedFor(CardElement copy) {
        String imagePath = copy.getCard().getImagePath();
        String printCode = copy.getCard().getPrintCode();
        return (imagePath != null && askedArtworks.contains(imagePath))
                || (printCode != null && askedPrintCodes.contains(printCode));
    }

    OuicheListPoolIndex(List<CardElement> source) {
        this.cards = new ArrayList<>(source);
        this.byImagePath = new LinkedHashMap<>();
        this.byKonamiId = new LinkedHashMap<>();
        for (CardElement card : this.cards) {
            index(card);
        }
    }

    private void index(CardElement card) {
        if (card.getCard() == null) {
            return;
        }
        String imagePath = card.getCard().getImagePath();
        if (imagePath != null) {
            byImagePath.computeIfAbsent(imagePath, key -> new LinkedList<>()).add(card);
        }
        String konamiId = card.getCard().getKonamiId();
        if (konamiId != null) {
            byKonamiId.computeIfAbsent(konamiId, key -> new LinkedList<>()).add(card);
        }
    }

    /**
     * Removes {@code card} from the backing list and from both indexes.
     */
    void remove(CardElement card) {
        cards.remove(card);
        if (card.getCard() == null) {
            return;
        }
        String imagePath = card.getCard().getImagePath();
        if (imagePath != null) {
            LinkedList<CardElement> bucket = byImagePath.get(imagePath);
            if (bucket != null) {
                bucket.remove(card);
                if (bucket.isEmpty()) {
                    byImagePath.remove(imagePath);
                }
            }
        }
        String konamiId = card.getCard().getKonamiId();
        if (konamiId != null) {
            LinkedList<CardElement> bucket = byKonamiId.get(konamiId);
            if (bucket != null) {
                bucket.remove(card);
                if (bucket.isEmpty()) {
                    byKonamiId.remove(konamiId);
                }
            }
        }
    }

    /**
     * Finds, removes and returns a card sharing the given imagePath that has the wanted print code
     * and, when {@code qualityRequired}, the wanted quality. When {@code requireKonamiId} is
     * {@code true}, candidates without a KonamiId are skipped (Global-Collection passes).
     * Returns {@code null} if no eligible card is found.
     */
    CardElement takeByImagePath(String imagePath, CardElement wantedSlot,
                                boolean qualityRequired, boolean requireKonamiId, Predicate<CardElement> among) {
        return take(byImagePath.get(imagePath), wantedSlot, qualityRequired, requireKonamiId, among);
    }

    /**
     * Same as {@link #takeByImagePath}, for a card sharing the given KonamiId.
     */
    CardElement takeByKonamiId(String konamiId, CardElement wantedSlot, boolean qualityRequired,
                               Predicate<CardElement> among) {
        return take(byKonamiId.get(konamiId), wantedSlot, qualityRequired, true, among);
    }

    /**
     * A copy nothing asks for by artwork or print code comes first. Then, when the quality is
     * required, the least good copy that fits is taken, which leaves the better ones to slots
     * asking for them; otherwise the first copy in pool order.
     */
    private CardElement take(List<CardElement> bucket, CardElement wantedSlot,
                             boolean qualityRequired, boolean requireKonamiId, Predicate<CardElement> among) {
        if (bucket == null) {
            return null;
        }
        CardElement chosen = null;
        for (CardElement candidate : bucket) {
            if (candidate.getCard() == null
                    || !among.test(candidate)
                    || (requireKonamiId && candidate.getCard().getKonamiId() == null)
                    || !OuicheListDemand.printCodeAccepts(wantedSlot, candidate)) {
                continue;
            }
            if (qualityRequired && !OuicheList.ownedCopySatisfiesQuality(wantedSlot, candidate)) {
                continue;
            }
            if (chosen == null || isBetterChoice(candidate, chosen, qualityRequired)) {
                chosen = candidate;
            }
        }
        if (chosen != null) {
            remove(chosen);
        }
        return chosen;
    }

    private boolean isBetterChoice(CardElement candidate, CardElement chosen, boolean qualityRequired) {
        boolean asked = isAskedFor(candidate);
        if (asked != isAskedFor(chosen)) {
            return !asked;
        }
        return qualityRequired
                && candidate.getEffectiveCondition().compareTo(chosen.getEffectiveCondition()) > 0;
    }

    /**
     * Returns the remaining pool as a flat list, preserving original order.
     */
    List<CardElement> toList() {
        return cards;
    }
}