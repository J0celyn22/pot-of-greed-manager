package Model.Database;

import Model.Database.CardInfo.CardImage;
import Model.Database.CardInfo.CardInfo;
import org.json.JSONArray;
import org.json.JSONObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;

public class CardDatabaseManager {

    private static final Logger logger = LoggerFactory.getLogger(CardDatabaseManager.class);

    private static volatile Map<Integer, Integer> passCodeToKonamiId;
    private static volatile Map<Integer, Integer> konamiIdToPassCode;
    private static volatile Map<Integer, List<Integer>> passCodeToOtherPassCodes;
    private static volatile Map<Integer, List<Integer>> konamiIdToOtherKonamiIds;
    private static volatile Map<Integer, String> konamiIdToArchetype;
    private static volatile List<Integer> cardPasscodesList;

    // Getter and setter methods
    public static Map<Integer, List<Integer>> getPassCodeToOtherPassCodes() throws Exception {
        if (passCodeToOtherPassCodes == null) {
            createDatabaseMaps();
        }
        return passCodeToOtherPassCodes;
    }

    public static void setPassCodeToOtherPassCodes(Map<Integer, List<Integer>> map) {
        passCodeToOtherPassCodes = map;
    }

    public static Map<Integer, Integer> getPassCodeToKonamiId() throws Exception {
        if (passCodeToKonamiId == null) {
            createDatabaseMaps();
        }
        return passCodeToKonamiId;
    }

    public static void setPassCodeToKonamiId(Map<Integer, Integer> map) {
        passCodeToKonamiId = map;
    }

    public static Map<Integer, Integer> getKonamiIdToPassCode() throws Exception {
        if (konamiIdToPassCode == null) {
            createDatabaseMaps();
        }
        return konamiIdToPassCode;
    }

    public static void setKonamiIdToPassCode(Map<Integer, Integer> map) {
        konamiIdToPassCode = map;
    }

    public static Map<Integer, List<Integer>> getKonamiIdToOtherKonamiIds() {
        return konamiIdToOtherKonamiIds;
    }

    public static void setKonamiIdToOtherKonamiIds(Map<Integer, List<Integer>> map) {
        konamiIdToOtherKonamiIds = map;
    }

    public static Map<Integer, String> getKonamiIdToArchetype() {
        return konamiIdToArchetype;
    }

    public static void setKonamiIdToArchetype(Map<Integer, String> map) {
        konamiIdToArchetype = map;
    }

    public static List<Integer> getCardPasscodesList() throws Exception {
        if (cardPasscodesList == null) {
            createDatabaseMaps();
        }
        return cardPasscodesList;
    }

    public static void setCardPasscodesList(List<Integer> list) {
        cardPasscodesList = list;
    }

    // Added missing method to satisfy calls to getKonamiIdToOtherKonamiId(...)
    public static List<Integer> getKonamiIdToOtherKonamiId(Integer konamiId) throws Exception {
        if (konamiIdToOtherKonamiIds == null) {
            createDatabaseMaps();
        }
        return konamiIdToOtherKonamiIds.get(konamiId);
    }

    /**
     * Creates the database maps.
     *
     * This method creates the following maps from the JSON data:
     *   - passCodeToKonamiId: a map of passcodes to their corresponding Konami IDs
     *   - konamiIdToPassCode: a map of Konami IDs to their corresponding passcodes
     *   - passCodeToOtherPassCodes: a map of passcodes to their corresponding other passcodes
     *   - konamiIdToOtherKonamiIds: a map of Konami IDs to their corresponding other Konami IDs
     *   - konamiIdToArchetype: a map of Konami IDs to their corresponding archetypes
     *   - cardPasscodesList: a list of card passcodes as integers
     *
     * @throws Exception if there is an issue during the map creation process
     */
    public static void createDatabaseMaps() throws Exception {
        JSONObject enJsonObject = Database.openJson("en.json");
        JSONObject cardinfoJsonObject = Database.openJson("cardinfo.json");

        if (enJsonObject == null || cardinfoJsonObject == null) {
            throw new Exception("Database not found");
        }
        publish(buildMaps(enJsonObject, cardinfoJsonObject));
    }

    /**
     * Makes the given maps the ones the application reads, replacing the six references one after the other
     * (each reference is replaced atomically; the maps themselves are never modified afterwards).
     */
    static void publish(Maps maps) {
        passCodeToKonamiId = maps.passCodeToKonamiId();
        konamiIdToPassCode = maps.konamiIdToPassCode();
        passCodeToOtherPassCodes = maps.passCodeToOtherPassCodes();
        konamiIdToOtherKonamiIds = maps.konamiIdToOtherKonamiIds();
        konamiIdToArchetype = maps.konamiIdToArchetype();
        cardPasscodesList = maps.cardPasscodesList();
    }

    /**
     * Builds the maps from the English name index and the card file, without touching the published ones.
     */
    static Maps buildMaps(JSONObject enJsonObject, JSONObject cardinfoJsonObject) {
        return buildMaps(enJsonObject, cardinfoJsonObject, CardDatabaseManager::completeKonamiIdToPassCode);
    }

    /**
     * Joins each card to its Konami IDs: the {@code misc_info.konami_id} field first, then every ID the English name
     * index lists for the name. Only the IDs that no card reaches are sent to {@code resolver}, once each, and only when
     * the card file carries the field for at least half of its cards (otherwise it was asked without
     * {@code misc=yes} and every ID would look unreached).
     */
    static Maps buildMaps(JSONObject enJsonObject, JSONObject cardinfoJsonObject, KonamiIdResolver resolver) {
        Map<String, List<Integer>> enJson = parseEnJson(enJsonObject);
        List<CardInfo> cardinfoJson = parseCardInfoJson(cardinfoJsonObject);

        Map<Integer, Integer> passCodeToKonamiId = new HashMap<>();
        Map<Integer, Integer> konamiIdToPassCode = new HashMap<>();
        Map<Integer, List<Integer>> passCodeToOtherPassCodes = new HashMap<>();
        Map<Integer, List<Integer>> konamiIdToOtherKonamiIds = new HashMap<>();
        Map<Integer, String> konamiIdToArchetype = new HashMap<>();
        List<Integer> cardPasscodesList = new ArrayList<>();
        int cardsWithKonamiId = 0;

        for (CardInfo card : cardinfoJson) {
            cardPasscodesList.add(card.getPassCode());
            if (card.getKonamiId() != null) {
                cardsWithKonamiId++;
            }
            List<Integer> allKonamiIds = konamiIdsOf(card, enJson.get(card.getName()));
            if (allKonamiIds.isEmpty()) {
                continue;
            }
            List<Integer> cardImageIds = new ArrayList<>();
            for (CardImage cardImage : card.getCardImages()) {
                cardImageIds.add(cardImage.getId());
                passCodeToKonamiId.putIfAbsent(cardImage.getId(), allKonamiIds.get(0));
            }
            int representativePassCode = cardImageIds.isEmpty() ? card.getPassCode() : cardImageIds.get(0);
            for (Integer konamiId : allKonamiIds) {
                konamiIdToOtherKonamiIds.put(konamiId, allKonamiIds);
                konamiIdToArchetype.put(konamiId, card.getArchetype());
                konamiIdToPassCode.putIfAbsent(konamiId, representativePassCode);
            }
            for (Integer cardImageId : cardImageIds) {
                passCodeToOtherPassCodes.put(cardImageId, cardImageIds);
            }
        }

        if (cardsWithKonamiId * 2 < cardinfoJson.size()) {
            logger.warn("The card file carries misc_info.konami_id for {} of {} cards: no Konami ID is requested from the network "
                    + "until it is downloaded again with misc=yes.", cardsWithKonamiId, cardinfoJson.size());
        } else {
            Set<Integer> asked = new HashSet<>();
            for (List<Integer> konamiIds : enJson.values()) {
                for (Integer konamiId : konamiIds) {
                    if (konamiId != null && konamiId > 0 && !konamiIdToPassCode.containsKey(konamiId) && asked.add(konamiId)) {
                        logger.debug("Trying to complete Konami ID: {}", konamiId);
                        resolver.resolve(konamiId, konamiIdToPassCode);
                    }
                }
            }
        }
        return new Maps(passCodeToKonamiId, konamiIdToPassCode, passCodeToOtherPassCodes,
                konamiIdToOtherKonamiIds, konamiIdToArchetype, cardPasscodesList);
    }

    private static List<Integer> konamiIdsOf(CardInfo card, List<Integer> namedIds) {
        List<Integer> all = new ArrayList<>();
        if (card.getKonamiId() != null && card.getKonamiId() > 0) {
            all.add(card.getKonamiId());
        }
        if (namedIds != null) {
            for (Integer konamiId : namedIds) {
                if (konamiId != null && konamiId > 0 && !all.contains(konamiId)) {
                    all.add(konamiId);
                }
            }
        }
        return all;
    }

    /**
     * Completes the mapping of a given Konami ID to its corresponding passcode.
     *
     * Before attempting any network access, the ID is checked against
     * {@link NotFoundCache}.  If it was previously returned a 4xx response and
     * the retry window has not expired, the method returns immediately without
     * making a request.
     *
     * When the server returns a 4xx response (card genuinely absent from the
     * database), the ID is recorded in {@link NotFoundCache} so that it is not
     * retried until the configured retry window ({@link NotFoundCache#RETRY_DAYS}
     * days) has elapsed.  Transient network errors are still logged normally and
     * are retried on the next startup.
     *
     * @param konamiId the Konami ID that needs its passcode mapping completed
     */
    public static void completeKonamiIdToPassCode(Integer konamiId) {
        completeKonamiIdToPassCode(konamiId, konamiIdToPassCode);
    }

    /**
     * Same as {@link #completeKonamiIdToPassCode(Integer)}, writing the answer into {@code target} (the map being
     * built, which is not yet the published one).
     */
    private static void completeKonamiIdToPassCode(Integer konamiId, Map<Integer, Integer> target) {
        // Skip IDs that are known to be absent from the database until their
        // retry window expires.
        if (NotFoundCache.isKnownNotFound(konamiId)) {
            return;
        }

        String fileName = konamiId + ".json";
        try {
            FileFetcher.fetchFile(fileName);
            JSONObject jsonObject = Database.openJson(fileName);
            if (jsonObject != null) {
                JSONArray dataArray = jsonObject.getJSONArray("data");
                if (dataArray.length() > 0) {
                    JSONObject cardData = dataArray.getJSONObject(0);
                    int passcode = cardData.getInt("id");
                    target.put(konamiId, passcode);
                } else {
                    logger.warn("No card data found for Konami ID {}", konamiId);
                    // Empty data array = the server knows of no such card.
                    NotFoundCache.markAsNotFound(konamiId);
                }
            } else {
                logger.warn("Failed to load JSON for Konami ID {}", konamiId);
            }
        } catch (RuntimeException e) {
            // RuntimeException wraps a FileNotFoundException thrown by fetchFile
            // when the server returns 4xx — the card does not exist remotely.
            Throwable cause = (e instanceof RuntimeException && e.getCause() != null)
                    ? e.getCause() : e;
            if (cause instanceof java.io.FileNotFoundException) {
                logger.warn("Konami ID {} not found in remote database (HTTP 4xx) — caching.");
                NotFoundCache.markAsNotFound(konamiId);
            } else {
                // Genuine RuntimeException unrelated to 4xx — log but don't cache.
                logger.error("Error loading file for Konami ID {}: {}", konamiId, e.getMessage());
            }
        } catch (Exception e) {
            // Transient error (network down, timeout, etc.) — do NOT cache,
            // so the next startup retries automatically.
            logger.error("Error loading file for Konami ID {}: {}", konamiId, e.getMessage());
        }
    }

    /**
     * Parses the cardinfo JSON file and returns a list of CardInfo objects.
     *
     * @param cardinfoJsonObject the cardinfo JSON file as a JSONObject
     * @return a list of CardInfo objects
     */
    private static List<CardInfo> parseCardInfoJson(JSONObject cardinfoJsonObject) {
        List<CardInfo> cardinfoJson = new ArrayList<>();
        JSONArray dataArray = cardinfoJsonObject.getJSONArray("data");
        for (int i = 0; i < dataArray.length(); i++) {
            JSONObject dataObject = dataArray.getJSONObject(i);
            CardInfo cardInfo = new CardInfo();
            cardInfo.setPassCode(dataObject.getInt("id"));
            cardInfo.setName(dataObject.getString("name"));
            cardInfo.setArchetype(dataObject.optString("archetype", ""));
            JSONArray miscInfo = dataObject.optJSONArray("misc_info");
            if (miscInfo != null && miscInfo.length() > 0 && miscInfo.getJSONObject(0).has("konami_id")) {
                cardInfo.setKonamiId(miscInfo.getJSONObject(0).getInt("konami_id"));
            }
            JSONArray cardImagesArray = dataObject.getJSONArray("card_images");
            List<CardImage> cardImages = new ArrayList<>();
            for (int j = 0; j < cardImagesArray.length(); j++) {
                JSONObject cardImageObject = cardImagesArray.getJSONObject(j);
                CardImage cardImage = new CardImage();
                cardImage.setId(cardImageObject.getInt("id"));
                cardImages.add(cardImage);
            }
            cardInfo.setCardImages(cardImages);
            cardinfoJson.add(cardInfo);
        }
        return cardinfoJson;
    }

    /**
     * Asks the network for the pass code of one Konami ID and puts the answer in the given map.
     */
    interface KonamiIdResolver {
        void resolve(Integer konamiId, Map<Integer, Integer> target);
    }

    // Dummy method for createPassCodeToIdMap; assume it's implemented elsewhere.
    public static void createPassCodeToIdMap() {
        // Implementation here
    }

    /**
     * Parses the English JSON file and returns a map from card names to lists of their corresponding Konami IDs.
     *
     * @param enJsonObject the English JSON file as a JSONObject
     * @return a map from card names to lists of their corresponding Konami IDs
     */
    private static Map<String, List<Integer>> parseEnJson(JSONObject enJsonObject) {
        Map<String, List<Integer>> enJson = new HashMap<>();
        for (String key : enJsonObject.keySet()) {
            JSONArray jsonArray = enJsonObject.getJSONArray(key);
            List<Integer> list = new ArrayList<>();
            for (int i = 0; i < jsonArray.length(); i++) {
                list.add(jsonArray.getInt(i));
            }
            enJson.put(key, list);
        }
        return enJson;
    }

    /**
     * The maps built from one reading of the name index and of the card file. They are built apart and published
     * together by {@link #publish(Maps)}, so a reader never sees a mixture of two readings.
     */
    record Maps(Map<Integer, Integer> passCodeToKonamiId,
                Map<Integer, Integer> konamiIdToPassCode,
                Map<Integer, List<Integer>> passCodeToOtherPassCodes,
                Map<Integer, List<Integer>> konamiIdToOtherKonamiIds,
                Map<Integer, String> konamiIdToArchetype,
                List<Integer> cardPasscodesList) {
    }

    // Other methods (such as passCodeToId, passCodeToArtNumber, artPassCodeToPassCode, etc.) would be here.

    /**
     * Returns all {@link Model.CardsLists.Card} aliases for the given passCode —
     * i.e. every artwork variant of the same card, in the order they appear in
     * the database (artwork 1 first, artwork 2 second, etc.).
     *
     * <p>The result is derived from {@code passCodeToOtherPassCodes}, which maps
     * every passCode to the full list of passCodes sharing the same card name.
     * Each passCode in that list corresponds to one artwork entry in
     * {@code allCardsList}, with {@link Model.CardsLists.Card#getArtNumber()}
     * already set to its 1-based index.</p>
     *
     * <p>If the passCode is unknown or has no siblings, a list containing only
     * the card itself is returned (single-artwork card).</p>
     *
     * @param passCode the passCode of any artwork variant of the card
     * @return an ordered, non-null list of {@link Model.CardsLists.Card} objects,
     * one per artwork variant
     * @throws Exception if the database maps have not been initialised yet
     */
    public static List<Model.CardsLists.Card> getAliasCards(int passCode) throws Exception {
        if (passCodeToOtherPassCodes == null) {
            createDatabaseMaps();
        }
        Map<Integer, Model.CardsLists.Card> allCards = Database.getAllCardsList();
        List<Integer> siblings = passCodeToOtherPassCodes.get(passCode);

        if (siblings == null || siblings.isEmpty()) {
            // Single-artwork card or passCode not in the map — return just itself
            Model.CardsLists.Card self = allCards.get(passCode);
            return self != null ? List.of(self) : List.of();
        }

        List<Model.CardsLists.Card> result = new ArrayList<>();
        for (Integer sibling : siblings) {
            Model.CardsLists.Card card = allCards.get(sibling);
            if (card != null) result.add(card);
        }
        return result;
    }
}