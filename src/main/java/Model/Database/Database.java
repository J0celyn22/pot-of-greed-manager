package Model.Database;

import Model.CardsLists.Card;
import Model.CardsLists.CardRarity;
import org.json.JSONArray;
import org.json.JSONObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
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
                if (modifiedElement.endsWith(".json")) {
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
        JSONObject jsonObject = Database.jsonContentMap.get("cardinfo.json");
        try {
            allCardsList = buildAllCardsList(jsonObject, getPassCodeToKonamiId());
        } catch (Exception e) {
            logger.warn("Error during the creation of allCardsList: {}", e.getMessage());
        }
    }

    /**
     * Builds one {@link Card} per image id from a parsed card file, without touching the published list.
     *
     * @param jsonObject         the parsed card file; {@code null} gives an empty map
     * @param passCodeToKonamiId the image id to Konami ID map to use (the one built from the same card file)
     * @return the cards keyed by image id
     */
    static Map<Integer, Card> buildAllCardsList(JSONObject jsonObject, Map<Integer, Integer> passCodeToKonamiId) {
        Map<Integer, Card> result = new HashMap<>();
        try {
            if (jsonObject != null) {
                JSONArray dataArray = jsonObject.getJSONArray("data");
                for (int i = 0; i < dataArray.length(); i++) {
                    JSONObject dataObject = dataArray.getJSONObject(i);

                    // ── Parse available rarities once per card entry (shared by all artworks) ──
                    List<CardRarity> availableRarities = new ArrayList<>();
                    if (dataObject.has("card_sets")) {
                        JSONArray cardSetsArray = dataObject.getJSONArray("card_sets");
                        for (int s = 0; s < cardSetsArray.length(); s++) {
                            JSONObject setObj = cardSetsArray.getJSONObject(s);
                            String rarityCode = setObj.optString("set_rarity_code", "");
                            CardRarity rarity = CardRarity.fromCode(rarityCode);
                            if (rarity != null && !availableRarities.contains(rarity)) {
                                availableRarities.add(rarity);
                            }
                        }
                    }

                    for (int j = 0; j < dataObject.getJSONArray("card_images").length(); j++) {
                        try {
                            Card card = new Card();
                            card.setPassCode(String.valueOf(dataObject.getInt("id")));
                            card.setDescription(dataObject.optString("desc", ""));
                            card.setImagePath(String.valueOf(dataObject.getJSONArray("card_images").getJSONObject(j).getInt("id")));

                            Integer imageId = dataObject.getJSONArray("card_images").getJSONObject(j).getInt("id");
                            String cardId = String.valueOf(passCodeToKonamiId.get(imageId));
                            if (cardId != null && !cardId.equals("null")) {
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
                            } else {
                                String name = dataObject.optString("name", null);
                                if (name != null) {
                                    card.setName_EN(name);
                                    String enCardId = String.valueOf(getEnNamesToKonamiId().get(name));
                                    if (enCardId != null && !enCardId.equals("null")) {
                                        card.setKonamiId(enCardId);
                                    }
                                }
                            }

                            fetchFile(imageId + ".jpg", dataObject.getJSONArray("card_images").getJSONObject(j).getString("image_url"));
                            card.setArtNumber(String.valueOf(j + 1));
                            if (!availableRarities.isEmpty())
                                card.setAvailableRarities(new ArrayList<>(availableRarities));
                            if (dataObject.has("archetype")) {
                                card.setArchetypes(new ArrayList<>(List.of(dataObject.getString("archetype"))));
                            }
                            card.setCardType(dataObject.getString("type"));

                            // Set additional attributes for Monster cards
                            if (dataObject.getString("type").contains("Monster")) {
                                card.setMonsterType(dataObject.optString("race", ""));
                                card.setAtk(dataObject.optInt("atk", 0));
                                card.setDef(dataObject.optInt("def", 0));
                                card.setLevel(dataObject.optInt("level", 0));
                                card.setRank(dataObject.optInt("rank", 0));
                                card.setAttribute(dataObject.optString("attribute", ""));
                                card.setLinkVal(dataObject.optInt("linkval", 0));
                                if (dataObject.has("linkmarkers")) {
                                    JSONArray linkMarkersArray = dataObject.getJSONArray("linkmarkers");
                                    List<String> linkMarkers = new ArrayList<>();
                                    for (int k = 0; k < linkMarkersArray.length(); k++) {
                                        linkMarkers.add(linkMarkersArray.getString(k));
                                    }
                                    card.setLinkMarker(linkMarkers);
                                }
                                card.setScale(dataObject.optInt("scale", 0));
                            }

                            // Set the price of the card
                            if (dataObject.has("card_prices")) {
                                JSONArray cardPricesArray = dataObject.getJSONArray("card_prices");
                                if (!cardPricesArray.isEmpty()) {
                                    JSONObject cardPriceObject = cardPricesArray.getJSONObject(0);
                                    card.setPrice(cardPriceObject.optString("cardmarket_price", "0.0"));
                                }
                            }

                            // Add properties using typeline
                            if (dataObject.has("typeline")) {
                                JSONArray typelineArray = dataObject.getJSONArray("typeline");
                                List<String> typeline = new ArrayList<>();
                                for (int k = 0; k < typelineArray.length(); k++) {
                                    typeline.add(typelineArray.getString(k));
                                }
                                card.setCardProperties(typeline);
                            } else if (dataObject.has("race")) {
                                String race = dataObject.getString("race");
                                List<String> typeline = new ArrayList<>();
                                typeline.add(race);
                                card.setCardProperties(typeline);
                            }

                            result.put(imageId, card);
                        } catch (Exception e) {
                            logger.warn("Error during the creation of allCardsList: {}", e.getMessage());
                        }
                    }
                }
                logger.debug("allCardsList created");
            }
        } catch (Exception e) {
            logger.warn("Error during the creation of allCardsList: {}", e.getMessage());
        }
        return result;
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
     * @param cardInfo the fully parsed new card file
     * @return the action that publishes the new state in one step and then tells the refresh listeners
     * @throws Exception if the state cannot be built or the file is refused
     */
    public static Runnable prepareRefresh(JSONObject cardInfo) throws Exception {
        JSONObject enJson = openJson("en.json");
        if (enJson == null) {
            throw new IllegalStateException("The English name index is not available");
        }
        CardDatabaseManager.Maps maps = CardDatabaseManager.buildMaps(enJson, cardInfo);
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