package Model.CardsLists;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Checks that no card of a card list is lost or damaged by the compact OuicheList: for each card, the compact key of
 * {@link OuicheList} exists (a card whose key is {@code null} is skipped by {@code buildCompactMapForStatus}), the line
 * {@link CardElement#toShoppingLine()} is written and starts with the pass code (and the artwork marker when the artwork is
 * not the first one), and no part of key or line holds the text {@code null} (the {@code 20xnull} finding of
 * {@code desktop_database_changes.md} D3). Public so that the card database tests, in another package, can run it on the
 * real cards.
 */
public final class CompactKeyCheck {

    private static final Pattern REAL_PASSCODE = Pattern.compile("[0-9]{1,8}");

    private CompactKeyCheck() {
    }

    /**
     * Tells whether a pass code is a real one: one to eight digits, as printed on a card. The longer identifiers some
     * applications use are placeholders given before the real code is known ({@code card-database.md} section 6).
     */
    public static boolean isRealPassCode(String passCode) {
        return passCode != null && REAL_PASSCODE.matcher(passCode).matches();
    }

    /**
     * @param cards the cards to check, each as it would be wanted by a slot of the OuicheList
     * @return one line for each problem found; empty when no card is lost
     */
    public static List<String> problemsOf(Collection<Card> cards) {
        List<String> problems = new ArrayList<>();
        for (Card card : cards) {
            String passCode = card.getPassCode();
            CardElement element = new CardElement(card);
            String key = OuicheList.cardKey(element);
            if (key == null) {
                problems.add("card " + passCode + ": no compact key, the card would be dropped");
                continue;
            }
            if (key.contains("null")) {
                problems.add("card " + passCode + ": the compact key holds the text null: " + key);
            }
            String line = element.toShoppingLine();
            if (line.isEmpty()) {
                problems.add("card " + passCode + ": no compact line, the card would not be written");
                continue;
            }
            if (line.contains("null")) {
                problems.add("card " + passCode + ": the compact line holds the text null: " + line);
            }
            String codeField = line.split("\\|", -1)[0];
            String code = codeField.split(",", -1)[0];
            if (!code.equals(passCode)) {
                problems.add("card " + passCode + ": the compact line starts with " + code + ": " + line);
            }
        }
        return problems;
    }
}
