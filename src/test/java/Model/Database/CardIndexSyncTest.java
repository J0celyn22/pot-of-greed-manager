package Model.Database;

import Model.Database.Source.CardInfoReader;
import Model.Database.Source.CardInfoResult;
import Model.Database.Source.SourceCard;
import Model.Database.Store.CardStore;
import Model.Database.Store.InMemoryCardStore;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.StringReader;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@code card-database.md} section 5 ({@code [S4-93]}, {@code [S4-99]}): the derived index lives in the card store. It is
 * built once from the card file and the name indexes, and read back from the store as long as the held files are the
 * same. Names are kept per card and per language, and the maps of the application come out the same from the stored
 * index as from the join.
 *
 * <p>Partitions. Index: absent, current, outdated by a file change. Card file: available, absent. Cards: one artwork or
 * two, with or without rarity codes and a Konami ID field, unjoined card.</p>
 */
class CardIndexSyncTest {

    private static final String CARD_FILE = "{\"data\":["
            + "{\"id\":6983839,\"name\":\"Tornado Dragon\",\"type\":\"XYZ Monster\",\"atk\":2100,\"def\":2000,"
            + "\"card_sets\":[{\"set_code\":\"RA01-EN027\",\"set_rarity_code\":\"(UR)\"},"
            + "{\"set_code\":\"RA01-EN028\",\"set_rarity_code\":\"(SR)\"}],"
            + "\"card_images\":[{\"id\":6983839,\"image_url\":\"https://x/6983839.jpg\"},"
            + "{\"id\":6983840,\"image_url\":\"https://x/6983840.jpg\"}],"
            + "\"card_prices\":[{\"cardmarket_price\":\"0.50\"}],\"misc_info\":[{\"konami_id\":7523}]},"
            + "{\"id\":55144522,\"name\":\"Pot of Greed\",\"type\":\"Spell Card\","
            + "\"card_images\":[{\"id\":55144522,\"image_url\":\"https://x/55144522.jpg\"}],\"misc_info\":[{\"konami_id\":4844}]},"
            + "{\"id\":111,\"name\":\"Unknown Card\",\"type\":\"Spell Card\","
            + "\"card_images\":[{\"id\":111,\"image_url\":\"https://x/111.jpg\"}]}"
            + "]}";

    private static CardInfoResult cardInfo() throws IOException {
        return CardInfoReader.read(new StringReader(CARD_FILE), true);
    }

    private static Map<String, Map<String, List<Integer>>> nameIndexes() {
        return Map.of(
                "en", Map.of("Tornado Dragon", List.of(7523), "Pot of Greed", List.of(4844)),
                "fr", Map.of("Dragon Tornade", List.of(7523), "Marmite de la cupidit\u00e9", List.of(4844)));
    }

    private static CardIndexSync.Prepared prepare(CardStore store, String signature, AtomicInteger cardFileReads,
                                                  AtomicInteger nameIndexReads) {
        return CardIndexSync.prepare(store, () -> {
            cardFileReads.incrementAndGet();
            try {
                return cardInfo();
            } catch (IOException exception) {
                throw new IllegalStateException(exception);
            }
        }, () -> {
            nameIndexReads.incrementAndGet();
            return nameIndexes();
        }, () -> signature, printCode -> null, (konamiId, target) -> {
        });
    }

    @Test
    @DisplayName("the first start builds the index from the files and saves it with the signature of the files")
    void firstStartBuildsAndSaves() {
        CardStore store = new InMemoryCardStore();
        AtomicInteger cardFileReads = new AtomicInteger();
        AtomicInteger nameIndexReads = new AtomicInteger();

        CardIndexSync.Prepared prepared = prepare(store, "files-1", cardFileReads, nameIndexReads);

        assertEquals(1, cardFileReads.get());
        assertEquals(1, nameIndexReads.get());
        assertEquals("files-1", store.meta(CardIndexSync.SIGNATURE_KEY));
        assertEquals(3, prepared.index().cardCount());
        assertEquals(7523, prepared.maps().passCodeToKonamiId().get(6983839));
        assertEquals(7523, prepared.maps().passCodeToKonamiId().get(6983840));
    }

    @Test
    @DisplayName("a second start with the same files reads neither the card file nor the name indexes")
    void currentIndexIsReadFromTheStore() {
        CardStore store = new InMemoryCardStore();
        prepare(store, "files-1", new AtomicInteger(), new AtomicInteger());
        AtomicInteger cardFileReads = new AtomicInteger();
        AtomicInteger nameIndexReads = new AtomicInteger();

        CardIndexSync.Prepared prepared = prepare(store, "files-1", cardFileReads, nameIndexReads);

        assertEquals(0, cardFileReads.get());
        assertEquals(0, nameIndexReads.get());
        assertEquals(3, prepared.cards().size());
    }

    @Test
    @DisplayName("a changed file signature builds the index again")
    void outdatedIndexIsBuiltAgain() {
        CardStore store = new InMemoryCardStore();
        prepare(store, "files-1", new AtomicInteger(), new AtomicInteger());
        AtomicInteger cardFileReads = new AtomicInteger();

        prepare(store, "files-2", cardFileReads, new AtomicInteger());

        assertEquals(1, cardFileReads.get());
        assertEquals("files-2", store.meta(CardIndexSync.SIGNATURE_KEY));
    }

    @Test
    @DisplayName("the maps read from the store are the maps of the join")
    void mapsFromTheStoreEqualMapsFromTheJoin() {
        CardStore store = new InMemoryCardStore();
        CardIndexSync.Prepared built = prepare(store, "files-1", new AtomicInteger(), new AtomicInteger());
        CardIndexSync.Prepared stored = prepare(store, "files-1", new AtomicInteger(), new AtomicInteger());

        assertEquals(built.maps().passCodeToKonamiId(), stored.maps().passCodeToKonamiId());
        assertEquals(built.maps().konamiIdToPassCode(), stored.maps().konamiIdToPassCode());
        assertEquals(built.maps().passCodeToOtherPassCodes(), stored.maps().passCodeToOtherPassCodes());
        assertEquals(built.maps().konamiIdToOtherKonamiIds(), stored.maps().konamiIdToOtherKonamiIds());
    }

    @Test
    @DisplayName("the cards read from the store keep their artworks, set codes, rarity codes, Konami ID and facts")
    void cardsRoundTripThroughTheStore() throws IOException {
        CardStore store = new InMemoryCardStore();
        prepare(store, "files-1", new AtomicInteger(), new AtomicInteger());

        CardIndexSync.Prepared stored = prepare(store, "files-1", new AtomicInteger(), new AtomicInteger());

        SourceCard original = cardInfo().cards().get(0);
        SourceCard restored = stored.cards().stream().filter(card -> card.passcode().equals("6983839")).findFirst().orElseThrow();
        assertEquals(original.imageIds(), restored.imageIds());
        assertEquals(List.of("https://images.ygoprodeck.com/images/cards/6983839.jpg",
                "https://images.ygoprodeck.com/images/cards/6983840.jpg"), restored.imageUrls());
        assertEquals(new ArrayList<>(original.setCodes()).stream().sorted().toList(),
                restored.setCodes().stream().sorted().toList());
        assertEquals(original.rarityCodes().stream().sorted().toList(), restored.rarityCodes().stream().sorted().toList());
        assertEquals(original.konamiId(), restored.konamiId());
        assertEquals(original.facts(), restored.facts());
        assertEquals("Tornado Dragon", restored.name());
    }

    @Test
    @DisplayName("each card gets its name in each language from its Konami IDs, and the English name of the card file when unjoined")
    void namesPerLanguage() {
        CardStore store = new InMemoryCardStore();

        CardIndexSync.Prepared prepared = prepare(store, "files-1", new AtomicInteger(), new AtomicInteger());

        assertEquals("Dragon Tornade", prepared.index().displayName("6983839", "fr"));
        assertEquals("Tornado Dragon", prepared.index().displayName("6983839", "en"));
        assertEquals("Tornado Dragon", prepared.index().displayName("6983839", "ja"));
        assertEquals("Unknown Card", prepared.index().displayName("111", "fr"));
    }

    @Test
    @DisplayName("KonamiIdToNames answers from the stored index: names by Konami ID and the Konami ID of an English name")
    void konamiIdToNamesFromTheIndex() {
        CardStore store = new InMemoryCardStore();
        CardIndexSync.Prepared prepared = prepare(store, "files-1", new AtomicInteger(), new AtomicInteger());

        KonamiIdToNames.publish(prepared.index());

        assertEquals("Pot of Greed", KonamiIdToNames.getNames("en").get(4844));
        assertEquals("Dragon Tornade", KonamiIdToNames.getNames("fr").get(7523));
        assertEquals(7523, KonamiIdToNames.getEnNamesToKonamiId().get("Tornado Dragon"));
        assertNull(KonamiIdToNames.getNames("ja").get(4844));
    }

    @Test
    @DisplayName("each name index fills the names of its own language (card-database.md section 11, S4-143)")
    void everyLanguageKeepsItsOwnNames() throws IOException {
        Map<String, Map<String, List<Integer>>> indexes = new HashMap<>();
        for (String language : CardIndexSync.LANGUAGES) {
            String name = language.equals("en") ? "Pot of Greed" : "Pot of Greed (" + language + ")";
            indexes.put(language, Map.of(name, List.of(4844)));
        }
        CardInfoResult cardInfo = cardInfo();

        CardIndexSync.Prepared prepared = CardIndexSync.prepare(new InMemoryCardStore(), () -> cardInfo, () -> indexes,
                () -> "files-1", printCode -> null, (konamiId, target) -> {
                });
        KonamiIdToNames.publish(prepared.index());

        assertEquals("Pot of Greed", KonamiIdToNames.getNames("en").get(4844));
        for (String language : CardIndexSync.LANGUAGES) {
            if (!language.equals("en")) {
                assertEquals("Pot of Greed (" + language + ")", KonamiIdToNames.getNames(language).get(4844));
            }
        }
    }

    @Test
    @DisplayName("a card added to a newly downloaded card file reaches the stored index (card-database.md section 11)")
    void newCardOfANewFileIsStored() throws IOException {
        CardStore store = new InMemoryCardStore();
        prepare(store, "files-1", new AtomicInteger(), new AtomicInteger());
        CardInfoResult newFile = CardInfoReader.read(new StringReader(CARD_FILE.replace("]}]}",
                "]},{\"id\":222,\"name\":\"New Card\",\"type\":\"Spell Card\","
                        + "\"card_images\":[{\"id\":222,\"image_url\":\"https://x/222.jpg\"}]}]}")), true);

        CardIndexSync.prepare(store, () -> newFile, CardIndexSyncTest::nameIndexes, () -> "files-2",
                printCode -> null, (konamiId, target) -> {
                });

        assertEquals("New Card", store.loadIndex().displayName("222", "en"));
    }

    @Test
    @DisplayName("an empty rarity code is ignored, so the store gives back the codes that were read (card-database.md 11)")
    void emptyRarityCodeIsIgnored() throws IOException {
        CardInfoResult read = CardInfoReader.read(new StringReader(
                CARD_FILE.replace("\"set_rarity_code\":\"(SR)\"", "\"set_rarity_code\":\"\"")), true);

        assertEquals(List.of("(UR)"), read.cards().get(0).rarityCodes());
    }

    /**
     * These tests publish made-up names; later test classes must not see them.
     */
    @AfterEach
    void forgetPublishedNames() {
        KonamiIdToNames.forget();
    }

    @Test
    @DisplayName("the scanner's name index follows the names published last (card-database.md section 11, S4-146)")
    void nameIndexFollowsThePublishedNames() throws IOException {
        CardInfoResult cardInfo = cardInfo();
        for (String name : List.of("First Name", "Second Name")) {
            CardIndexSync.Prepared prepared = CardIndexSync.prepare(new InMemoryCardStore(), () -> cardInfo,
                    () -> Map.of("en", Map.of("Pot of Greed", List.of(4844)), "fr", Map.of(name, List.of(4844))), () -> name, printCode -> null,
                    (konamiId, target) -> {
                    });
            KonamiIdToNames.publish(prepared.index());

            assertEquals(Set.of(4844), CardNameIndex.getKonamiIdsForName(name));
        }
    }

    @Test
    @DisplayName("without a stored index and without a card file there is nothing to prepare")
    void nothingToPrepare() {
        Object prepared = CardIndexSync.prepare(new InMemoryCardStore(), () -> null, Map::of, () -> "files-1",
                printCode -> null, (konamiId, target) -> {
                });

        assertNull(prepared);
    }

    @Test
    @DisplayName("an outdated index is still used when the card file cannot be read")
    void outdatedIndexIsUsedWhenTheCardFileIsMissing() {
        CardStore store = new InMemoryCardStore();
        prepare(store, "files-1", new AtomicInteger(), new AtomicInteger());

        CardIndexSync.Prepared prepared = CardIndexSync.prepare(store, () -> null, Map::of, () -> "files-2",
                printCode -> null, (konamiId, target) -> {
                });

        assertNotNull(prepared);
        assertEquals(3, prepared.cards().size());
    }
}
