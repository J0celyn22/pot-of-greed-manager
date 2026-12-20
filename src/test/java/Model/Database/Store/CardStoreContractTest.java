package Model.Database.Store;

import Model.Database.Source.*;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.StringReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.*;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@code card-database.md} section 5 ({@code [S4-93]}, {@code [S4-99]}): the contract of the card store, run on the
 * in-memory store and on SQLite, ported from the phone's {@code CardStoreTest} so that both applications keep one
 * behaviour. The expected values are the ones of that test.
 *
 * <p>Partitions. Store: in memory; SQLite in the same session; SQLite after reopening the file. Content: index (cards,
 * artworks, Konami IDs in claim order, names with the English fallback, join kinds, set codes, facts), print codes
 * (replace, remove), Konami answers, "not found" answers, meta, transactions (committed, rolled back), a newer schema.</p>
 */
class CardStoreContractTest {

    private static final String BASE = "{\"data\":[\n"
            + " {\"id\":46986414,\"name\":\"Dark Magician\",\"type\":\"Normal Monster\",\"atk\":2500,"
            + "\"card_images\":[{\"id\":46986414},{\"id\":46986415},{\"id\":46986416}],"
            + "\"card_sets\":[{\"set_code\":\"LOB-EN005\",\"set_rarity_code\":\"(UR)\"}],"
            + "\"misc_info\":[{\"konami_id\":4000,\"tcg_date\":\"2002-03-08\",\"formats\":[\"TCG\",\"OCG\",\"Master Duel\"]}]},\n"
            + " {\"id\":5000,\"name\":\"Blue-Eyes White Dragon\",\"type\":\"Normal Monster\","
            + "\"card_images\":[{\"id\":89631139}],\"misc_info\":[{\"tcg_date\":\"2002-03-08\"}]},\n"
            + " {\"id\":7000,\"name\":\"Lonely Card\",\"card_images\":[{\"id\":7000},{\"id\":7001}]}\n"
            + "]}";
    private static final String GENESYS = "{\"data\":[{\"id\":46986414,\"name\":\"Dark Magician\","
            + "\"type\":\"Normal Monster\",\"atk\":2500,\"misc_info\":[{\"genesys_points\":7,\"tcg_date\":\"2002-03-09\"}],"
            + "\"card_images\":[{\"id\":46986414}]},{\"id\":99999,\"name\":\"Not in base\",\"card_images\":[{\"id\":99999}]}]}";
    private static final Map<String, List<Integer>> ENGLISH = Map.of(
            "Dark Magician", List.of(4000, 4001), "Blue-Eyes White Dragon", List.of(89));
    private static final Map<String, List<Integer>> FRENCH = Map.of("Magicien Sombre", List.of(4000, 4001));
    private static final List<String> LANGUAGES = List.of("en", "fr");

    private static CardInfoResult read(String text) throws IOException {
        return CardInfoReader.read(new StringReader(text), true);
    }

    private static IndexInput input(String cardFile, CardInfoResult overlaidCards) throws IOException {
        CardInfoResult cards = overlaidCards != null ? overlaidCards : read(cardFile);
        BuildResult result = CardIndexBuilder.build(cards, ENGLISH, null);
        Map<String, Map<String, List<Integer>>> indexes = Map.of("en", ENGLISH, "fr", FRENCH);
        return new IndexInput(LANGUAGES, result, cards.cards(),
                LanguageNames.assign(result, cards.cards(), indexes, LANGUAGES));
    }

    private static IndexInput standardInput() throws IOException {
        OverlayResult merged = CardInfoOverlay.merge(read(BASE), read(GENESYS), "genesys");
        return input(null, merged.result());
    }

    private static void closeAll(List<Connection> connections) {
        for (Connection connection : connections) {
            try {
                connection.close();
            } catch (SQLException exception) {
                throw new IllegalStateException(exception);
            }
        }
    }

    private void contract(String label, Supplier<CardStore> open, Supplier<CardStore> reopen) throws IOException {
        IndexInput standard = standardInput();
        CardStore store = open.get();
        assertNull(store.loadIndex(), label + ": an empty store has no index");
        assertNull(store.meta("missing"), label + ": an empty store has no meta");

        store.saveIndex(standard);
        store.setMeta("cardinfo_version", "148.34");
        verify(label + " same store", store);

        store.putPrintCodes("LOB-EN", Map.of("005", 4000, "006", 6100));
        store.putPrintCodes("LOB-FR", Map.of("005", 4001));
        assertEquals(Set.of("LOB-EN", "LOB-FR"), store.heldSetCodes(), label + ": held sets");
        assertEquals(6100, store.loadPrintCodeTable().konamiIdFor("LOB-EN006"), label + ": print code table");
        assertEquals(3, store.loadPrintCodeTable().printCodeCount(), label + ": print code count");
        store.putPrintCodes("LOB-EN", Map.of("005", 4000));
        assertNull(store.loadPrintCodeTable().konamiIdFor("LOB-EN006"), label + ": a changed set file replaces its rows");
        assertEquals(2, store.loadPrintCodeTable().printCodeCount());
        store.removePrintCodes("LOB-FR");
        assertEquals(Set.of("LOB-EN"), store.heldSetCodes(), label + ": removed set");

        store.putKonamiAnswer(7777, "7000");
        store.putKonamiAnswer(8888, "5000");
        store.removeKonamiAnswer(8888);
        assertEquals(Map.of(7777, "7000"), store.konamiAnswers(), label + ": Konami answers");
        store.saveNegatives(Map.of("9248", "148.34", "image/5", "148.34"));
        store.saveNegatives(Map.of("9248", "148.34"));
        assertEquals(Map.of("9248", "148.34"), store.loadNegatives(), label + ": negatives replaced");

        assertThrows(IllegalStateException.class, () -> store.inTransaction(() -> {
            store.setMeta("cardinfo_version", "999");
            store.putKonamiAnswer(1, "1");
            throw new IllegalStateException("simulated failure");
        }));
        assertEquals("148.34", store.meta("cardinfo_version"), label + ": a failed transaction changes nothing");
        assertFalse(store.konamiAnswers().containsKey(1));

        String smallerFile = "{\"data\":[{\"id\":5000,\"name\":\"Blue-Eyes White Dragon\",\"card_images\":[{\"id\":89631139}]}]}";
        store.saveIndex(input(smallerFile, null));
        StoredCardIndex reloaded = store.loadIndex();
        assertNotNull(reloaded);
        assertEquals(1, reloaded.cardCount(), label + ": saving again replaces everything");
        assertNull(reloaded.card("46986414"));
        assertTrue(store.facts("46986414").isEmpty());
        store.saveIndex(standard);

        if (reopen != null) {
            CardStore again = reopen.get();
            verify(label + " after reopening the file", again);
            assertEquals(Set.of("LOB-EN"), again.heldSetCodes(), label + ": print codes survive a reopen");
            assertEquals(Map.of(7777, "7000"), again.konamiAnswers());
            assertEquals(Map.of("9248", "148.34"), again.loadNegatives());
        }
    }

    private void verify(String where, CardStore opened) {
        StoredCardIndex loaded = opened.loadIndex();
        assertNotNull(loaded, where + ": index loaded");
        assertEquals(3, loaded.cardCount(), where);
        assertEquals(LANGUAGES, loaded.languages(), where);
        StoredCard magician = loaded.card("46986414");
        assertEquals(List.of("46986414", "46986415", "46986416"), magician.imageIds(), where + ": artworks in order");
        assertEquals("46986415", loaded.imageId("46986414", 2), where);
        assertEquals(List.of(4000, 4001), magician.konamiIds(), where + ": Konami IDs in claim order");
        assertEquals("46986414", loaded.passcodeForKonamiId(4001), where);
        assertEquals("Magicien Sombre", loaded.displayName("46986414", "fr"), where + ": names");
        assertEquals("Blue-Eyes White Dragon", loaded.displayName("5000", "fr"), where + ": English fallback");
        assertEquals(JoinKind.KONAMI_FIELD, magician.joinKind(), where + ": join kinds");
        assertEquals(JoinKind.EXACT_NAME, loaded.card("5000").joinKind());
        assertEquals(JoinKind.NONE, loaded.card("7000").joinKind());
        assertEquals("46986414", loaded.passcodeForImageId("46986416"), where + ": image id lookup");
        assertEquals("5000", loaded.passcodeForImageId("89631139"));
        assertEquals(List.of("LOB-EN005"), magician.setCodes(), where + ": set codes");
        Map<String, String> facts = opened.facts("46986414");
        assertEquals("2500", facts.get("atk"), where + ": facts");
        assertEquals("7", facts.get("misc_info.genesys_points"), where + ": overlay facts are stored");
        assertEquals("true", facts.get("overlay.genesys"));
        assertEquals("(UR)", facts.get("rarity_codes"), where + ": rarity codes are stored (S4-99)");
        assertEquals("2002-03-08", opened.facts("5000").get("misc_info.tcg_date"));
        assertEquals("2500", opened.factsOfAllCards().get("46986414").get("atk"), where + ": all facts in one query");
        assertEquals("148.34", opened.meta("cardinfo_version"), where + ": meta");
    }

    @Test
    @DisplayName("card-database.md 5: the in-memory store follows the contract")
    void inMemoryStore_followsTheContract() throws IOException {
        contract("memory", InMemoryCardStore::new, null);
    }

    @Test
    @DisplayName("card-database.md 5: the SQLite store follows the contract, also after reopening the file")
    void sqliteStore_followsTheContract(@TempDir Path directory) throws IOException {
        Path file = directory.resolve("cards.sqlite");
        List<Connection> opened = new ArrayList<>();
        Supplier<CardStore> open = () -> {
            try {
                Connection connection = DriverManager.getConnection("jdbc:sqlite:" + file);
                opened.add(connection);
                return new SqlCardStore(new JdbcSqlExecutor(connection));
            } catch (SQLException exception) {
                throw new IllegalStateException(exception);
            }
        };
        try {
            contract("sqlite", open, open);
        } finally {
            closeAll(opened);
        }
    }

    @Test
    @DisplayName("card-database.md 5: a schema newer than the program is refused")
    void newerSchema_isRefused() throws SQLException {
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite::memory:")) {
            connection.createStatement().execute("PRAGMA user_version = 99");
            StoreException failure = assertThrows(StoreException.class,
                    () -> new SqlCardStore(new JdbcSqlExecutor(connection)));
            assertTrue(failure.getMessage().contains("update the program"));
        }
    }

    @Test
    @DisplayName("card-database.md 5 / S4-93: the schema is the phone's schema, statement by statement")
    void schema_equalsTheGoldenFileGeneratedFromThePhone() throws IOException {
        List<String> golden = new ArrayList<>();
        try (var stream = getClass().getResourceAsStream("/card-store-schema-v1.sql")) {
            assertNotNull(stream, "src/test/resources/card-store-schema-v1.sql");
            for (String line : new String(stream.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).split("\n")) {
                if (!line.isBlank()) {
                    golden.add(line.trim());
                }
            }
        }
        assertEquals(golden, CardStoreSql.SCHEMA);
        assertEquals(1, CardStoreSql.SCHEMA_VERSION);
    }

    @Test
    @DisplayName("card-database.md 5: a transaction that throws is rolled back on SQLite and a nested one joins the outer")
    void jdbcExecutor_rollsBackAndNests(@TempDir Path directory) throws SQLException {
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + directory.resolve("tx.sqlite"))) {
            SqlCardStore store = new SqlCardStore(new JdbcSqlExecutor(connection));
            assertThrows(IllegalStateException.class, () -> store.inTransaction(() -> {
                store.setMeta("outer", "1");
                store.inTransaction(() -> {
                    store.setMeta("inner", "1");
                    return null;
                });
                throw new IllegalStateException("fail after the nested call");
            }));
            assertNull(store.meta("outer"));
            assertNull(store.meta("inner"));
            store.inTransaction(() -> {
                store.setMeta("outer", "2");
                return null;
            });
            assertEquals("2", store.meta("outer"));
        }
    }

    @Test
    @DisplayName("card-database.md 5: 15,000 cards with 25 facts each are saved and read back")
    void bigSave_isReadBack(@TempDir Path directory) throws SQLException, IOException {
        List<SourceCard> cards = new ArrayList<>();
        Map<String, List<Integer>> english = new LinkedHashMap<>();
        for (int position = 1; position <= 15000; position++) {
            Map<String, String> facts = new LinkedHashMap<>();
            for (int factNumber = 1; factNumber <= 25; factNumber++) {
                facts.put("fact" + factNumber, "value of the fact " + factNumber + " of card " + position);
            }
            cards.add(new SourceCard(Integer.toString(position), "Card " + position, List.of(Integer.toString(position)),
                    List.of(), List.of("SET-EN" + (position % 100)), position, List.of(), facts));
            english.put("Card " + position, List.of(position));
        }
        BuildResult built = CardIndexBuilder.build(new CardInfoResult(cards, List.of()), english, null);
        IndexInput big = new IndexInput(LANGUAGES, built, cards,
                LanguageNames.assign(built, cards, Map.of("en", english), LANGUAGES));
        try (Connection connection = DriverManager.getConnection("jdbc:sqlite:" + directory.resolve("big.sqlite"))) {
            SqlCardStore store = new SqlCardStore(new JdbcSqlExecutor(connection));
            store.saveIndex(big);
            StoredCardIndex loaded = store.loadIndex();
            assertNotNull(loaded);
            assertEquals(15000, loaded.cardCount());
            assertEquals(25, store.facts("777").size());
            assertEquals(15000, store.factsOfAllCards().size());
        }
        assertTrue(Files.exists(directory.resolve("big.sqlite")));
    }
}
