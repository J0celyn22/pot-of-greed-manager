package Model.Database;

import Model.CardsLists.Card;
import Model.CardsLists.CompactKeyCheck;
import Model.Database.RealDatabaseFigures.Computed;
import Model.Database.RealDatabaseFigures.Figures;
import Model.Database.Source.BuildResult;
import Model.Database.Source.CardInfoResult;
import Model.Database.Source.SourceCard;
import Model.Database.Store.CardStore;
import Model.Database.Store.PrintCodeTable;
import org.junit.jupiter.api.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * {@code card-database.md} section 6 (acceptance, owner's data of 12/12/2026) and section 11 ("Start"), checked on the
 * owner's real files. Opt-in: run with {@code -Dpogm.realDatabaseTests=true}; otherwise every test is skipped. Nobody else
 * has the real data, so this suite is run on the owner's machine.
 *
 * <p>The suite only reads: the files of the database folder are read from disk (nothing is downloaded), the card store is
 * used through a copy in a temporary folder, and the Konami IDs that no card reaches are counted, not asked of the
 * network. {@code -Dpogm.realDatabaseDir=<folder>} points it at another folder with the same layout (a frozen copy of the
 * files of 12/12/2026); only then are the exact figures of section 6 imposed, since the files of the application are
 * updated every day. What always holds is imposed on any data: the partition of the join, one card for each Konami ID,
 * no real pass code lost by the compact OuicheList, the stored index equal to the built one, and a second start that reads
 * the index from the store. A report with every figure and the open points of section 11 is written to
 * {@code target/real-database-report.txt}.</p>
 *
 * <p>Partitions. Data: live folder, frozen folder. Cards: real pass code (one to eight digits), longer identifier.
 * Store: built by the first start, read back by the second.</p>
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class RealDatabaseAcceptanceTest {

    private static final Logger logger = LoggerFactory.getLogger(RealDatabaseAcceptanceTest.class);
    private static final Path REPORT_FILE = Paths.get("target", "real-database-report.txt");
    private static final List<String> REPORT = new ArrayList<>();

    private static RealDatabaseFiles files;
    private static CardInfoResult cardInfo;
    private static Map<String, Map<String, List<Integer>>> nameIndexes;
    private static PrintCodeTable printCodeTable;
    private static Path workFolder;
    private static Computed computed;

    @BeforeAll
    static void readTheRealFiles() throws IOException {
        assumeTrue(RealDatabaseFiles.enabled(), "opt-in: run with -D" + RealDatabaseFiles.ENABLED_PROPERTY + "=true");
        files = RealDatabaseFiles.locate();
        assumeTrue(files.hasCardFile(), "no card file held: " + files.cardFile());
        cardInfo = files.readCardInfo();
        nameIndexes = files.readNameIndexes();
        assumeTrue(nameIndexes.containsKey("en"), "no English name index held: " + files.nameIndex("en"));
        workFolder = Files.createTempDirectory("pogm-real-database");
        workFolder.toFile().deleteOnExit();
        Path storeCopy = files.copyStoreInto(workFolder);
        if (storeCopy != null) {
            storeCopy.toFile().deleteOnExit();
            printCodeTable = CardStores.open(storeCopy).loadPrintCodeTable();
        }
        computed = RealDatabaseFigures.compute(cardInfo, nameIndexes.get("en"), printCodeTable);
        report("folder: " + files.root() + (RealDatabaseFiles.explicitFolder() ? " (given with -D"
                + RealDatabaseFiles.DIRECTORY_PROPERTY + ")" : " (the database folder of the application)"));
        report("card file: " + cardInfo.cards().size() + " cards read, " + cardInfo.skipped().size() + " skipped by the reader");
        report("print code table: " + (printCodeTable == null ? "no card store held, no print code join"
                : printCodeTable.setCount() + " sets, " + printCodeTable.printCodeCount() + " print codes"));
    }

    @AfterAll
    static void writeTheReport() throws IOException {
        if (REPORT.isEmpty()) {
            return;
        }
        Files.createDirectories(REPORT_FILE.getParent());
        Files.write(REPORT_FILE, REPORT, StandardCharsets.UTF_8);
        logger.info("The report of the real database tests is in {}", REPORT_FILE.toAbsolutePath());
    }

    private static void report(String line) {
        REPORT.add(line);
        logger.info("{}", line);
    }

    /**
     * Builds the artworks as the application does for the compact key (image path, pass code, artwork number, Konami ID),
     * without the class {@link Database}, whose start would download files.
     *
     * @return the number of artworks that the application would not build either (no card type)
     */
    private static int splitCards(List<Card> realCards, List<Card> otherCards) {
        BuildResult built = computed.built();
        CardDatabaseManager.Maps maps = CardDatabaseManager.mapsFromJoin(cardInfo.cards(),
                CardDatabaseManager.konamiIdsByPasscode(built), null);
        int withoutType = 0;
        for (SourceCard source : cardInfo.cards()) {
            if (!source.facts().containsKey("type")) {
                withoutType += source.imageIds().size();
                continue;
            }
            for (int position = 0; position < source.imageIds().size(); position++) {
                Card card = new Card();
                card.setImagePath(source.imageIds().get(position));
                card.setPassCode(source.passcode());
                card.setArtNumber(String.valueOf(position + 1));
                Integer konamiId = parse(source.imageIds().get(position)) == null ? null
                        : maps.passCodeToKonamiId().get(parse(source.imageIds().get(position)));
                if (konamiId != null) {
                    card.setKonamiId(String.valueOf(konamiId));
                }
                if (CompactKeyCheck.isRealPassCode(source.passcode())) {
                    realCards.add(card);
                } else {
                    otherCards.add(card);
                }
            }
        }
        return withoutType;
    }

    private static Integer parse(String text) {
        try {
            return Integer.valueOf(text);
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    @Test
    @Order(1)
    @DisplayName("card-database.md 4 and 6: every card is in one kind of join or unjoined, and a Konami ID belongs to one card")
    void joinPartitionHolds() {
        List<String> problems = RealDatabaseFigures.invariantProblems(computed.built());

        assertEquals(List.of(), problems);
    }

    @Test
    @Order(2)
    @DisplayName("card-database.md 6: the figures of the join and of the print code table are written in the report")
    void figuresAreReported() {
        Figures figures = computed.figures();
        for (String line : RealDatabaseFigures.table(RealDatabaseFigures.SNAPSHOT_2026_12_12, figures)) {
            report(line);
        }
        report("unjoined cards (pass codes): " + computed.built().report().unjoinedPasscodes());
        report("Konami IDs reached by no card: " + computed.built().report().unreachedKonamiIds());
        report("conflicts: " + computed.built().report().conflictDetails());
        report("field/name disagreements: " + computed.built().report().fieldNameDisagreements());

        assertTrue(figures.cards() > 0, "the card file gave no card");
    }

    @Test
    @Order(3)
    @DisplayName("card-database.md 6: the figures of 12/12/2026 hold on a frozen copy of those files")
    void figuresMatchSection6OnTheFrozenFiles() {
        assumeTrue(RealDatabaseFiles.explicitFolder(), "the exact figures are imposed only on a frozen copy of the files of "
                + "12/12/2026 (-D" + RealDatabaseFiles.DIRECTORY_PROPERTY + "); the table is in " + REPORT_FILE);
        Figures figures = computed.figures();

        assertEquals(RealDatabaseFigures.SNAPSHOT_2026_12_12, figures,
                "differences: " + RealDatabaseFigures.differences(RealDatabaseFigures.SNAPSHOT_2026_12_12, figures)
                        + System.lineSeparator()
                        + String.join(System.lineSeparator(),
                        RealDatabaseFigures.table(RealDatabaseFigures.SNAPSHOT_2026_12_12, figures)));
    }

    @Test
    @Order(4)
    @DisplayName("card-database.md 6 (D3): no card with a real pass code is lost or damaged by the compact OuicheList")
    void noRealPassCodeIsLostInTheCompactKey() {
        List<Card> realCards = new ArrayList<>();
        List<Card> otherCards = new ArrayList<>();
        int withoutType = splitCards(realCards, otherCards);
        report("compact key: " + realCards.size() + " artworks with a real pass code, " + otherCards.size()
                + " with a longer identifier, " + withoutType + " artworks not built (no type)");

        List<String> problems = CompactKeyCheck.problemsOf(realCards);
        List<String> otherProblems = CompactKeyCheck.problemsOf(otherCards);
        report("compact key: " + otherProblems.size() + " problem(s) among the longer identifiers (reported, not imposed)");
        for (String problem : otherProblems.subList(0, Math.min(10, otherProblems.size()))) {
            report("  " + problem);
        }

        assertFalse(realCards.isEmpty(), "no card with a real pass code was built");
        assertEquals(List.of(), problems.subList(0, Math.min(20, problems.size())),
                problems.size() + " card(s) lost or damaged by the compact key (the first 20 are shown)");
    }

    private static List<Integer> passcodesOf(CardIndexSync.Prepared prepared) {
        return prepared.cards().stream().map(card -> Integer.valueOf(card.passcode())).toList();
    }

    @Test
    @Order(5)
    @DisplayName("card-database.md 11 Start: the index saved by one start is read back from cards.sqlite by the next, unchanged")
    void secondStartReadsTheIndexFromTheStore() throws IOException {
        Path storeFile = workFolder.resolve("restart.sqlite");
        storeFile.toFile().deleteOnExit();

        RealDatabaseRestart.Result result = RealDatabaseRestart.run(storeFile, cardInfo, nameIndexes,
                printCodeTable == null ? printCode -> null : printCodeTable, "real-files-signature");

        report("start: first start (join and save) " + result.buildMillis() + " ms, second start (read from the store) "
                + result.reloadMillis() + " ms");
        report("start: " + result.unresolvedIds() + " Konami ID(s) that no card reaches would be asked of the network");
        for (String line : RealDatabaseOpenPoints.namesPerCard(computed.built(), nameIndexes)) {
            report(line);
        }
        for (String line : RealDatabaseOpenPoints.englishNames(nameIndexes.get("en"))) {
            report(line);
        }
        for (String line : RealDatabaseOpenPoints.passcodeOrder(passcodesOf(result.built()),
                passcodesOf(result.reloaded()))) {
            report(line);
        }

        assertEquals(computed.figures().unreachedKonamiIds(), result.unresolvedIds());
        assertEquals(List.of(), result.problems());
    }

    @Test
    @Order(6)
    @DisplayName("card-database.md 11 Start: the real cards.sqlite, once saved by the application, is read without parsing a file")
    void realStoreIsReadWithoutParsing() throws IOException {
        assumeTrue(!RealDatabaseFiles.explicitFolder(), "the signature of the held files is the one of the application's own folder");
        Path copy = workFolder.resolve("real-copy").resolve("cards.sqlite");
        Files.createDirectories(copy.getParent());
        Path storeCopy = files.copyStoreInto(copy.getParent());
        assumeTrue(storeCopy != null, "no card store held: " + files.store());
        CardStore store = CardStores.open(storeCopy);
        String signature = CardIndexSync.signatureOfHeldFiles();
        assumeTrue(signature.equals(store.meta(CardIndexSync.SIGNATURE_KEY)),
                "the stored index is not the one of the files held now: start the application once so that it is saved");

        CardIndexSync.Prepared prepared = RealDatabaseRestart.readWithoutParsing(store, signature, printCodeTable);

        assertEquals(cardInfo.cards().size(), prepared.cards().size());
        report("real store: the index of " + prepared.cards().size() + " cards was read from cards.sqlite without parsing a file");
    }
}
