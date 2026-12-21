package Model.Database;

import Model.Database.RealDatabaseFigures.Computed;
import Model.Database.RealDatabaseFigures.Figures;
import Model.Database.Source.*;
import Model.Database.Store.CardStore;
import Model.Database.Store.InMemoryCardStore;
import Model.Database.Store.PrintCodeTable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.StringReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The helpers of the opt-in real database suite ({@link RealDatabaseAcceptanceTest}), checked on a three-card file so that
 * their logic is tested everywhere: the figures of {@code card-database.md} section 6, the invariants of section 4, the
 * two-start check of section 11 on a real SQLite file.
 *
 * <p>Partitions. Join: by {@code konami_id}, unjoined. Invariants: hold, broken (two cards for one Konami ID, counts that do
 * not add up). Store: SQLite file reopened, signature changed.</p>
 */
class RealDatabaseFiguresTest {

    private static final String CARD_FILE = "{\"data\":["
            + "{\"id\":6983839,\"name\":\"Tornado Dragon\",\"type\":\"XYZ Monster\",\"atk\":2100,\"def\":2000,"
            + "\"card_sets\":[{\"set_code\":\"RA01-EN027\",\"set_rarity_code\":\"(UR)\"}],"
            + "\"card_images\":[{\"id\":6983839,\"image_url\":\"https://x/6983839.jpg\"},"
            + "{\"id\":6983840,\"image_url\":\"https://x/6983840.jpg\"}],"
            + "\"misc_info\":[{\"konami_id\":7523}]},"
            + "{\"id\":55144522,\"name\":\"Pot of Greed\",\"type\":\"Spell Card\","
            + "\"card_images\":[{\"id\":55144522,\"image_url\":\"https://x/55144522.jpg\"}],\"misc_info\":[{\"konami_id\":4844}]},"
            + "{\"id\":111,\"name\":\"Unknown Card\",\"type\":\"Spell Card\","
            + "\"card_images\":[{\"id\":111,\"image_url\":\"https://x/111.jpg\"}]}"
            + "]}";

    private static CardInfoResult cardInfo() throws IOException {
        return CardInfoReader.read(new StringReader(CARD_FILE), true);
    }

    private static Map<String, List<Integer>> englishNames() {
        return Map.of("Tornado Dragon", List.of(7523), "Pot of Greed", List.of(4844));
    }

    private static Map<String, Map<String, List<Integer>>> nameIndexes() {
        return Map.of("en", englishNames(),
                "fr", Map.of("Dragon Tornade", List.of(7523), "Marmite de la cupidit\u00e9", List.of(4844)));
    }

    private static PrintCodeTable printCodeTable() {
        CardStore store = new InMemoryCardStore();
        store.putPrintCodes("RA01-EN", Map.of("027", 7523));
        return store.loadPrintCodeTable();
    }

    private static BuildReport report(int cards, int fieldJoins, int unjoined) {
        return new BuildReport(cards, fieldJoins, 0, 0, 0, unjoined == 0 ? List.of() : List.of("111"), List.of(), 0,
                List.of(), List.of(), 0, List.of());
    }

    @Test
    @DisplayName("card-database.md 6: the figures count the joins, the unjoined cards, the sets and the print codes")
    void figuresOfASmallFile() throws IOException {
        Computed computed = RealDatabaseFigures.compute(cardInfo(), englishNames(), printCodeTable());

        assertEquals(new Figures(3, 2, 0, 0, 0, 1, 0, 0, 0, 0, 1, 1), computed.figures());
    }

    @Test
    @DisplayName("card-database.md 4: the invariants of the join hold on a small file")
    void invariantsHold() throws IOException {
        Computed computed = RealDatabaseFigures.compute(cardInfo(), englishNames(), null);

        assertEquals(List.of(), RealDatabaseFigures.invariantProblems(computed.built()));
    }

    @Test
    @DisplayName("card-database.md 4: a Konami ID held by two cards, and counts that do not add up, are reported")
    void brokenInvariantsAreReported() {
        BuildResult duplicated = new BuildResult(
                List.of(new BuiltCard("1", List.of(10), JoinKind.KONAMI_FIELD), new BuiltCard("2", List.of(10), JoinKind.KONAMI_FIELD)),
                Map.of(10, "1"), report(2, 2, 0));
        BuildResult miscounted = new BuildResult(List.of(new BuiltCard("1", List.of(10), JoinKind.KONAMI_FIELD)), Map.of(10, "1"),
                report(5, 1, 0));

        assertTrue(RealDatabaseFigures.invariantProblems(duplicated).stream().anyMatch(line -> line.contains("Konami ID 10")));
        assertTrue(RealDatabaseFigures.invariantProblems(miscounted).stream().anyMatch(line -> line.contains("not the 5 cards")));
    }

    @Test
    @DisplayName("card-database.md 6: the table shows expected, obtained and the difference, and names the figures that moved")
    void tableAndDifferences() {
        Figures moved = new Figures(14800, 14448, 77, 0, 0, 209, 31, 91, 1, 1, 4391, 255961);

        List<String> differing = RealDatabaseFigures.differences(RealDatabaseFigures.SNAPSHOT_2026_12_12, moved);
        List<String> table = RealDatabaseFigures.table(RealDatabaseFigures.SNAPSHOT_2026_12_12, moved);

        assertEquals(List.of("cards"), differing);
        assertTrue(table.stream().anyMatch(line -> line.startsWith("cards") && line.contains("14734")
                && line.contains("14800") && line.contains("+66")));
        assertEquals(List.of(), RealDatabaseFigures.differences(RealDatabaseFigures.SNAPSHOT_2026_12_12,
                RealDatabaseFigures.SNAPSHOT_2026_12_12));
    }

    @Test
    @DisplayName("card-database.md 6: the figures of 12/12/2026 add up (joined + unjoined = cards)")
    void snapshotAddsUp() {
        Figures snapshot = RealDatabaseFigures.SNAPSHOT_2026_12_12;

        assertEquals(snapshot.cards(), snapshot.fieldJoins() + snapshot.exactJoins() + snapshot.normalizedJoins()
                + snapshot.printCodeJoins() + snapshot.unjoined());
    }

    @Test
    @DisplayName("card-database.md 11 Start: a second start on the same SQLite file reads the index without parsing a file")
    void secondStartReadsTheStore() throws IOException {
        Path folder = Files.createTempDirectory("pogm-restart-test");
        Path storeFile = folder.resolve("cards.sqlite");
        storeFile.toFile().deleteOnExit();
        folder.toFile().deleteOnExit();

        RealDatabaseRestart.Result result = RealDatabaseRestart.run(storeFile, cardInfo(), nameIndexes(), printCodeTable(),
                "files-1");

        assertEquals(List.of(), result.problems());
        assertEquals(3, result.reloaded().cards().size());
        assertEquals(7523, result.reloaded().maps().passCodeToKonamiId().get(6983840));
    }

    @Test
    @DisplayName("card-database.md 11 Start: a changed signature does not use the stored index without the card file")
    void changedSignatureIsNotReadFromTheStore() throws IOException {
        Path folder = Files.createTempDirectory("pogm-restart-test");
        Path storeFile = folder.resolve("cards.sqlite");
        storeFile.toFile().deleteOnExit();
        folder.toFile().deleteOnExit();
        RealDatabaseRestart.run(storeFile, cardInfo(), nameIndexes(), printCodeTable(), "files-1");

        assertThrows(AssertionError.class,
                () -> RealDatabaseRestart.readWithoutParsing(CardStores.open(storeFile), "files-2", null));
    }

    @Test
    @DisplayName("card-database.md 11 [CONFIRM] (a) (b) (c): the open points are measured, not decided")
    void openPointsAreMeasured() throws IOException {
        Computed computed = RealDatabaseFigures.compute(cardInfo(), englishNames(), null);

        List<String> names = RealDatabaseOpenPoints.namesPerCard(computed.built(), nameIndexes());

        assertEquals("(a) cards with several Konami IDs: 0", names.get(0));
        assertTrue(names.stream().anyMatch(line -> line.startsWith("(a) fr: 0 card(s)")));
        assertEquals(List.of("(b) English names that list several Konami IDs: 0 of 2"),
                RealDatabaseOpenPoints.englishNames(englishNames()));
        assertEquals(List.of("(c) cardPasscodesList: 2 of 3 positions differ between the card file order and the store order"),
                RealDatabaseOpenPoints.passcodeOrder(List.of(1, 3, 2), List.of(1, 2, 3)));
    }
}
