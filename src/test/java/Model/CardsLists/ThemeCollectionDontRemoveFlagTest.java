package Model.CardsLists;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The "don't remove" flag {@code +} of a Collection card in a {@code .ytc} file.
 *
 * <p>Spec basis: {@code decks-and-collections.md} "Known defects" (confirmed by the owner, 07/12/2026,
 * {@code [S4-75]}): the grammar of a Collection card line is {@code code[,*N][+]} followed by the
 * optional {@code |condition|rarity|tags} part; the flag must be written and read back. Rule: a
 * Collection card marked {@code +} is not counted as owned when it is once in a Deck and only one
 * copy is owned (one copy for the Deck, one for the Collection) ({@code ouichelist.md}, "General rule").</p>
 *
 * <p>Partitions. Flag: absent / present. Artwork: none / {@code *2}. Pipe part: none / condition and
 * rarity / tags only / condition, rarity and tags. Section: cards list / {@code #Not to add}. Position:
 * flagged line between unflagged lines. Save: once / twice (idempotence). OuicheList computation: flag
 * loaded from the file, and 0, 1 or 2 owned copies.</p>
 */
class ThemeCollectionDontRemoveFlagTest {

    @TempDir
    Path folder;

    private static Card card(String konamiId, String passCode) {
        Card created = new Card();
        created.setKonamiId(konamiId);
        created.setPassCode(passCode);
        created.setImagePath("img/" + konamiId + ".jpg");
        return created;
    }

    private static OwnedCardsCollection owning(Card card, int copies) {
        OwnedCardsCollection owned = new OwnedCardsCollection();
        owned.addBox("Box");
        owned.addCategoryToLastBox("Category");
        for (int i = 0; i < copies; i++) {
            owned.addCardToLastBox(new CardElement(card));
        }
        return owned;
    }

    private Path write(String fileName, List<String> lines) throws IOException {
        Path file = folder.resolve(fileName);
        Files.writeString(file, String.join("\n", lines) + "\n", StandardCharsets.UTF_8);
        return file;
    }

    private List<String> reSave(Path source) throws Exception {
        ThemeCollection loaded = new ThemeCollection(source.toString());
        Path out = Files.createDirectories(folder.resolve("out_" + System.nanoTime()));
        loaded.saveToFile(out.toString());
        return Files.readAllLines(out.resolve(loaded.getName() + ".ytc"));
    }

    // ── Round trip ──────────────────────────────────────────────────────────

    @BeforeEach
    void setUp() {
        OuicheListTestSupport.resetAll();
    }

    @AfterEach
    void tearDown() {
        OuicheListTestSupport.resetAll();
    }

    @ParameterizedTest(name = "cards list: {0}")
    @ValueSource(strings = {
            "TESTCARD1,+",
            "TESTCARD1,*2+",
            "TESTCARD1,+|NM|R",
            "TESTCARD1,*2+|NM|R",
            "TESTCARD1,+|||tagA;tagB",
            "TESTCARD1,*2+|NM|R|tagA;tagB"
    })
    @DisplayName("Flag: a flagged card line is written back as read, with every optional part")
    void flaggedLine_roundTrips(String line) throws Exception {
        Path file = write("Flag.ytc", List.of(line));

        assertEquals(List.of(line), reSave(file));
    }

    @ParameterizedTest(name = "not to add: {0}")
    @ValueSource(strings = {"TESTCARD2,+", "TESTCARD2,*2+|NM|R"})
    @DisplayName("Flag: a flagged line of #Not to add is written back as read")
    void flaggedLineInNotToAdd_roundTrips(String line) throws Exception {
        Path file = write("FlagNotAdd.ytc", List.of("TESTCARD1", "#Not to add", line));

        assertEquals(List.of("TESTCARD1", "#Not to add", line), reSave(file));
    }

    @Test
    @DisplayName("Flag: the flag stays on its own line among unflagged duplicates")
    void flaggedLineAmongDuplicates_keepsItsPosition() throws Exception {
        List<String> lines = List.of("TESTCARD1", "TESTCARD1,+", "TESTCARD1", "TESTCARD2,*2", "TESTCARD2,*2+");
        Path file = write("Mixed.ytc", lines);

        assertEquals(lines, reSave(file));
    }

    @Test
    @DisplayName("Flag: saving twice gives the same file")
    void flaggedLine_saveIsIdempotent() throws Exception {
        Path file = write("Twice.ytc", List.of("TESTCARD1,*2+|NM|R|tagA", "TESTCARD2,+"));
        Path firstSave = folder.resolve("first");
        Files.createDirectories(firstSave);
        new ThemeCollection(file.toString()).saveToFile(firstSave.toString());

        assertEquals(List.of("TESTCARD1,*2+|NM|R|tagA", "TESTCARD2,+"), reSave(firstSave.resolve("Twice.ytc")));
    }

    // ── OuicheList computation uses the loaded flag ─────────────────────────

    @Test
    @DisplayName("Flag: a card without the flag is not given one")
    void unflaggedLine_staysUnflagged() throws Exception {
        Path file = write("NoFlag.ytc", List.of("TESTCARD1", "TESTCARD2,*2|NM|R"));

        ThemeCollection loaded = new ThemeCollection(file.toString());

        assertFalse(loaded.getCardsList().get(0).getDontRemove());
        assertFalse(loaded.getCardsList().get(1).getDontRemove());
        assertEquals(List.of("TESTCARD1", "TESTCARD2,*2|NM|R"), reSave(file));
    }

    @Test
    @DisplayName("Flag: the loaded element carries the flag and the artwork")
    void flaggedLine_loadsFlagAndArtwork() throws Exception {
        Path file = write("Load.ytc", List.of("TESTCARD1,*2+|NM|R"));

        CardElement element = new ThemeCollection(file.toString()).getCardsList().get(0);

        assertTrue(element.getDontRemove());
        assertTrue(element.getSpecificArtwork());
        assertEquals(2, element.getArtwork());
        assertEquals(CardCondition.NEAR_MINT, element.getCondition());
        assertEquals(CardRarity.RARE, element.getRarity());
    }

    /**
     * Loads a Collection holding one card line, gives the loaded element a card the computation can
     * key on (the test database does not know {@code TESTCARD1}), keeping the flag read from the file,
     * and links a Deck that holds the same card once.
     */
    private DecksAndCollectionsList collectionFromFile(String line, Card realCard) throws Exception {
        Path file = write("Computation.ytc", List.of(line));
        ThemeCollection loaded = new ThemeCollection(file.toString());
        loaded.getCardsList().get(0).setCard(realCard);
        loaded.setConnectToWholeCollection(false);

        Deck deck = new Deck();
        deck.setName("Deck");
        deck.getMainDeck().add(new CardElement(realCard));
        List<List<Deck>> groups = new ArrayList<>();
        groups.add(new ArrayList<>(List.of(deck)));
        loaded.setLinkedDecks(groups);

        DecksAndCollectionsList decks = new DecksAndCollectionsList();
        decks.addCollection(loaded);
        return decks;
    }

    @Test
    @DisplayName("Computation: flagged card in the file, once in a Deck, one owned copy: missing once")
    void flaggedCard_oneCopy_isMissingOnce() throws Exception {
        Card cardA = card("KID-DR1", "7001");

        OuicheList.createOuicheList(owning(cardA, 1), collectionFromFile("TESTCARD1,+", cardA));

        assertEquals(1, OuicheList.getMaOuicheListCounts().values().stream().mapToInt(Integer::intValue).sum());
    }

    @Test
    @DisplayName("Computation: flagged card in the file, once in a Deck, two owned copies: nothing missing")
    void flaggedCard_twoCopies_nothingMissing() throws Exception {
        Card cardA = card("KID-DR2", "7002");

        OuicheList.createOuicheList(owning(cardA, 2), collectionFromFile("TESTCARD1,+", cardA));

        assertTrue(OuicheList.getMaOuicheListCounts().isEmpty());
    }

    @Test
    @DisplayName("Computation: control, same card without the flag, one owned copy: nothing missing")
    void unflaggedCard_oneCopy_nothingMissing() throws Exception {
        Card cardA = card("KID-DR3", "7003");

        OuicheList.createOuicheList(owning(cardA, 1), collectionFromFile("TESTCARD1", cardA));

        assertTrue(OuicheList.getMaOuicheListCounts().isEmpty());
    }
}
