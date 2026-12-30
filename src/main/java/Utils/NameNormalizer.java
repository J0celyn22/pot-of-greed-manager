package Utils;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * The form under which the names of decks, collections, boxes and categories are compared:
 * no accents, no surrounding spaces, lower case.
 *
 * <p>The card marking rules ask for the same few names once per owned card, so each result is
 * remembered. It depends only on the given text, so it never has to be discarded.</p>
 */
public final class NameNormalizer {

    private static final Pattern COMBINING_MARKS = Pattern.compile("\\p{M}");

    private static final Map<String, String> NORMALIZED_NAMES = new ConcurrentHashMap<>();

    private NameNormalizer() {
    }

    /**
     * @return the comparison form of {@code name}, or an empty string when {@code name} is {@code null}
     */
    public static String normalize(String name) {
        if (name == null) {
            return "";
        }
        return NORMALIZED_NAMES.computeIfAbsent(name, text -> COMBINING_MARKS
                .matcher(Normalizer.normalize(text, Normalizer.Form.NFD))
                .replaceAll("")
                .trim()
                .toLowerCase(Locale.ROOT));
    }
}
