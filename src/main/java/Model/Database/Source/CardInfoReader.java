package Model.Database.Source;

import java.io.IOException;
import java.io.Reader;
import java.util.*;

/**
 * Reads {@code cardinfo.json} (ygoprodeck) as a stream ({@code desktop_database_changes.md} B1, B8, B9). A card without
 * id, name or image is skipped and reported instead of stopping the whole read.
 *
 * <p>Facts: the scalar fields of the card ({@code type}, {@code race}, {@code atk}, {@code desc}, ...; arrays such as
 * {@code typeline} and {@code linkmarkers} joined by {@code |}), those of {@code banlist_info} (prefix
 * {@code banlist_info.}) and of the first {@code misc_info} object (prefix {@code misc_info.}: {@code konami_id},
 * {@code tcg_date}, {@code ocg_date}, {@code formats}, {@code md_rarity}, {@code genesys_points}, and whatever ygoprodeck
 * adds). Counters that change every day ({@code views}, {@code viewsweek}, {@code upvotes}, {@code downvotes}) are
 * dropped. The keys are kept as ygoprodeck writes them, so a new field needs no code change. Two facts have a key of
 * their own ({@code [S4-99]}, names {@code [CONFIRM]}): {@code rarity_codes} (the distinct
 * {@code card_sets[].set_rarity_code}, joined by {@code |}) and {@code cardmarket_price}
 * ({@code card_prices[0].cardmarket_price}, {@code 0.0} when the price list has no such value). With
 * {@code keepFacts = false} no fact is kept except the Konami ID.</p>
 */
public final class CardInfoReader {

    private static final Set<String> NOISY_KEYS = Set.of("views", "viewsweek", "upvotes", "downvotes");
    private static final Set<String> SKIPPED_TOP_LEVEL = Set.of("id", "name", "card_images", "card_sets", "card_prices",
            "misc_info", "banlist_info", "ygoprodeck_url");

    private CardInfoReader() {
    }

    public static CardInfoResult read(Reader reader, boolean keepFacts) throws IOException {
        JsonPullReader source = new JsonPullReader(reader);
        List<SourceCard> cards = new ArrayList<>();
        List<String> skipped = new ArrayList<>();
        boolean dataSeen = false;
        source.beginObject();
        while (source.hasNext()) {
            String key = source.nextName();
            if (!key.equals("data")) {
                source.skipValue();
                continue;
            }
            dataSeen = true;
            source.beginArray();
            int position = 0;
            while (source.hasNext()) {
                position++;
                readCard(source, position, keepFacts, cards, skipped);
            }
            source.endArray();
        }
        source.endObject();
        source.requireEndOfDocument();
        if (!dataSeen) {
            throw new JsonFormatException("no \"data\" array in cardinfo");
        }
        return new CardInfoResult(cards, skipped);
    }

    private static void readCard(JsonPullReader source, int position, boolean keepFacts, List<SourceCard> cards,
                                 List<String> skipped) throws IOException {
        String passcode = null;
        String name = null;
        List<String> imageIds = new ArrayList<>();
        List<String> imageUrls = new ArrayList<>();
        Set<String> setCodes = new LinkedHashSet<>();
        Set<String> rarityCodes = new LinkedHashSet<>();
        Map<String, String> facts = new LinkedHashMap<>();
        source.beginObject();
        while (source.hasNext()) {
            String key = source.nextName();
            switch (key) {
                case "id" -> passcode = source.nextString();
                case "name" -> name = source.nextString();
                case "card_images" -> readImages(source, imageIds, imageUrls);
                case "card_sets" -> readCardSets(source, setCodes, rarityCodes);
                case "card_prices" -> readPrice(source, keepFacts, facts);
                case "banlist_info" -> readScalarObject(source, "banlist_info.", keepFacts, facts);
                case "misc_info" -> readFirstScalarObject(source, "misc_info.", keepFacts, facts);
                default -> {
                    if (SKIPPED_TOP_LEVEL.contains(key) || !keepFacts) {
                        source.skipValue();
                    } else {
                        readFact(source, key.intern(), facts);
                    }
                }
            }
        }
        source.endObject();
        if (passcode == null || name == null || imageIds.isEmpty()) {
            String label = passcode != null ? passcode : (name != null ? name : "no id");
            skipped.add("card number " + position + " (" + label + "): id, name or card_images missing");
            return;
        }
        if (keepFacts && !rarityCodes.isEmpty()) {
            facts.put("rarity_codes", String.join("|", rarityCodes));
        }
        Integer konamiId = parseInteger(facts.get("misc_info.konami_id"));
        cards.add(new SourceCard(trimLeadingZeros(passcode), name, imageIds, imageUrls, new ArrayList<>(setCodes),
                konamiId, new ArrayList<>(rarityCodes), facts));
    }

    private static String trimLeadingZeros(String passcode) {
        String trimmed = passcode.trim();
        int position = 0;
        while (position < trimmed.length() && trimmed.charAt(position) == '0') {
            position++;
        }
        String result = trimmed.substring(position);
        return result.isEmpty() ? "0" : result;
    }

    private static Integer parseInteger(String text) {
        if (text == null) {
            return null;
        }
        try {
            return Integer.valueOf(text);
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    private static void readFact(JsonPullReader source, String key, Map<String, String> into) throws IOException {
        JsonToken token = source.peek();
        if (token == JsonToken.STRING || token == JsonToken.NUMBER) {
            into.put(key, source.nextString());
        } else if (token == JsonToken.BOOLEAN) {
            into.put(key, Boolean.toString(source.nextBoolean()));
        } else if (token == JsonToken.BEGIN_ARRAY) {
            List<String> parts = new ArrayList<>();
            source.beginArray();
            while (source.hasNext()) {
                JsonToken partToken = source.peek();
                if (partToken == JsonToken.STRING || partToken == JsonToken.NUMBER) {
                    parts.add(source.nextString());
                } else {
                    source.skipValue();
                }
            }
            source.endArray();
            into.put(key, String.join("|", parts));
        } else {
            source.skipValue();
        }
    }

    private static boolean isScalar(JsonToken token) {
        return token == JsonToken.STRING || token == JsonToken.NUMBER || token == JsonToken.BOOLEAN;
    }

    private static void readScalarObject(JsonPullReader source, String prefix, boolean keepFacts, Map<String, String> into)
            throws IOException {
        if (source.peek() != JsonToken.BEGIN_OBJECT) {
            source.skipValue();
            return;
        }
        source.beginObject();
        while (source.hasNext()) {
            String key = source.nextName();
            if (!keepFacts || NOISY_KEYS.contains(key) || !isScalar(source.peek())) {
                source.skipValue();
            } else {
                readFact(source, (prefix + key).intern(), into);
            }
        }
        source.endObject();
    }

    /**
     * {@code misc_info} is an array of one object; the Konami ID is wanted even when the facts are not kept.
     */
    private static void readFirstScalarObject(JsonPullReader source, String prefix, boolean keepFacts,
                                              Map<String, String> into) throws IOException {
        if (source.peek() != JsonToken.BEGIN_ARRAY) {
            source.skipValue();
            return;
        }
        source.beginArray();
        boolean first = true;
        while (source.hasNext()) {
            if (first && source.peek() == JsonToken.BEGIN_OBJECT) {
                first = false;
                source.beginObject();
                while (source.hasNext()) {
                    String key = source.nextName();
                    JsonToken token = source.peek();
                    boolean usable = isScalar(token) || token == JsonToken.BEGIN_ARRAY;
                    if (!usable || NOISY_KEYS.contains(key) || (!keepFacts && !key.equals("konami_id"))) {
                        source.skipValue();
                    } else {
                        readFact(source, (prefix + key).intern(), into);
                    }
                }
                source.endObject();
            } else {
                source.skipValue();
            }
        }
        source.endArray();
    }

    private static void readCardSets(JsonPullReader source, Set<String> setCodes, Set<String> rarityCodes)
            throws IOException {
        if (source.peek() != JsonToken.BEGIN_ARRAY) {
            source.skipValue();
            return;
        }
        source.beginArray();
        while (source.hasNext()) {
            if (source.peek() != JsonToken.BEGIN_OBJECT) {
                source.skipValue();
                continue;
            }
            source.beginObject();
            while (source.hasNext()) {
                String key = source.nextName();
                if (key.equals("set_code") && isTextOrNumber(source.peek())) {
                    setCodes.add(source.nextString());
                } else if (key.equals("set_rarity_code") && isTextOrNumber(source.peek())) {
                    String rarityCode = source.nextString();
                    if (!rarityCode.isBlank()) {
                        rarityCodes.add(rarityCode);
                    }
                } else {
                    source.skipValue();
                }
            }
            source.endObject();
        }
        source.endArray();
    }

    private static boolean isTextOrNumber(JsonToken token) {
        return token == JsonToken.STRING || token == JsonToken.NUMBER;
    }

    private static void readImages(JsonPullReader source, List<String> imageIds, List<String> imageUrls) throws IOException {
        if (source.peek() != JsonToken.BEGIN_ARRAY) {
            source.skipValue();
            return;
        }
        source.beginArray();
        while (source.hasNext()) {
            if (source.peek() != JsonToken.BEGIN_OBJECT) {
                source.skipValue();
                continue;
            }
            String imageId = null;
            String imageUrl = "";
            source.beginObject();
            while (source.hasNext()) {
                String key = source.nextName();
                if (key.equals("id") && isTextOrNumber(source.peek())) {
                    imageId = source.nextString();
                } else if (key.equals("image_url") && isTextOrNumber(source.peek())) {
                    imageUrl = source.nextString();
                } else {
                    source.skipValue();
                }
            }
            source.endObject();
            if (imageId != null) {
                imageIds.add(imageId);
                imageUrls.add(imageUrl);
            }
        }
        source.endArray();
    }

    /**
     * Keeps the Cardmarket price of the first entry of {@code card_prices}; the other prices are dropped.
     */
    private static void readPrice(JsonPullReader source, boolean keepFacts, Map<String, String> into) throws IOException {
        if (!keepFacts || source.peek() != JsonToken.BEGIN_ARRAY) {
            source.skipValue();
            return;
        }
        source.beginArray();
        boolean first = true;
        while (source.hasNext()) {
            if (first && source.peek() == JsonToken.BEGIN_OBJECT) {
                first = false;
                String price = "0.0";
                source.beginObject();
                while (source.hasNext()) {
                    String key = source.nextName();
                    if (key.equals("cardmarket_price") && isTextOrNumber(source.peek())) {
                        price = source.nextString();
                    } else {
                        source.skipValue();
                    }
                }
                source.endObject();
                into.put("cardmarket_price", price);
            } else {
                source.skipValue();
            }
        }
        source.endArray();
    }
}
