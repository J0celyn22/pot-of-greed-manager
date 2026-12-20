package Model.Database;

import Model.CardsLists.Card;
import Model.CardsLists.CardRarity;
import Model.Database.Source.CardInfoReader;
import Model.Database.Source.CardInfoResult;
import Model.Database.Source.JsonFormatException;
import Model.Database.Source.SourceCard;
import org.json.JSONArray;
import org.json.JSONObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.Reader;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static Model.Database.CardDatabaseManager.getKonamiIdToPassCode;
import static Model.Database.CardDatabaseManager.getPassCodeToKonamiId;
import static Model.Database.FileFetcher.fetchFile;
import static Model.Database.KonamiIdToNames.*;
import static Model.Database.PrintCodeToKonamiId.getPrintCodeToKonamiId;

// The Database class currently acts as a static service locator for all card data.
// A DAO (Data Access Object) pattern would decouple the data-access layer from callers
// and make it easier to swap storage backends, but requires a larger refactor.
public class Database {
    private static final Logger logger = LoggerFactory.getLogger(Database.class);
    private static final String CARD_FILE_NAME = StreamedCardFiles.CARD_FILE;
    private static final Map<String, JSONObject> jsonContentMap = new HashMap<>();
    private static final List<String> setsList = new ArrayList<>();
    private static final List<Runnable> refreshListeners = new java.util.concurrent.CopyOnWriteArrayList<>();
    private static volatile Map<Integer, Card> allCardsList = new HashMap<>();
    private static volatile Map<String, Card> allPrintedCardsList = new HashMap<>();

    // Static block to initialize the Map
    static {
        populateJsonContentMap();
    }

    /**
     * Opens the specified JSON file from the local cache.
     * If the file does not exist, it will attempt to fetch it.
     * If an error occurs, the error is logged and null is returned.
     *
     * @param element the filename or key for the JSON file
     * @return the parsed JSONObject, or null if not found or readable
     */
    public static JSONObject openJson(String element) {
        // Attempt to fetch/update the file. A single remote source being unreachable or
        // rejecting the request (e.g. a 4xx on first-ever fetch, see FileFetcher.fetchFile)
        // must not crash startup: this method runs inside Database's static initializer for
        // every entry in addresses.json, and an uncaught exception here would permanently
        // poison the Database class for the rest of the JVM's life (JLS: a failed static
        // initializer makes every later use throw NoClassDefFoundError, even once the
        // transient network condition would otherwise have resolved on retry).
        try {
            FileFetcher.fetchFile(element);
        } catch (RuntimeException e) {
            logger.warn("Could not fetch '{}': {} -- continuing with whatever local copy (if any) is available.",
                    element, e.getMessage());
        }
        String[] addresses = DataBaseUpdate.getAddresses(element);
        if (addresses.length > 0) {
            String localPath = addresses[0];
            try {
                byte[] encoded = Files.readAllBytes(Paths.get(localPath));
                String content = new String(encoded, StandardCharsets.UTF_8);
                if (content.startsWith("[")) {
                    JSONArray jsonArray = new JSONArray(content);
                    JSONObject jsonObject = new JSONObject();
                    jsonObject.put("array", jsonArray);
                    return jsonObject;
                } else {
                    return new JSONObject(content);
                }
            } catch (IOException e) {
                logger.warn("Error reading file {}: {}", localPath, e.getMessage());
                return null;
            } catch (org.json.JSONException e) {
                // The local cache file exists but its content isn't valid JSON -- almost
                // always a corrupted download (a partial/garbage response written over a
                // previously-good file by a fetch that wasn't validated before saving).
                // This must never be allowed to propagate: Database's static initializer
                // calls openJson for every entry in addresses.json, so an uncaught
                // exception here crashes the entire application at startup, every single
                // time, until someone manually deletes or fixes the file by hand. Mark it
                // stale so the next fetchFile() call retries instead of reusing the
                // broken content, and degrade to "not available" for this element, same
                // as the IOException case above.
                logger.warn("Corrupted local file for '{}' ({}): {} -- marking stale for re-fetch.",
                        element, localPath, e.getMessage());
                FileFetcher.addInvalidatedPath(localPath);
                return null;
            }
        }
        return null;
    }

    /**
     * Fetches a file specified by the given element from the remote location if it does not exist locally, then opens the local copy and returns its content as a list of strings.
     * The content is expected to be a JSON array of strings, and the list returned is a list of these strings, without any enclosing "[", "]", or "\" characters.
     * If an error occurs while reading the file, null is returned.
     *
     * @param element the element to search for in the addresses.json file, which can be a file name or a key
     * @return the content of the file as a list of strings, or null if an error occurs
     */
    public static List<String> openSets(String element) {
        // See the comment in openJson: this runs inside Database's static initializer too,
        // so a single unreachable/rejected remote source must not crash it.
        try {
            fetchFile(element);
        } catch (RuntimeException e) {
            logger.warn("Could not fetch '{}': {} -- continuing with whatever local copy (if any) is available.",
                    element, e.getMessage());
        }
        String[] addresses = DataBaseUpdate.getAddresses(element);
        if (addresses.length > 0) {
            String localPath = addresses[0];
            try (Stream<String> lines = Files.lines(Paths.get(localPath))) {
                String content = lines.collect(Collectors.joining());
                // Remove brackets and quotes, then split by comma
                String[] setCodesArray = content.replace("[", "").replace("]", "").replace("\"", "").split(",");
                // Trim whitespace from each set code and remove duplicates
                Set<String> setCodesSet = Arrays.stream(setCodesArray)
                        .map(String::trim)
                        .collect(Collectors.toSet());
                return new ArrayList<>(setCodesSet);
            } catch (IOException e) {
                e.printStackTrace();
            }
        }
        return null;
    }


    /**
     * Populates the jsonContentMap from the JSON object in the addresses.json file.
     * This method is called at the start of the program to initialize the map.
     * If an error occurs while reading the file, it is printed to the console.
     */
    public static void populateJsonContentMap() {
        try {
            //String content = new String(Files.readAllBytes(Paths.get("./src/main/java/Model/Database/addresses.json")));
            byte[] encoded;
            // Two-path resolution: the dev-time path works when running from source;
            // the fallback handles the packaged JAR layout where resources are at the root.
            try {
                encoded = Files.readAllBytes(Paths.get(Paths.get("./src/main/java/Model/Database/addresses.json").toUri()));
            } catch (Exception e) {
                encoded = Files.readAllBytes(Paths.get(Paths.get("resources/addresses.json").toUri()));
            }
            String content = new String(encoded, StandardCharsets.UTF_8);
            JSONObject json = new JSONObject(content);
            populateMapFromJson(json, "");
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    /**
     * Populates the jsonContentMap and setsList from a given JSON object.
     * This method is called recursively to traverse the JSON object.
     * If a JSON object is encountered, the method is called recursively with the JSON object and the path + key + "/".
     * If a string is encountered and it does not contain "<" or ">", it is added to the jsonContentMap or setsList depending on whether the element ends with ".json" or ".txt".
     * The jsonContentMap contains the JSON objects with the key being the element without the part before "/" and the "/".
     * The setsList contains the strings from the JSON array with the key being the element without the part before "/" and the "/".
     * If an error occurs while reading the file, it is not printed to the console.
     *
     * @param json the JSON object to populate the jsonContentMap and setsList from
     * @param path the current path to append to
     */
    private static void populateMapFromJson(JSONObject json, String path) {
        for (String key : json.keySet()) {
            Object value = json.get(key);
            if (value instanceof JSONObject) {
                populateMapFromJson((JSONObject) value, path + key + "/");
            } else if (!key.contains("<") && !key.contains(">")) {
                String element = path + key;
                // Remove the part of the string before "/" and the "/" if there is one or more
                String modifiedElement = element.contains("/") ? element.substring(element.lastIndexOf("/") + 1) : element;
                if (StreamedCardFiles.isStreamed(modifiedElement)) {
                    if (modifiedElement.equals(CARD_FILE_NAME)) {
                        fetchHeldCardFile();
                    }
                } else if (modifiedElement.endsWith(".json")) {
                    JSONObject jsonContent = openJson(modifiedElement);
                    if (jsonContent != null) {
                        jsonContentMap.put(modifiedElement, jsonContent);
                    }
                } else if (modifiedElement.endsWith(".txt")) {
                    List<String> setsContent = openSets(modifiedElement);
                    if (setsContent != null) {
                        setsList.addAll(setsContent);
                    }
                }
            }
        }
    }

    /**
     * Populates the allCardsList map with all the cards from the cardinfo.json file.
     *
     * <p>This method reads the cardinfo.json file and creates a Card object for each card in the JSON array.
     * The method then populates the allCardsList map with the Card objects.
     * </p>
     *
     * <p>The Card objects are created with the following attributes:
     * <ul>
     * <li>passCode: the id of the card</li>
     * <li>konamiId: the Konami ID of the card</li>
     * <li>name_EN: the English name of the card</li>
     * <li>name_FR: the French name of the card</li>
     * <li>name_JA: the Japanese name of the card</li>
     * <li>imagePath: the path to the image of the card</li>
     * <li>archetypes: the archetypes of the card</li>
     * <li>cardType: the type of the card (Monster, Spell, Trap)</li>
     * <li>monsterType: the type of the Monster card (e.g. Normal, Effect, Ritual)</li>
     * <li>level: the level of the Monster card</li>
     * <li>rank: the rank of the Monster card</li>
     * <li>attribute: the attribute of the Monster card (e.g. LIGHT, DARK)</li>
     * <li>linkVal: the link value of the Monster card</li>
     * <li>linkMarker: the link markers of the Monster card</li>
     * <li>scale: the scale of the Monster card</li>
     * <li>price: the price of the card</li>
     * </ul>
     * </p>
     */
    private static void createAllCardsList() {
        CardInfoResult cardInfo = readHeldCardInfo();
        if (cardInfo == null) {
            logger.warn("Error during the creation of allCardsList: the card file is not available");
            return;
        }
        try {
            if (!CardDatabaseManager.mapsAreBuilt()) {
                CardDatabaseManager.createDatabaseMaps(cardInfo);
            }
            allCardsList = buildAllCardsList(cardInfo, getPassCodeToKonamiId());
        } catch (Exception e) {
            logger.warn("Error during the creation of allCardsList: {}", e.getMessage());
        }
    }

    /**
     * Downloads the card file when it is absent or stale, as {@link #openJson} does for the other files.
     */
    private static void fetchHeldCardFile() {
        try {
            FileFetcher.fetchFile(CARD_FILE_NAME);
        } catch (RuntimeException e) {
            logger.warn("Could not fetch '{}': {} -- continuing with whatever local copy (if any) is available.",
                    CARD_FILE_NAME, e.getMessage());
        }
    }

    /**
     * Reads the held card file as a stream, downloading it first when it is absent or stale. A file that is not valid
     * JSON is marked stale so that the next call downloads it again.
     *
     * @return the cards of the file, or {@code null} when it is not available or not readable
     */
    static CardInfoResult readHeldCardInfo() {
        fetchHeldCardFile();
        String[] addresses = DataBaseUpdate.getAddresses(CARD_FILE_NAME);
        if (addresses.length == 0) {
            return null;
        }
        String localPath = addresses[0];
        try (Reader reader = Files.newBufferedReader(Paths.get(localPath), StandardCharsets.UTF_8)) {
            return CardInfoReader.read(reader, true);
        } catch (JsonFormatException e) {
            logger.warn("Corrupted local file for '{}' ({}): {} -- marking stale for re-fetch.",
                    CARD_FILE_NAME, localPath, e.getMessage());
            FileFetcher.addInvalidatedPath(localPath);
            return null;
        } catch (IOException e) {
            logger.warn("Error reading file {}: {}", localPath, e.getMessage());
            return null;
        }
    }

    /**
     * Builds one {@link Card} per image id from the cards of a card file, without touching the published list.
     *
     * @param cardInfo           the cards of the card file; {@code null} gives an empty map
     * @param passCodeToKonamiId the image id to Konami ID map to use (the one built from the same card file)
     * @return the cards keyed by image id
     */
    static Map<Integer, Card> buildAllCardsList(CardInfoResult cardInfo, Map<Integer, Integer> passCodeToKonamiId) {
        Map<Integer, Card> result = new HashMap<>();
        if (cardInfo == null) {
            return result;
        }
        for (SourceCard sourceCard : cardInfo.cards()) {
            List<CardRarity> availableRarities = availableRaritiesOf(sourceCard);
            for (int imagePosition = 0; imagePosition < sourceCard.imageIds().size(); imagePosition++) {
                try {
                    Integer imageId = Integer.valueOf(sourceCard.imageIds().get(imagePosition));
                    Card card = buildCard(sourceCard, imagePosition, imageId, availableRarities, passCodeToKonamiId);
                    result.put(imageId, card);
                } catch (Exception e) {
                    logger.warn("Error during the creation of allCardsList: {}", e.getMessage());
                }
            }
        }
        logger.debug("allCardsList created");
        return result;
    }

    /**
     * The rarities a card exists in, parsed once for all its artworks.
     */
    static List<CardRarity> availableRaritiesOf(SourceCard sourceCard) {
        List<CardRarity> availableRarities = new ArrayList<>();
        for (String rarityCode : sourceCard.rarityCodes()) {
            CardRarity rarity = CardRarity.fromCode(rarityCode);
            if (rarity != null && !availableRarities.contains(rarity)) {
                availableRarities.add(rarity);
            }
        }
        return availableRarities;
    }

    private static Card buildCard(SourceCard sourceCard, int imagePosition, Integer imageId,
                                  List<CardRarity> availableRarities, Map<Integer, Integer> passCodeToKonamiId) {
        Card card = new Card();
        card.setImagePath(String.valueOf(imageId));
        setNames(card, sourceCard, imageId, passCodeToKonamiId);

        String imageUrl = sourceCard.imageUrls().get(imagePosition);
        if (!imageUrl.isEmpty()) {
            fetchFile(imageId + ".jpg", imageUrl);
        }
        applyFacts(card, sourceCard, imagePosition, availableRarities);
        return card;
    }

    /**
     * Sets on the card everything that comes from the facts of the card file: pass code, description, artwork number,
     * rarities, archetype, type, the monster facts, the Cardmarket price and the type line.
     *
     * @throws IllegalStateException when the card has no {@code type}
     */
    static void applyFacts(Card card, SourceCard sourceCard, int imagePosition, List<CardRarity> availableRarities) {
        Map<String, String> facts = sourceCard.facts();
        card.setPassCode(sourceCard.passcode());
        card.setDescription(facts.getOrDefault("desc", ""));
        card.setArtNumber(String.valueOf(imagePosition + 1));
        if (!availableRarities.isEmpty()) {
            card.setAvailableRarities(new ArrayList<>(availableRarities));
        }
        if (facts.containsKey("archetype")) {
            card.setArchetypes(new ArrayList<>(List.of(facts.get("archetype"))));
        }
        String type = facts.get("type");
        if (type == null) {
            throw new IllegalStateException("card " + sourceCard.passcode() + " has no type");
        }
        card.setCardType(type);
        if (type.contains("Monster")) {
            setMonsterFacts(card, facts);
        }
        if (facts.containsKey("price_cardmarket")) {
            card.setPrice(facts.get("price_cardmarket"));
        }
        if (facts.containsKey("typeline")) {
            card.setCardProperties(splitFact(facts.get("typeline")));
        } else if (facts.containsKey("race")) {
            List<String> typeline = new ArrayList<>();
            typeline.add(facts.get("race"));
            card.setCardProperties(typeline);
        }
    }

    private static void setNames(Card card, SourceCard sourceCard, Integer imageId, Map<Integer, Integer> passCodeToKonamiId) {
        String cardId = String.valueOf(passCodeToKonamiId.get(imageId));
        if (!cardId.equals("null")) {
            card.setKonamiId(cardId);
            Integer cardIdInt = Integer.valueOf(cardId);
            if (getKonamiIdToEnNames().get(cardIdInt) != null) {
                card.setName_EN(getKonamiIdToEnNames().get(cardIdInt));
            }
            if (getKonamiIdToFrNames().get(cardIdInt) != null) {
                card.setName_FR(getKonamiIdToFrNames().get(cardIdInt));
            }
            if (getKonamiIdToJaNames().get(cardIdInt) != null) {
                card.setName_JA(getKonamiIdToJaNames().get(cardIdInt));
            }
            if (getKonamiIdToEsNames().get(cardIdInt) != null) {
                card.setName_ES(getKonamiIdToEsNames().get(cardIdInt));
            }
            if (getKonamiIdToDeNames().get(cardIdInt) != null) {
                card.setName_DE(getKonamiIdToDeNames().get(cardIdInt));
            }
            if (getKonamiIdToItNames().get(cardIdInt) != null) {
                card.setName_IT(getKonamiIdToItNames().get(cardIdInt));
            }
            if (getKonamiIdToPtNames().get(cardIdInt) != null) {
                card.setName_PT(getKonamiIdToPtNames().get(cardIdInt));
            }
            if (getKonamiIdToKrNames().get(cardIdInt) != null) {
                card.setName_KR(getKonamiIdToKrNames().get(cardIdInt));
            }
            return;
        }
        String name = sourceCard.name();
        card.setName_EN(name);
        String englishCardId = String.valueOf(getEnNamesToKonamiId().get(name));
        if (!englishCardId.equals("null")) {
            card.setKonamiId(englishCardId);
        }
    }

    private static void setMonsterFacts(Card card, Map<String, String> facts) {
        card.setMonsterType(facts.getOrDefault("race", ""));
        card.setAtk(integerFact(facts, "atk"));
        card.setDef(integerFact(facts, "def"));
        card.setLevel(integerFact(facts, "level"));
        card.setRank(integerFact(facts, "rank"));
        card.setAttribute(facts.getOrDefault("attribute", ""));
        card.setLinkVal(integerFact(facts, "linkval"));
        if (facts.containsKey("linkmarkers")) {
            card.setLinkMarker(splitFact(facts.get("linkmarkers")));
        }
        card.setScale(integerFact(facts, "scale"));
    }

    /**
     * A numeric fact, or 0 when it is absent or not a number (a question mark on a card).
     */
    private static int integerFact(Map<String, String> facts, String key) {
        String text = facts.get(key);
        if (text == null) {
            return 0;
        }
        try {
            return Integer.parseInt(text.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /**
     * The parts of a fact that was an array (joined by a bar when the card file was read).
     */
    private static List<String> splitFact(String text) {
        List<String> parts = new ArrayList<>();
        if (text.isEmpty()) {
            return parts;
        }
        for (String part : text.split("\\|")) {
            parts.add(part);
        }
        return parts;
    }

    private static void createAllPrintedCardsList() throws URISyntaxException {
        Map<String, Card> built = new HashMap<>();
        HashMap<String, String> printCodeToKonamiId = getPrintCodeToKonamiId();
        Map<Integer, Card> allCards = getAllCardsList();

        // Iterate through the print codes
        for (String printCode : printCodeToKonamiId.keySet()) {
            Integer konamiId = Integer.valueOf(printCodeToKonamiId.get(printCode));
            Integer passCode = null;
            try {
                passCode = getKonamiIdToPassCode().get(konamiId);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
            Card originalCard = allCards.get(passCode);

            if (originalCard != null) {
                try {
                    // Create a deep copy of the card
                    Card cardCopy = new Card(originalCard.getPassCode());
                    cardCopy.setPrintCode(printCode);
                    built.put(printCode, cardCopy);
                } catch (Exception e) {
                    System.err.println("Error creating card copy for print code " + printCode + ": " + e.getMessage());
                }
            }
        }
        allPrintedCardsList = built;
    }

    /**
     * Retrieves the list of all cards in the database.
     *
     * <p>If the list is empty, it will be created first. After creation the
     * {@code jsonContentMap} is cleared because it is no longer needed: all
     * data has been extracted into the typed maps held by
     * {@link CardDatabaseManager} and {@link KonamiIdToNames}. Clearing it
     * frees several hundred MB of heap that would otherwise be retained for
     * the lifetime of the JVM.</p>
     *
     * @return the map of all cards in the database, keyed by passCode
     */
    public static Map<Integer, Card> getAllCardsList() {
        if (allCardsList.isEmpty()) {
            createAllCardsList();
            jsonContentMap.clear();
        }
        return allCardsList;
    }

    /**
     * Registers an action to run, on the thread that publishes it, each time a new card file has been put in use
     * by {@link #prepareRefresh(JSONObject)}.
     */
    public static void addRefreshListener(Runnable listener) {
        refreshListeners.add(listener);
    }

    /**
     * Builds, without publishing it, the whole in-memory state for a new card file: the maps of
     * {@link CardDatabaseManager} and the card list. A file that gives no card, or far fewer cards than the
     * current one (less than half), is refused with an exception.
     *
     * @param cardInfo the cards of the new card file, read completely
     * @return the action that publishes the new state in one step and then tells the refresh listeners
     * @throws Exception if the state cannot be built or the file is refused
     */
    public static Runnable prepareRefresh(CardInfoResult cardInfo) throws Exception {
        JSONObject enJson = openJson("en.json");
        if (enJson == null) {
            throw new IllegalStateException("The English name index is not available");
        }
        CardDatabaseManager.Maps maps = CardDatabaseManager.buildMaps(CardDatabaseManager.englishNamesOf(enJson), cardInfo);
        Map<Integer, Card> cards = buildAllCardsList(cardInfo, maps.passCodeToKonamiId());
        int current = allCardsList.size();
        if (cards.isEmpty() || (current > 0 && cards.size() < current / 2)) {
            throw new IllegalStateException("The new card file gives " + cards.size()
                    + " card(s) against " + current + " in use");
        }
        return () -> {
            CardDatabaseManager.publish(maps);
            allCardsList = cards;
            allPrintedCardsList = new HashMap<>();
            for (Runnable listener : refreshListeners) {
                try {
                    listener.run();
                } catch (RuntimeException exception) {
                    logger.warn("A refresh listener failed", exception);
                }
            }
        };
    }

    public static Map<String, Card> getAllPrintedCardsList() throws URISyntaxException {
        if (allPrintedCardsList.isEmpty()) {
            createAllPrintedCardsList();
        }
        return allPrintedCardsList;
    }

    public static Map<String, JSONObject> getJsonContentMap() {
        return jsonContentMap;
    }
}