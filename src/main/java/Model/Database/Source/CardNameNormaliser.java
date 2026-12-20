package Model.Database.Source;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The form of a card name used by the fallback join ({@code desktop_database_changes.md} B5): HTML entities decoded,
 * Latin accents removed, lower case, only letters and digits kept. Marks of other scripts (kana voicing, Hangul) are kept.
 */
public final class CardNameNormaliser {

    private static final Pattern ENTITY = Pattern.compile("&(#x[0-9a-fA-F]+|#[0-9]+|amp|lt|gt|quot|apos);");

    private CardNameNormaliser() {
    }

    public static String normalise(String name) {
        String decoded = decodeEntities(name);
        String decomposed = Normalizer.normalize(decoded, Normalizer.Form.NFKD).toLowerCase(Locale.ROOT);
        StringBuilder builder = new StringBuilder();
        for (int position = 0; position < decomposed.length(); position++) {
            char character = decomposed.charAt(position);
            boolean isAccent = Character.getType(character) == Character.NON_SPACING_MARK;
            if (isAccent) {
                char previous = builder.length() == 0 ? ' ' : builder.charAt(builder.length() - 1);
                if (previous < 128) {
                    continue;
                }
            }
            if (Character.isLetterOrDigit(character) || isAccent) {
                builder.append(character);
            }
        }
        return builder.toString();
    }

    private static String decodeEntities(String text) {
        if (text.indexOf('&') < 0) {
            return text;
        }
        Matcher matcher = ENTITY.matcher(text);
        StringBuilder builder = new StringBuilder();
        int copiedUpTo = 0;
        while (matcher.find()) {
            builder.append(text, copiedUpTo, matcher.start());
            builder.append(decodeOne(matcher.group(1), matcher.group()));
            copiedUpTo = matcher.end();
        }
        builder.append(text, copiedUpTo, text.length());
        return builder.toString();
    }

    private static String decodeOne(String body, String original) {
        switch (body) {
            case "amp":
                return "&";
            case "lt":
                return "<";
            case "gt":
                return ">";
            case "quot":
                return "\"";
            case "apos":
                return "'";
            default:
                break;
        }
        try {
            int codePoint = body.startsWith("#x") ? Integer.parseInt(body.substring(2), 16) : Integer.parseInt(body.substring(1));
            return Character.isValidCodePoint(codePoint) ? new String(Character.toChars(codePoint)) : original;
        } catch (NumberFormatException exception) {
            return original;
        }
    }
}
