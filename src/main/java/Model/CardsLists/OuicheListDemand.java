package Model.CardsLists;

import java.util.*;
import java.util.function.Consumer;

/**
 * How demanding a wanted slot is. Slots are served from the most to the least demanding across the
 * whole list, so that a slot accepting many copies does not take the one another slot needs.
 *
 * <p>The specific artwork is not part of it: it has its own step, before every other slot.
 */
record OuicheListDemand(boolean printCode, boolean rarity, CardCondition condition, boolean ownCategory,
                        boolean dontRemove) {

    private static final Comparator<OuicheListDemand> MOST_DEMANDING_FIRST = Comparator
            .comparing((OuicheListDemand demand) -> !demand.printCode())
            .thenComparing(demand -> !demand.rarity())
            .thenComparing(OuicheListDemand::condition)
            .thenComparing(demand -> !demand.ownCategory())
            .thenComparing(demand -> !demand.dontRemove());

    static OuicheListDemand of(CardElement slot) {
        return new OuicheListDemand(
                slot.getCard() != null && slot.getCard().getPrintCode() != null,
                slot.getRarity() != null,
                slot.getEffectiveCondition(),
                false,
                Boolean.TRUE.equals(slot.getDontRemove()));
    }

    /**
     * Whether {@code ownedCopy} has the print code {@code slot} asks for, if it asks for one.
     */
    static boolean printCodeAccepts(CardElement slot, CardElement ownedCopy) {
        String wantedPrintCode = slot.getCard().getPrintCode();
        return wantedPrintCode == null || wantedPrintCode.equals(ownedCopy.getCard().getPrintCode());
    }

    /**
     * Lets {@code pool} spare the artworks and print codes that slots of {@code list} ask for.
     */
    static void spareAskedCopies(DecksAndCollectionsList list, OuicheListPoolIndex... pools) {
        Set<String> artworks = new HashSet<>();
        Set<String> printCodes = new HashSet<>();
        Consumer<CardElement> collect = slot -> {
            if (slot.getCard() == null) {
                return;
            }
            if (OuicheListSharing.wantsSpecificArtwork(slot)) {
                artworks.add(slot.getCard().getImagePath());
            }
            if (slot.getCard().getPrintCode() != null) {
                printCodes.add(slot.getCard().getPrintCode());
            }
        };
        forEachSlot(list, false, collect);
        forEachSlot(list, true, collect);
        for (OuicheListPoolIndex pool : pools) {
            pool.spare(artworks, printCodes);
        }
    }

    /**
     * The demands present in the Global or non-Global slots of {@code list}, in serving order. The non-Global ones
     * include the "don't remove" cards of the Global Collections, which need their own copy like any other.
     */
    static List<OuicheListDemand> ordered(DecksAndCollectionsList list, boolean global,
                                          OuicheListCategories categories) {
        TreeSet<OuicheListDemand> demands = new TreeSet<>(MOST_DEMANDING_FIRST);
        Consumer<CardElement> add = slot -> {
            demands.add(of(slot));
            if (categories.hasCategoryFor(slot)) {
                demands.add(of(slot).fromOwnCategory());
            }
        };
        forEachSlot(list, global, add);
        if (!global) {
            forEachSlot(list, true, slot -> {
                if (Boolean.TRUE.equals(slot.getDontRemove())) {
                    add.accept(slot);
                }
            });
        }
        return new ArrayList<>(demands);
    }

    static void forEachSlot(DecksAndCollectionsList list, boolean global,
                            Consumer<CardElement> action) {
        if (list.getCollections() != null) {
            for (ThemeCollection collection : list.getCollections()) {
                if (collection.isGlobal() != global) {
                    continue;
                }
                for (List<Deck> deckGroup : collection.getLinkedDecks()) {
                    deckGroup.forEach(deck -> forEachSlot(deck, action));
                }
                collection.getCardsList().forEach(action);
            }
        }
        if (!global && list.getDecks() != null) {
            list.getDecks().forEach(deck -> forEachSlot(deck, action));
        }
    }

    private static void forEachSlot(Deck deck, Consumer<CardElement> action) {
        deck.getMainDeck().forEach(action);
        deck.getExtraDeck().forEach(action);
        deck.getSideDeck().forEach(action);
    }

    /**
     * The same demand, restricted to the copies of the category named after the slot's Deck or Collection.
     */
    OuicheListDemand fromOwnCategory() {
        return new OuicheListDemand(printCode, rarity, condition, true, dontRemove);
    }

    /**
     * Whether {@code slot} has this demand, whichever copies are looked at.
     */
    boolean isThatOf(CardElement slot) {
        return of(slot).equals(ownCategory ? new OuicheListDemand(printCode, rarity, condition, false, dontRemove)
                : this);
    }
}
