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
import java.util.function.BiConsumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static Model.Database.CardDatabaseManager.getKonamiIdToPassCode;
import static Model.Database.CardDatabaseManager.getPassCodeToKonamiId;
import static Model.Database.FileFetcher.fetchFile;
import static Model.Database.KonamiIdToNames.getEnNamesToKonamiId;
import static Model.Database.KonamiIdToNames.getNames;
import static Model.Database.PrintCodeToKonamiId.getPrintCodeToKonamiId;

// The Database class currently acts as a static service locator for all card data.
// A DAO (Data Access Object) pattern would decouple the data-access layer from callers
// and make it easier to swap storage backends, but requires a larger refactor.
public class Database {
    private static final Logger logger = LoggerFactory.getLogger(Database.class);
    private static final String CARD_FILE_NAME = StreamedCardFiles.CARD_FILE;
    private static final List<Runnable> refreshListeners = new java.util.concurrent.CopyOnWriteArrayList<>();
    private static volatile Map<Integer, Card> allCardsList = new HashMap<>();
    private static volatile Map<String, Card> allPrintedCardsList = new HashMap<>();

    /**
     * The setter of the card name of each language of the name indexes.
     */
    private static final Map<String, BiConsumer<Card, String>> NAME_SETTERS = Map.of(
            "en", Card::setName_EN, "fr", Card::setName_FR, "ja", Card::setName_JA, "es", Card::setName_ES,
            "de", Card::setName_DE, "it", Card::setName_IT, "pt", Card::setName_PT, "ko", Card::setName_KR);

    static {
        fetchListedFiles();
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
        // A failed download must not propagate: see fetchHeldFile.
        fetchHeldFile(element);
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
                // Usually a damaged download. It is marked stale so that the next call downloads it again, and the
                // element is reported as not available.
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
        fetchHeldFile(element);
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
            } catch (IOException exception) {
                logger.warn("Error reading file {}: {}", localPath, exception.getMessage());
            }
        }
        return null;
    }


    /**
     * Downloads, at the first use of this class, the files that {@code addresses.json} lists by name and that are
     * absent or stale: the card file, the name indexes and the other JSON and text files.
     */
    private static void fetchListedFiles() {
        JSONObject addresses = DataBaseUpdate.loadAddressesJson();
        if (addresses != null) {
            fetchListedFiles(addresses);
        }
    }

    private static void fetchListedFiles(JSONObject addresses) {
        for (String key : addresses.keySet()) {
            Object value = addresses.get(key);
            if (value instanceof JSONObject group) {
                fetchListedFiles(group);
            } else if (!key.contains("<") && !key.contains(">") && isDownloadedAtStart(key)) {
                fetchHeldFile(key);
            }
        }
    }

    /**
     * Of the streamed files only the card file is downloaded here.
     */
    private static boolean isDownloadedAtStart(String fileName) {
        if (StreamedCardFiles.isStreamed(fileName)) {
            return fileName.equals(CARD_FILE_NAME);
        }
        return fileName.endsWith(".json") || fileName.endsWith(".txt");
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
        try {
            CardIndexSync.Prepared prepared = CardIndexSync.prepare(CardStores.shared(), Database::readHeldCardInfo);
            if (prepared == null) {
                logger.warn("Error during the creation of allCardsList: the card file is not available");
                return;
            }
            KonamiIdToNames.publish(prepared.index());
            if (!CardDatabaseManager.mapsAreBuilt()) {
                CardDatabaseManager.publish(prepared.maps());
            }
            allCardsList = buildAllCardsList(new CardInfoResult(prepared.cards(), List.of()), getPassCodeToKonamiId());
        } catch (Exception e) {
            logger.warn("Error during the creation of allCardsList: {}", e.getMessage());
        }
    }

    /**
     * Downloads a file when it is absent or stale and does not read it: a failed download keeps the local copy. It never
     * throws, because it runs in the static initialiser of this class, and an exception there would make the class
     * unusable until the next launch.
     */
    private static void fetchHeldFile(String fileName) {
        try {
            FileFetcher.fetchFile(fileName);
        } catch (RuntimeException e) {
            logger.warn("Could not fetch '{}': {} -- continuing with whatever local copy (if any) is available.",
                    fileName, e.getMessage());
        }
    }

    /**
     * Reads the held card file as a stream, downloading it first when it is absent or stale. A file that is not valid
     * JSON is marked stale so that the next call downloads it again.
     *
     * @return the cards of the file, or {@code null} when it is not available or not readable
     */
    static CardInfoResult readHeldCardInfo() {
        fetchHeldFile(CARD_FILE_NAME);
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
        if (facts.containsKey("cardmarket_price")) {
            card.setPrice(facts.get("cardmarket_price"));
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
        Integer konamiId = passCodeToKonamiId.get(imageId);
        if (konamiId != null) {
            card.setKonamiId(String.valueOf(konamiId));
            for (Map.Entry<String, BiConsumer<Card, String>> setter : NAME_SETTERS.entrySet()) {
                String localisedName = getNames(setter.getKey()).get(konamiId);
                if (localisedName != null) {
                    setter.getValue().accept(card, localisedName);
                }
            }
            return;
        }
        String name = sourceCard.name();
        card.setName_EN(name);
        Integer englishKonamiId = getEnNamesToKonamiId().get(name);
        if (englishKonamiId != null) {
            card.setKonamiId(String.valueOf(englishKonamiId));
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
            Integer passCode;
            try {
                passCode = getKonamiIdToPassCode().get(konamiId);
            } catch (Exception exception) {
                throw new RuntimeException(exception);
            }
            Card originalCard = allCards.get(passCode);

            if (originalCard != null) {
                try {
                    // Create a deep copy of the card
                    Card cardCopy = new Card(originalCard.getPassCode());
                    cardCopy.setPrintCode(printCode);
                    built.put(printCode, cardCopy);
                } catch (Exception exception) {
                    logger.warn("Error creating card copy for print code {}: {}", printCode, exception.getMessage());
                }
            }
        }
        allPrintedCardsList = built;
    }

    /**
     * Retrieves the list of all cards in the database.
     *
     * <p>If the list is empty, it will be created first. After creation the
     * the names are read from the card store ({@link KonamiIdToNames}) and the
     * maps are held by {@link CardDatabaseManager}.</p>
     *
     * @return the map of all cards in the database, keyed by passCode
     */
    public static Map<Integer, Card> getAllCardsList() {
        if (allCardsList.isEmpty()) {
            createAllCardsList();
        }
        return allCardsList;
    }

    /**
     * Registers an action to run, on the thread that publishes it, each time a new card file has been put in use
     * by {@link #prepareRefresh(CardInfoResult)}.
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
        CardIndexSync.Prepared prepared = CardIndexSync.prepare(CardStores.shared(), () -> cardInfo);
        if (prepared == null) {
            throw new IllegalStateException("The card index could not be built");
        }
        CardDatabaseManager.Maps maps = prepared.maps();
        KonamiIdToNames.publish(prepared.index());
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
}
