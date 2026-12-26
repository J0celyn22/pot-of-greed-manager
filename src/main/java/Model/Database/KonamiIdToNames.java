package Model.Database;

import Model.Database.Store.StoredCard;
import Model.Database.Store.StoredCardIndex;

import java.util.HashMap;
import java.util.Map;

/**
 * The card names by language and Konami ID, read from the index of the card store. The languages are those of the name
 * indexes ({@link CardIndexSync#LANGUAGES}).
 */
public class KonamiIdToNames {

    private static Map<String, Map<Integer, String>> namesByLanguage;
    private static Map<String, Integer> enNamesToKonamiId;

    /**
     * The names of one language by Konami ID, read from the card store on the first call.
     *
     * @param language a language code of the name indexes ({@code en}, {@code fr}, {@code ja}, {@code es}, {@code de},
     *                 {@code it}, {@code pt}, {@code ko})
     * @return the names, empty for a language that has none
     */
    public static Map<Integer, String> getNames(String language) {
        if (namesByLanguage == null) {
            loadFromStore();
        }
        return namesByLanguage.getOrDefault(language, Map.of());
    }

    /**
     * The first Konami ID of each English name, read from the card store on the first call.
     */
    public static Map<String, Integer> getEnNamesToKonamiId() {
        if (enNamesToKonamiId == null) {
            loadFromStore();
        }
        return enNamesToKonamiId;
    }

    private static void loadFromStore() {
        publish(CardStores.shared().loadIndex());
    }

    /**
     * Drops the names, so that the next getter reads them from the card store again (tests).
     */
    static void forget() {
        namesByLanguage = null;
        enNamesToKonamiId = null;
        CardNameIndex.forget();
    }

    /**
     * Makes the names of the stored index the ones the getters return: for each language, the name of a card is given
     * to each of its Konami IDs, and each English name to the first Konami ID of its card. A {@code null} index gives
     * empty maps.
     */
    static void publish(StoredCardIndex index) {
        Map<String, Map<Integer, String>> byLanguage = new HashMap<>();
        for (String language : CardIndexSync.LANGUAGES) {
            byLanguage.put(language, new HashMap<>());
        }
        Map<String, Integer> englishToKonamiId = new HashMap<>();
        if (index != null) {
            for (StoredCard card : index.cards()) {
                for (Map.Entry<String, String> name : card.names().entrySet()) {
                    Map<Integer, String> target = byLanguage.get(name.getKey());
                    if (target == null) {
                        continue;
                    }
                    for (Integer konamiId : card.konamiIds()) {
                        target.put(konamiId, name.getValue());
                    }
                }
                String englishName = card.names().get("en");
                if (englishName != null && !card.konamiIds().isEmpty()) {
                    englishToKonamiId.putIfAbsent(englishName, card.konamiIds().get(0));
                }
            }
        }
        namesByLanguage = byLanguage;
        enNamesToKonamiId = englishToKonamiId;
        CardNameIndex.forget();
    }
}
