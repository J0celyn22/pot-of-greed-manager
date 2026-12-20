package Model.Database;

import Model.Database.Source.*;
import Model.Database.Store.CardStore;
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
     * This method creates the following maps from the card file (read as a stream) and the English name index:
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
        CardInfoResult cardInfo = Database.readHeldCardInfo();

        if (enJsonObject == null || cardInfo == null) {
            throw new Exception("Database not found");
        }
        publish(buildMaps(englishNamesOf(enJsonObject), cardInfo));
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
     * Builds and publishes the maps from a card file that is already read, so that a caller that needs the cards too reads
     * the file once.
     */
    static void createDatabaseMaps(CardInfoResult cardInfo) throws Exception {
        JSONObject enJsonObject = Database.openJson("en.json");
        if (enJsonObject == null) {
            throw new Exception("Database not found");
        }
        publish(buildMaps(englishNamesOf(enJsonObject), cardInfo));
    }

    /**
     * Tells whether the maps have been built or set already.
     */
    static boolean mapsAreBuilt() {
        return passCodeToKonamiId != null && konamiIdToPassCode != null;
    }

    /**
     * Builds the maps from the English name index and the cards of the card file, without touching the published ones.
     * The print code table is read only when a card is still unjoined after the other joins and has a print code.
     */
    static Maps buildMaps(Map<String, List<Integer>> englishNames, CardInfoResult cardInfo) {
        return buildMaps(englishNames, cardInfo, CardDatabaseManager::completeKonamiIdToPassCode,
                CardDatabaseManager::konamiIdOfPrintCode);
    }

    /**
     * Test entry point without a print code table.
     */
    static Maps buildMaps(Map<String, List<Integer>> englishNames, CardInfoResult cardInfo, KonamiIdResolver resolver) {
        return buildMaps(englishNames, cardInfo, resolver, null);
    }

    /**
     * Joins each card to its Konami IDs ({@link CardIndexBuilder}): the {@code misc_info.konami_id} field first, then every
     * ID the English name index lists for the name (exact, then normalised), then the card's print codes. Only the IDs
     * that no card reaches are sent to {@code resolver}, once each, and only when the card file carries the field for at
     * least half of its cards (otherwise it was asked without {@code misc=yes} and every ID would look unreached). What
     * stays unjoined is reported in the log and in {@link Maps#report()}.
     */
    static Maps buildMaps(Map<String, List<Integer>> englishNames, CardInfoResult cardInfo, KonamiIdResolver resolver,
                          PrintCodeLookup printCodes) {
        return mapsFromBuild(cardInfo, CardIndexBuilder.build(cardInfo, englishNames, printCodes), resolver);
    }

    /**
     * The maps of a join that is already run, after the unreached Konami IDs are sent to {@code resolver} (see
     * {@link #buildMaps(Map, CardInfoResult, KonamiIdResolver, PrintCodeLookup)}).
     */
    static Maps mapsFromBuild(CardInfoResult cardInfo, BuildResult built, KonamiIdResolver resolver) {
        Maps joined = mapsFromJoin(cardInfo.cards(), konamiIdsByPasscode(built), built.report());
        int cardsWithKonamiId = 0;
        for (SourceCard card : cardInfo.cards()) {
            if (card.konamiId() != null) {
                cardsWithKonamiId++;
            }
        }
        Map<Integer, Integer> konamiIdToPassCode = joined.konamiIdToPassCode();

        logReport(built.report());
        if (cardsWithKonamiId * 2 < cardInfo.cards().size()) {
            logger.warn("The card file carries misc_info.konami_id for {} of {} cards: no Konami ID is requested from the network "
                    + "until it is downloaded again with misc=yes.", cardsWithKonamiId, cardInfo.cards().size());
        } else {
            for (Integer konamiId : built.report().unreachedKonamiIds()) {
                logger.debug("Trying to complete Konami ID: {}", konamiId);
                resolver.resolve(konamiId, konamiIdToPassCode);
            }
        }
        return new Maps(joined.passCodeToKonamiId(), konamiIdToPassCode, joined.passCodeToOtherPassCodes(),
                joined.konamiIdToOtherKonamiIds(), joined.konamiIdToArchetype(), joined.cardPasscodesList(), built.report());
    }

    /**
     * The maps of the cards that have Konami IDs, from the cards of the card file and the Konami IDs of each card (in claim
     * order). It is the part of {@link #buildMaps} that does not need the name index, so that the maps can also be built
     * from the stored index.
     *
     * @param konamiIdsByPasscode the Konami IDs of each card, by main pass code (a card without any is absent or empty)
     * @param report              the join report, or {@code null} when the join was not run (the maps come from the store)
     */
    static Maps mapsFromJoin(List<SourceCard> cards, Map<String, List<Integer>> konamiIdsByPasscode, BuildReport report) {
        Map<Integer, Integer> passCodeToKonamiId = new HashMap<>();
        Map<Integer, Integer> konamiIdToPassCode = new HashMap<>();
        Map<Integer, List<Integer>> passCodeToOtherPassCodes = new HashMap<>();
        Map<Integer, List<Integer>> konamiIdToOtherKonamiIds = new HashMap<>();
        Map<Integer, String> konamiIdToArchetype = new HashMap<>();
        List<Integer> cardPasscodesList = new ArrayList<>();
        Set<String> mapped = new HashSet<>();

        for (SourceCard card : cards) {
            Integer passCode = toInteger(card.passcode());
            if (passCode == null) {
                logger.warn("Card {} skipped: its pass code is not a number", card.passcode());
                continue;
            }
            cardPasscodesList.add(passCode);
            List<Integer> allKonamiIds = konamiIdsByPasscode.get(card.passcode());
            if (allKonamiIds == null || allKonamiIds.isEmpty() || !mapped.add(card.passcode())) {
                continue;
            }
            List<Integer> cardImageIds = new ArrayList<>();
            for (String imageId : card.imageIds()) {
                Integer imageNumber = toInteger(imageId);
                if (imageNumber != null) {
                    cardImageIds.add(imageNumber);
                    passCodeToKonamiId.putIfAbsent(imageNumber, allKonamiIds.get(0));
                }
            }
            int representativePassCode = cardImageIds.isEmpty() ? passCode : cardImageIds.get(0);
            String archetype = card.facts().getOrDefault("archetype", "");
            for (Integer konamiId : allKonamiIds) {
                konamiIdToOtherKonamiIds.put(konamiId, allKonamiIds);
                konamiIdToArchetype.put(konamiId, archetype);
                konamiIdToPassCode.putIfAbsent(konamiId, representativePassCode);
            }
            for (Integer cardImageId : cardImageIds) {
                passCodeToOtherPassCodes.put(cardImageId, cardImageIds);
            }
        }
        return new Maps(passCodeToKonamiId, konamiIdToPassCode, passCodeToOtherPassCodes,
                konamiIdToOtherKonamiIds, konamiIdToArchetype, cardPasscodesList, report);
    }

    static Map<String, List<Integer>> konamiIdsByPasscode(BuildResult built) {
        Map<String, List<Integer>> result = new HashMap<>();
        for (BuiltCard builtCard : built.cards()) {
            result.put(builtCard.passcode(), builtCard.konamiIds());
        }
        return result;
    }

    private static Integer toInteger(String text) {
        try {
            return Integer.valueOf(text);
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    /**
     * Writes what the join found: the counts of every kind of join, the cards that stayed unjoined (they keep their English
     * name), the conflicts and the disagreements. Called once for each build.
     */
    private static void logReport(BuildReport report) {
        logger.info("Card join: {} cards, {} by konami_id, {} by exact name, {} by normalised name, {} by print code, "
                        + "{} unjoined, {} Konami IDs reached by no card, {} placeholder IDs ignored.",
                report.cardCount(), report.fieldJoins(), report.exactJoins(), report.normalizedJoins(),
                report.printCodeJoins(), report.unjoinedPasscodes().size(), report.unreachedKonamiIds().size(),
                report.placeholderKonamiIds());
        if (!report.unjoinedPasscodes().isEmpty()) {
            logger.info("Unjoined cards (no Konami ID, English name only): {}", String.join(", ", report.unjoinedPasscodes()));
        }
        for (String detail : report.conflictDetails()) {
            logger.info("Konami ID conflict: {}", detail);
        }
        for (String disagreement : report.fieldNameDisagreements()) {
            logger.info("Konami ID field and name index disagree: {}", disagreement);
        }
        for (String skippedCard : report.skippedSourceCards()) {
            logger.warn("Card file: {}", skippedCard);
        }
    }

    /**
     * The Konami ID of a print code according to the print code table, which is read on the first call.
     */
    static Integer konamiIdOfPrintCode(String printCode) {
        try {
            String konamiId = PrintCodeToKonamiId.getPrintCodeToKonamiId().get(printCode);
            return konamiId == null ? null : toInteger(konamiId);
        } catch (Exception exception) {
            logger.warn("The print code table is not available: {}", exception.getMessage());
            return null;
        }
    }

    /**
     * Completes the mapping of a given Konami ID to its corresponding passcode, for a Konami ID that no card reaches.
     *
     * <p>The answer of an earlier request is read from the card store ({@code konami_answer}); otherwise, before any
     * network access, the ID is checked against {@link NotFoundCache}. A request that gets an empty answer or a 4xx
     * response is recorded there and is not repeated while the ygoprodeck {@code database_version} stays the same; a
     * transient network error is not recorded, so the next start asks again. A card that is answered is kept in the
     * store.</p>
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
    static void completeKonamiIdToPassCode(Integer konamiId, Map<Integer, Integer> target) {
        CardStore store = CardStores.shared();
        String storedPasscode = store.konamiAnswers().get(konamiId);
        if (storedPasscode != null) {
            target.put(konamiId, Integer.valueOf(storedPasscode));
            return;
        }
        // Skip IDs that are known to be absent from the database for the current database version.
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
                    store.putKonamiAnswer(konamiId, String.valueOf(passcode));
                    deleteAnswerFile(fileName);
                } else {
                    logger.warn("No card data found for Konami ID {}", konamiId);
                    // Empty data array = the server knows of no such card.
                    NotFoundCache.markAsNotFound(konamiId);
                    deleteAnswerFile(fileName);
                }
            } else {
                logger.warn("Failed to load JSON for Konami ID {}", konamiId);
            }
        } catch (RuntimeException e) {
            // RuntimeException wraps a FileNotFoundException thrown by fetchFile
            // when the server returns 4xx — the card does not exist remotely.
            Throwable cause = e.getCause() != null ? e.getCause() : e;
            if (cause instanceof java.io.FileNotFoundException) {
                logger.warn("Konami ID {} not found in remote database (HTTP 4xx) — caching.", konamiId);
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
     * Removes the small answer file of a Konami ID once its answer is in the card store: the store is what is read.
     */
    private static void deleteAnswerFile(String fileName) {
        String[] addresses = DataBaseUpdate.getAddresses(fileName);
        if (addresses.length == 0) {
            return;
        }
        try {
            java.nio.file.Files.deleteIfExists(java.nio.file.Paths.get(addresses[0]));
        } catch (java.io.IOException exception) {
            logger.debug("Could not delete the answer file {}: {}", addresses[0], exception.getMessage());
        }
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
    static Map<String, List<Integer>> englishNamesOf(JSONObject enJsonObject) {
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
                List<Integer> cardPasscodesList,
                BuildReport report) {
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