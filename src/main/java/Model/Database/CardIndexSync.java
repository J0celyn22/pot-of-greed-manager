package Model.Database;

import Model.Database.Source.*;
import Model.Database.Store.*;
import org.json.JSONObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;
import java.util.function.Supplier;

/**
 * Keeps the derived index of the card store ({@code card-database.md} section 5) in step with the files it comes from:
 * the card file and the name indexes. When the stored index was built from the files that are held now, the cards and
 * the maps are read from the store and neither the card file nor a name index is parsed; otherwise the join is run
 * again and the new index is saved.
 */
final class CardIndexSync {

    /**
     * The language codes of the name indexes ({@code <code>.json}); Korean is {@code ko}.
     */
    static final List<String> LANGUAGES = List.of("en", "fr", "ja", "es", "de", "it", "pt", "ko");

    static final String SIGNATURE_KEY = "index_signature";

    /**
     * The fact that holds the distinct rarity codes of a card, joined with {@code |} ({@link CardInfoReader}).
     */
    static final String RARITY_CODES_FACT = "rarity_codes";

    /**
     * The fact that holds {@code misc_info.konami_id} of the card file ({@link CardInfoReader}).
     */
    static final String KONAMI_ID_FACT = "misc_info.konami_id";

    /**
     * Raised when the way the index is built changes, so that an index saved by an older program is built again.
     */
    private static final int BUILD_VERSION = 1;

    private static final String IMAGE_URL_PREFIX = "https://images.ygoprodeck.com/images/cards/";

    private static final Logger logger = LoggerFactory.getLogger(CardIndexSync.class);

    private CardIndexSync() {
    }

    /**
     * Reads the index from the store when it is current, otherwise builds it from the card file and saves it.
     *
     * @param cardFile the card file, read only when the index has to be built
     * @return the prepared state, or {@code null} when there is no stored index and no card file
     */
    static Prepared prepare(CardStore store, Supplier<CardInfoResult> cardFile) {
        return prepare(store, cardFile, CardIndexSync::readNameIndexes, CardIndexSync::signatureOfHeldFiles,
                CardDatabaseManager::konamiIdOfPrintCode, CardDatabaseManager::completeKonamiIdToPassCode);
    }

    /**
     * Same as {@link #prepare(CardStore, Supplier)} with the sources of the files and of the network given, for tests.
     *
     * @param nameIndexes read only when the index has to be built
     * @param signature   the identity of the held files, read when the index is checked and again when it is saved
     */
    static Prepared prepare(CardStore store, Supplier<CardInfoResult> cardFile,
                            Supplier<Map<String, Map<String, List<Integer>>>> nameIndexes, Supplier<String> signature,
                            PrintCodeLookup printCodes, CardDatabaseManager.KonamiIdResolver resolver) {
        String heldSignature = signature.get();
        StoredCardIndex stored = null;
        if (heldSignature.equals(store.meta(SIGNATURE_KEY))) {
            stored = store.loadIndex();
        }
        if (stored != null) {
            return fromStore(store, stored);
        }
        CardInfoResult cardInfo = cardFile.get();
        if (cardInfo == null) {
            StoredCardIndex outdated = store.loadIndex();
            if (outdated == null) {
                return null;
            }
            logger.warn("The card file is not available: the stored index is used although it is not current");
            return fromStore(store, outdated);
        }
        return build(store, cardInfo, nameIndexes.get(), signature, printCodes, resolver);
    }

    private static Prepared fromStore(CardStore store, StoredCardIndex index) {
        List<SourceCard> cards = sourceCardsOf(index, store.factsOfAllCards());
        Map<String, List<Integer>> konamiIdsByPasscode = new HashMap<>();
        for (StoredCard card : index.cards()) {
            konamiIdsByPasscode.put(card.passcode(), card.konamiIds());
        }
        CardDatabaseManager.Maps joined = CardDatabaseManager.mapsFromJoin(cards, konamiIdsByPasscode, null);
        for (Map.Entry<Integer, String> answer : store.konamiAnswers().entrySet()) {
            try {
                joined.konamiIdToPassCode().putIfAbsent(answer.getKey(), Integer.valueOf(answer.getValue()));
            } catch (NumberFormatException exception) {
                logger.warn("The stored answer for Konami ID {} is not a pass code: {}", answer.getKey(), answer.getValue());
            }
        }
        return new Prepared(cards, joined, index);
    }

    private static Prepared build(CardStore store, CardInfoResult cardInfo,
                                  Map<String, Map<String, List<Integer>>> nameIndexes, Supplier<String> signatureSource,
                                  PrintCodeLookup printCodes, CardDatabaseManager.KonamiIdResolver resolver) {
        Map<String, List<Integer>> englishNames = nameIndexes.get("en");
        if (englishNames == null) {
            throw new IllegalStateException("The English name index is not available");
        }
        BuildResult built = Model.Database.Source.CardIndexBuilder.build(cardInfo, englishNames, printCodes);
        CardDatabaseManager.Maps maps = CardDatabaseManager.mapsFromBuild(cardInfo, built, resolver);
        Map<String, Map<String, String>> names = LanguageNames.assign(built, cardInfo.cards(), nameIndexes, LANGUAGES);
        // Read now: reading the files may have downloaded newer ones.
        String signature = signatureSource.get();
        store.inTransaction(() -> {
            store.saveIndex(new IndexInput(LANGUAGES, built, cardInfo.cards(), names));
            store.setMeta(SIGNATURE_KEY, signature);
            return null;
        });
        StoredCardIndex index = store.loadIndex();
        return new Prepared(cardInfo.cards(), maps, index);
    }

    /**
     * The cards of the card file as they were before they were stored; the image addresses are the standard ones, since
     * the store keeps only the image ids, and the rarity codes and the Konami ID come back from their facts.
     */
    static List<SourceCard> sourceCardsOf(StoredCardIndex index, Map<String, Map<String, String>> factsByPasscode) {
        List<SourceCard> cards = new ArrayList<>(index.cardCount());
        for (StoredCard stored : index.cards()) {
            Map<String, String> facts = new LinkedHashMap<>(factsByPasscode.getOrDefault(stored.passcode(), Map.of()));
            String rarityText = facts.get(RARITY_CODES_FACT);
            String konamiIdText = facts.get(KONAMI_ID_FACT);
            List<String> rarityCodes = new ArrayList<>();
            if (rarityText != null && !rarityText.isEmpty()) {
                for (String code : rarityText.split("\\|")) {
                    rarityCodes.add(code);
                }
            }
            Integer konamiId = null;
            if (konamiIdText != null) {
                try {
                    konamiId = Integer.valueOf(konamiIdText);
                } catch (NumberFormatException exception) {
                    logger.warn("The stored konami_id of card {} is not a number: {}", stored.passcode(), konamiIdText);
                }
            }
            List<String> imageUrls = new ArrayList<>();
            for (String imageId : stored.imageIds()) {
                imageUrls.add(IMAGE_URL_PREFIX + imageId + ".jpg");
            }
            String englishName = stored.names().getOrDefault("en", "");
            cards.add(new SourceCard(stored.passcode(), englishName, stored.imageIds(), imageUrls, stored.setCodes(),
                    konamiId, rarityCodes, facts));
        }
        return cards;
    }

    private static Map<String, Map<String, List<Integer>>> readNameIndexes() {
        Map<String, Map<String, List<Integer>>> nameIndexes = new HashMap<>();
        for (String language : LANGUAGES) {
            JSONObject json = Database.openJson(language + ".json");
            if (json != null) {
                nameIndexes.put(language, CardDatabaseManager.englishNamesOf(json));
            }
        }
        return nameIndexes;
    }

    /**
     * Identifies the held card file and name indexes (name, size, time of last change) and the way the index is built.
     */
    static String signatureOfHeldFiles() {
        List<String> files = new ArrayList<>();
        files.add(StreamedCardFiles.CARD_FILE);
        for (String language : LANGUAGES) {
            files.add(language + ".json");
        }
        StringBuilder signature = new StringBuilder("v").append(BUILD_VERSION);
        for (String file : files) {
            signature.append(';').append(file).append(':').append(describe(file));
        }
        return signature.toString();
    }

    private static String describe(String file) {
        String[] addresses = DataBaseUpdate.getAddresses(file);
        if (addresses.length == 0) {
            return "none";
        }
        Path path = Paths.get(addresses[0]);
        try {
            return Files.size(path) + ":" + Files.getLastModifiedTime(path).toMillis();
        } catch (IOException exception) {
            return "none";
        }
    }

    /**
     * What the application needs once the index is ready.
     *
     * @param cards the cards of the card file
     * @param maps  the maps of {@link CardDatabaseManager}
     * @param index the stored index (the names of each card in each language)
     */
    record Prepared(List<SourceCard> cards, CardDatabaseManager.Maps maps, StoredCardIndex index) {
    }
}
