package Controller;

import Model.CardsLists.*;
import Utils.NameNormalizer;
import javafx.application.Platform;

import java.util.*;

/**
 * Short-lived lookup of card copies by passCode, printCode and konamiId, so that the marking rules
 * do not walk every deck and every owned card once per displayed card.
 *
 * <p>The model has no reliable change signal (its lists are written directly), so an index never
 * outlives the JavaFX event that built it: on the application thread it is discarded as soon as the
 * queued work runs. It is also discarded when something is marked as modified. Elsewhere there is no
 * index unless a caller opens one with {@link #open()}.</p>
 */
public final class MarkingIndex {

    private static final ThreadLocal<MarkingIndex> ACTIVE = new ThreadLocal<>();

    private final Map<List<CardElement>, ListIndex> lists = new IdentityHashMap<>();
    private final Map<OwnedCardsCollection, OwnedIndex> ownedCollections = new IdentityHashMap<>();

    private MarkingIndex() {
    }

    /**
     * @return the index in use on this thread, or {@code null} when lookups must scan the model
     */
    static MarkingIndex active() {
        MarkingIndex index = ACTIVE.get();
        if (index == null && isApplicationThread()) {
            index = new MarkingIndex();
            ACTIVE.set(index);
            Platform.runLater(MarkingIndex::discard);
        }
        return index;
    }

    /**
     * Forgets what was indexed on this thread.
     */
    public static void discard() {
        ACTIVE.remove();
    }

    /**
     * Uses an index until the returned scope is closed. The model must not change meanwhile.
     */
    public static Scope open() {
        ACTIVE.set(new MarkingIndex());
        return MarkingIndex::discard;
    }

    private static boolean isApplicationThread() {
        try {
            return Platform.isFxApplicationThread();
        } catch (RuntimeException toolkitUnavailable) {
            return false;
        }
    }

    /**
     * @return the elements of {@code list} sharing a code with {@code card}, in list order
     */
    List<CardElement> matching(List<CardElement> list, Card card) {
        return lists.computeIfAbsent(list, ListIndex::new).matching(card);
    }

    /**
     * @return every owned copy sharing a code with {@code card}, in collection order
     */
    List<CardElement> ownedCopies(OwnedCardsCollection owned, Card card) {
        return ownedCollections.computeIfAbsent(owned, OwnedIndex::new).all().matching(card);
    }

    /**
     * @return the owned copies of {@code card} stored in a category of that normalised name
     */
    List<CardElement> placedCopies(OwnedCardsCollection owned, String normalizedName, Card card) {
        return ownedCollections.computeIfAbsent(owned, OwnedIndex::new)
                .category(normalizedName)
                .matching(card);
    }

    /**
     * Ends the use of an index.
     */
    public interface Scope extends AutoCloseable {
        @Override
        void close();
    }

    private static final class ListIndex {
        private final List<CardElement> elements = new ArrayList<>();
        private final Map<String, List<Integer>> byPassCode = new HashMap<>();
        private final Map<String, List<Integer>> byPrintCode = new HashMap<>();
        private final Map<String, List<Integer>> byKonamiId = new HashMap<>();

        private ListIndex() {
        }

        private ListIndex(List<CardElement> source) {
            source.forEach(this::add);
        }

        private static void register(Map<String, List<Integer>> map, String code, Integer position) {
            if (code != null) {
                map.computeIfAbsent(code, key -> new ArrayList<>(1)).add(position);
            }
        }

        private static void collect(Map<String, List<Integer>> map, String code, BitSet positions) {
            if (code != null) {
                map.getOrDefault(code, List.of()).forEach(positions::set);
            }
        }

        private void add(CardElement element) {
            if (element == null || element.getCard() == null) {
                return;
            }
            Integer position = elements.size();
            elements.add(element);
            Card card = element.getCard();
            register(byPassCode, card.getPassCode(), position);
            register(byPrintCode, card.getPrintCode(), position);
            register(byKonamiId, card.getKonamiId(), position);
        }

        private List<CardElement> matching(Card card) {
            BitSet positions = new BitSet();
            collect(byPassCode, card.getPassCode(), positions);
            collect(byPrintCode, card.getPrintCode(), positions);
            collect(byKonamiId, card.getKonamiId(), positions);
            List<CardElement> result = new ArrayList<>();
            for (int i = positions.nextSetBit(0); i >= 0; i = positions.nextSetBit(i + 1)) {
                result.add(elements.get(i));
            }
            return result;
        }
    }

    /**
     * The categories are only grouped by name up front; their cards are indexed when first asked for,
     * so that an event which redraws a single card does not pay for the whole collection.
     */
    private static final class OwnedIndex {
        private final List<CardsGroup> groups = new ArrayList<>();
        private final Map<String, List<CardsGroup>> groupsByName = new HashMap<>();
        private final Map<String, ListIndex> categories = new HashMap<>();
        private ListIndex all;

        private OwnedIndex(OwnedCardsCollection owned) {
            for (Box box : owned.getOwnedCollection()) {
                if (box == null) {
                    continue;
                }
                for (CardsGroup cardsGroup : box.getContent()) {
                    if (cardsGroup == null) {
                        continue;
                    }
                    String rawName = cardsGroup.getName() == null ? "" : cardsGroup.getName();
                    String name = NameNormalizer.normalize(OwnedCardsCollection.extractName(rawName, '-'));
                    groups.add(cardsGroup);
                    groupsByName.computeIfAbsent(name, key -> new ArrayList<>()).add(cardsGroup);
                }
            }
        }

        private static ListIndex index(List<CardsGroup> source) {
            ListIndex result = new ListIndex();
            for (CardsGroup cardsGroup : source) {
                cardsGroup.getCardList().forEach(result::add);
            }
            return result;
        }

        private ListIndex category(String normalizedName) {
            return categories.computeIfAbsent(normalizedName,
                    name -> index(groupsByName.getOrDefault(name, List.of())));
        }

        private ListIndex all() {
            if (all == null) {
                all = index(groups);
            }
            return all;
        }
    }
}
