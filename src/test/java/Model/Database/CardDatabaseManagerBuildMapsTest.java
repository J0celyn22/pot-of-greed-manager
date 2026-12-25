package Model.Database;

import Model.Database.Source.CardIndexBuilder;
import Model.Database.Source.CardInfoReader;
import Model.Database.Source.CardInfoResult;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.StringReader;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@code desktop_database_changes.md} B1 to B3 ({@code [S4-93]}, {@code [S4-100]}): the cards are joined to their Konami
 * IDs by the {@code misc_info.konami_id} field first, every Konami ID of a name belongs to the card, and the network is
 * asked only for the IDs that no card reaches, never for placeholders ({@code <= 0}) and never when the card file has no
 * {@code misc_info} (a file asked without {@code misc=yes}).
 *
 * <p>Partitions. Card: with field and name index agreeing; with field and no name entry; without field but with a name
 * entry; with several Konami IDs for the name. Index: ID reached by a card; ID reached by none; placeholder ID; no card
 * carries the field.</p>
 */
class CardDatabaseManagerBuildMapsTest {

    private static JSONObject card(int passCode, String name, Integer konamiId) {
        JSONObject card = new JSONObject();
        card.put("id", passCode);
        card.put("name", name);
        card.put("card_images", new JSONArray().put(new JSONObject().put("id", passCode)).put(new JSONObject().put("id", passCode + 1)));
        if (konamiId != null) {
            card.put("misc_info", new JSONArray().put(new JSONObject().put("konami_id", konamiId)));
        }
        return card;
    }

    private static CardInfoResult cardFile(JSONObject... cards) {
        JSONArray data = new JSONArray();
        for (JSONObject card : cards) {
            data.put(card);
        }
        try {
            return CardInfoReader.read(new StringReader(new JSONObject().put("data", data).toString()), true);
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    private static Map<String, List<Integer>> names(Object... pairs) {
        return CardDatabaseManager.englishNamesOf(nameIndex(pairs));
    }

    private static JSONObject nameIndex(Object... pairs) {
        JSONObject names = new JSONObject();
        for (int i = 0; i < pairs.length; i += 2) {
            JSONArray ids = new JSONArray();
            for (int id : (int[]) pairs[i + 1]) {
                ids.put(id);
            }
            names.put((String) pairs[i], ids);
        }
        return names;
    }

    private static CardDatabaseManager.Maps buildMaps(Map<String, List<Integer>> englishNames, CardInfoResult cardInfo,
                                                      CardDatabaseManager.KonamiIdResolver resolver) {
        return CardDatabaseManager.mapsFromBuild(cardInfo, CardIndexBuilder.build(cardInfo, englishNames, null), resolver);
    }

    @Test
    @DisplayName("B1: the konami_id field joins the card even when the name index does not know the name")
    void fieldJoin_withoutNameEntry() {
        Asked asked = new Asked();
        CardDatabaseManager.Maps maps = buildMaps(names(), cardFile(card(100, "Alpha", 4001)), asked::ask);

        assertEquals(100, maps.konamiIdToPassCode().get(4001));
        assertEquals(4001, maps.passCodeToKonamiId().get(100));
        assertEquals(4001, maps.passCodeToKonamiId().get(101));
        assertTrue(asked.ids.isEmpty());
    }

    @Test
    @DisplayName("B2: every Konami ID listed for the name belongs to the card, the field one first")
    void everyKonamiIdOfTheNameBelongsToTheCard() {
        Asked asked = new Asked();
        CardDatabaseManager.Maps maps = buildMaps(
                names("Alpha", new int[]{4002, 4001}), cardFile(card(100, "Alpha", 4001)), asked::ask);

        assertEquals(100, maps.konamiIdToPassCode().get(4001));
        assertEquals(100, maps.konamiIdToPassCode().get(4002));
        assertEquals(4001, maps.passCodeToKonamiId().get(100));
        assertEquals(List.of(4001, 4002), maps.konamiIdToOtherKonamiIds().get(4002));
        assertTrue(asked.ids.isEmpty(), "both IDs are reached: no network");
    }

    @Test
    @DisplayName("B1: a card without the field still joins by its English name (fallback)")
    void nameFallback_whenNoField() {
        Asked asked = new Asked();
        CardDatabaseManager.Maps maps = buildMaps(
                names("Beta", new int[]{5001}),
                cardFile(card(100, "Alpha", 4001), card(200, "Beta", null)), asked::ask);

        assertEquals(200, maps.konamiIdToPassCode().get(5001));
        assertEquals(5001, maps.passCodeToKonamiId().get(200));
    }

    @Test
    @DisplayName("B3: the network is asked once for each ID no card reaches, never for placeholders")
    void network_onlyForUnreachedIds() {
        Asked asked = new Asked();
        buildMaps(
                names("Alpha", new int[]{4001}, "Ghost", new int[]{9001, -86, 0}),
                cardFile(card(100, "Alpha", 4001)), asked::ask);

        assertEquals(List.of(9001), asked.ids);
    }

    @Test
    @DisplayName("B3: a card file without misc_info (asked without misc=yes) gives no network request at all")
    void noMiscInfo_noNetwork() {
        Asked asked = new Asked();
        CardDatabaseManager.Maps maps = buildMaps(
                names("Alpha", new int[]{4001}, "Beta", new int[]{5001}),
                cardFile(card(100, "Alpha", null), card(200, "Beta", null)), asked::ask);

        assertTrue(asked.ids.isEmpty());
        assertEquals(100, maps.konamiIdToPassCode().get(4001), "the name join still works");
    }

    private static final class Asked {
        final List<Integer> ids = new ArrayList<>();

        void ask(Integer konamiId, Map<Integer, Integer> target) {
            ids.add(konamiId);
        }
    }
}
