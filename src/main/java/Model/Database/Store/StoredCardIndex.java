package Model.Database.Store;

import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The derived index read back from the store: cards, artworks, Konami IDs, names and set codes. The facts are read apart
 * ({@link CardStore#facts(String)}, {@link CardStore#factsOfAllCards()}).
 */
public final class StoredCardIndex {

    private final List<String> languages;
    private final Map<String, StoredCard> cardsByPasscode;
    private final Map<Integer, String> passcodeByKonamiId;
    private final Map<String, String> passcodeByImageId;

    StoredCardIndex(List<String> languages, Map<String, StoredCard> cardsByPasscode,
                    Map<Integer, String> passcodeByKonamiId, Map<String, String> passcodeByImageId) {
        this.languages = languages;
        this.cardsByPasscode = cardsByPasscode;
        this.passcodeByKonamiId = passcodeByKonamiId;
        this.passcodeByImageId = passcodeByImageId;
    }

    static String withoutLeadingZeros(String code) {
        String trimmed = code.trim();
        int start = 0;
        while (start < trimmed.length() - 1 && trimmed.charAt(start) == '0') {
            start++;
        }
        return trimmed.substring(start);
    }

    public List<String> languages() {
        return languages;
    }

    public int cardCount() {
        return cardsByPasscode.size();
    }

    /**
     * The cards in pass code order.
     */
    public Collection<StoredCard> cards() {
        return cardsByPasscode.values();
    }

    public StoredCard card(String passcode) {
        return cardsByPasscode.get(withoutLeadingZeros(passcode));
    }

    public String passcodeForKonamiId(int konamiId) {
        return passcodeByKonamiId.get(konamiId);
    }

    /**
     * Any image id (any artwork) to the card's main pass code; a main pass code is its own image id for artwork 1.
     */
    public String passcodeForImageId(String imageId) {
        return passcodeByImageId.get(withoutLeadingZeros(imageId));
    }

    /**
     * The image id of artwork N (1-based) of the card, or {@code null}.
     */
    public String imageId(String passcode, int artwork) {
        StoredCard card = card(passcode);
        if (card == null || artwork < 1 || artwork > card.imageIds().size()) {
            return null;
        }
        return card.imageIds().get(artwork - 1);
    }

    /**
     * The name in the language, then in English, then {@code null}.
     */
    public String displayName(String passcode, String language) {
        StoredCard card = card(passcode);
        if (card == null) {
            return null;
        }
        String wanted = card.names().get(language.toLowerCase(Locale.ROOT));
        return wanted != null ? wanted : card.names().get("en");
    }
}
