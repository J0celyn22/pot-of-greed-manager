package Model.Database;

import Model.Database.Source.BuildResult;
import Model.Database.Source.BuiltCard;

import java.util.*;

/**
 * Measures, on the real files, how much the open points {@code (a)}, {@code (b)} and {@code (c)} of {@code card-database.md}
 * section 11 ({@code [CONFIRM]}) change what the application shows. Measures only: nothing here decides or promotes a
 * {@code [CONFIRM]}.
 */
final class RealDatabaseOpenPoints {

    private RealDatabaseOpenPoints() {
    }

    /**
     * (a) Names are kept per card, not per Konami ID: for each language, how many cards that have several Konami IDs have a
     * different name under two of them (those are the cards where the per-Konami-ID maps of the old code differed).
     */
    static List<String> namesPerCard(BuildResult built, Map<String, Map<String, List<Integer>>> nameIndexes) {
        List<String> lines = new ArrayList<>();
        int severalIds = 0;
        for (BuiltCard card : built.cards()) {
            if (card.konamiIds().size() > 1) {
                severalIds++;
            }
        }
        lines.add("(a) cards with several Konami IDs: " + severalIds);
        for (Map.Entry<String, Map<String, List<Integer>>> language : new TreeMap<>(nameIndexes).entrySet()) {
            Map<Integer, String> nameOfKonamiId = invert(language.getValue());
            int differing = 0;
            List<String> examples = new ArrayList<>();
            for (BuiltCard card : built.cards()) {
                if (card.konamiIds().size() < 2) {
                    continue;
                }
                Set<String> names = new LinkedHashSet<>();
                for (Integer konamiId : card.konamiIds()) {
                    String name = nameOfKonamiId.get(konamiId);
                    if (name != null) {
                        names.add(name);
                    }
                }
                if (names.size() > 1) {
                    differing++;
                    if (examples.size() < 3) {
                        examples.add(card.passcode() + " " + names);
                    }
                }
            }
            lines.add("(a) " + language.getKey() + ": " + differing + " card(s) with different names under their Konami IDs"
                    + (examples.isEmpty() ? "" : ", e.g. " + examples));
        }
        return lines;
    }

    /**
     * (b) Each English name maps to the first Konami ID of its card: how many English names list several Konami IDs.
     */
    static List<String> englishNames(Map<String, List<Integer>> englishNames) {
        int several = 0;
        for (List<Integer> konamiIds : englishNames.values()) {
            if (konamiIds.size() > 1) {
                several++;
            }
        }
        return List.of("(b) English names that list several Konami IDs: " + several + " of " + englishNames.size());
    }

    /**
     * (c) {@code cardPasscodesList} follows the store order instead of the card file order: how many positions differ.
     */
    static List<String> passcodeOrder(List<Integer> fileOrder, List<Integer> storeOrder) {
        int differing = 0;
        int common = Math.min(fileOrder.size(), storeOrder.size());
        for (int i = 0; i < common; i++) {
            if (!fileOrder.get(i).equals(storeOrder.get(i))) {
                differing++;
            }
        }
        return List.of("(c) cardPasscodesList: " + differing + " of " + common + " positions differ between the card file order"
                + " and the store order");
    }

    private static Map<Integer, String> invert(Map<String, List<Integer>> index) {
        Map<Integer, String> result = new HashMap<>();
        for (String name : new java.util.TreeSet<>(index.keySet())) {
            for (Integer konamiId : index.get(name)) {
                result.putIfAbsent(konamiId, name);
            }
        }
        return result;
    }
}
