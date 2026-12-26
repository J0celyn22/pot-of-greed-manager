package Model.Database.Store;

import Model.Database.Source.BuildResult;
import Model.Database.Source.BuiltCard;
import Model.Database.Source.SourceCard;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Gives each card its name in each language. The English name is the name of the card file (YGOPRODeck): a name index
 * can list several English names for one Konami ID, among them unofficial translations. In every other language, and in
 * English when the card file gives no name, the name is the one that language's index lists for the first Konami ID of
 * the card that it knows.
 */
public final class LanguageNames {

    private LanguageNames() {
    }

    /**
     * @param nameIndexes for each language code, the name index (name to Konami IDs)
     * @return for each pass code, the language code to name
     */
    public static Map<String, Map<String, String>> assign(BuildResult result, List<SourceCard> sourceCards,
                                                          Map<String, Map<String, List<Integer>>> nameIndexes,
                                                          List<String> languages) {
        Map<String, Map<Integer, String>> reverseByLanguage = new HashMap<>();
        for (String language : languages) {
            Map<Integer, String> reverse = new HashMap<>();
            Map<String, List<Integer>> index = nameIndexes.get(language);
            if (index != null) {
                for (Map.Entry<String, List<Integer>> entry : index.entrySet()) {
                    for (Integer konamiId : entry.getValue()) {
                        reverse.putIfAbsent(konamiId, entry.getKey());
                    }
                }
            }
            reverseByLanguage.put(language, reverse);
        }
        Map<String, SourceCard> sourceByPasscode = new HashMap<>();
        for (SourceCard card : sourceCards) {
            sourceByPasscode.putIfAbsent(card.passcode(), card);
        }
        Map<String, Map<String, String>> namesByPasscode = new LinkedHashMap<>();
        for (BuiltCard card : result.cards()) {
            Map<String, String> names = new LinkedHashMap<>();
            for (String language : languages) {
                Map<Integer, String> reverse = reverseByLanguage.get(language);
                String name = null;
                if (language.equals("en")) {
                    SourceCard source = sourceByPasscode.get(card.passcode());
                    name = source == null || source.name().isBlank() ? null : source.name();
                }
                if (name == null) {
                    for (Integer konamiId : card.konamiIds()) {
                        name = reverse.get(konamiId);
                        if (name != null) {
                            break;
                        }
                    }
                }
                if (name != null) {
                    names.put(language, name);
                }
            }
            namesByPasscode.put(card.passcode(), names);
        }
        return namesByPasscode;
    }
}
