package Model.CardsLists;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The OuicheList mobile file: structure, values and write behaviour.
 *
 * <p>Spec basis: {@code docs/spec/mobile-export.md} sections 2 to 4 (contract of the
 * mobile export, DRAFT 5).
 */
public class OuicheListMobileExporterTest {

    private static final Instant EXPORTED_AT = Instant.parse("2026-12-03T18:30:00.789Z");

    private static Card card(String konamiId, String passCode, String imagePath) {
        Card created = new Card();
        created.setKonamiId(konamiId);
        created.setPassCode(passCode);
        created.setImagePath(imagePath);
        return created;
    }

    private static CardElement slot(Card card, CardCondition condition, CardRarity rarity) {
        CardElement element = new CardElement(card);
        element.setCondition(condition);
        element.setRarity(rarity);
        return element;
    }

    private static OwnedCardsCollection owning(CardElement... copies) {
        OwnedCardsCollection owned = new OwnedCardsCollection();
        owned.addBox("Box");
        owned.addCategoryToLastBox("Category");
        for (CardElement copy : copies) {
            owned.addCardToLastBox(copy);
        }
        return owned;
    }

    private static Deck deck(String name, CardElement... mainDeckSlots) {
        Deck created = new Deck();
        created.setName(name);
        for (CardElement mainDeckSlot : mainDeckSlots) {
            created.getMainDeck().add(mainDeckSlot);
        }
        return created;
    }

    private static OuicheListMobileExporter.MobileExport build() {
        return OuicheListMobileExporter.build(EXPORTED_AT, UnaryOperator.identity());
    }

    private static JSONObject parse(OuicheListMobileExporter.MobileExport export) {
        return new JSONObject(export.content());
    }

    @BeforeEach
    void setUp() {
        OuicheListTestSupport.resetAll();
    }

    @AfterEach
    void tearDown() {
        OuicheListTestSupport.resetAll();
    }

    @Test
    void build_beforeTheOuicheListIsComputed_isRefused() {
        OuicheList.setMaOuicheList(null);

        assertThrows(IllegalStateException.class, OuicheListMobileExporterTest::build);
    }

    @Test
    void build_nothingWanted_writesAValidFileWithoutEntries() throws Exception {
        OuicheList.createOuicheList(owning(), new DecksAndCollectionsList());

        OuicheListMobileExporter.MobileExport export = build();
        JSONObject json = parse(export);

        assertEquals("pot-of-greed-ouichelist-mobile", json.getString("format"));
        assertEquals(1, json.getInt("format_version"));
        assertEquals("2026-12-03T18:30:00Z", json.getString("exported_at"));
        assertEquals(0, json.getInt("skipped_without_passcode"));
        assertEquals(0, json.getJSONArray("entries").length());
        assertEquals(0, export.entryCount());
    }

    @Test
    void build_missingAndSubstandardLines_carryTheContractFields() throws Exception {
        Card zombie = card("KID-A", "00000901", "img/a.jpg");
        Card plain = card("KID-B", "902", "img/b.jpg");
        Card edition = card("KID-C", "903", "img/c2.jpg");
        edition.setPrintCode("LOB-EN005");
        edition.setArtNumber("2");

        DecksAndCollectionsList decks = new DecksAndCollectionsList();
        decks.addDeck(deck("Zombie Deck", slot(zombie, CardCondition.NEAR_MINT, null)));
        ThemeCollection collection = new ThemeCollection();
        collection.setName("Spellcasters");
        collection.setCardsList(new ArrayList<>(List.of(
                slot(plain, null, null),
                slot(edition, CardCondition.EXCELLENT, null))));
        decks.addCollection(collection);

        CardElement ownedZombie = slot(zombie, CardCondition.PLAYED, CardRarity.COMMON);
        OuicheList.createOuicheList(owning(ownedZombie), decks);

        OuicheListMobileExporter.MobileExport export = build();
        JSONArray entries = parse(export).getJSONArray("entries");

        assertEquals(3, entries.length());
        assertEquals(3, export.entryCount());

        JSONObject plainEntry = entries.getJSONObject(0);
        assertEquals("902", plainEntry.getString("passcode"));
        assertTrue(plainEntry.isNull("print_code"));
        assertTrue(plainEntry.isNull("artwork"));
        assertEquals(1, plainEntry.getInt("count"));
        assertTrue(plainEntry.isNull("condition"));
        assertTrue(plainEntry.isNull("rarity"));
        assertEquals("missing", plainEntry.getString("status"));
        assertFalse(plainEntry.has("owned"));
        JSONObject plainOrigin = plainEntry.getJSONArray("origins").getJSONObject(0);
        assertEquals("Spellcasters", plainOrigin.getString("collection"));
        assertTrue(plainOrigin.isNull("deck"));

        JSONObject editionEntry = entries.getJSONObject(1);
        assertEquals("903", editionEntry.getString("passcode"));
        assertEquals("LOB-EN005", editionEntry.getString("print_code"));
        assertEquals(2, editionEntry.getInt("artwork"));
        assertEquals("EX", editionEntry.getString("condition"));

        JSONObject substandardEntry = entries.getJSONObject(2);
        assertEquals("901", substandardEntry.getString("passcode"));
        assertEquals("substandard", substandardEntry.getString("status"));
        assertEquals("NM", substandardEntry.getString("condition"));
        assertTrue(substandardEntry.isNull("rarity"));
        JSONObject owned = substandardEntry.getJSONArray("owned").getJSONObject(0);
        assertEquals("PL", owned.getString("condition"));
        assertEquals("C", owned.getString("rarity"));
        JSONObject deckOrigin = substandardEntry.getJSONArray("origins").getJSONObject(0);
        assertTrue(deckOrigin.isNull("collection"));
        assertEquals("Zombie Deck", deckOrigin.getString("deck"));
    }

    @Test
    void build_globalCollectionSubstandardLine_exportsWantedAndOwnedValues() throws Exception {
        Card fiend = card("KID-A", "901", "img/a.jpg");
        ThemeCollection globalCollection = new ThemeCollection();
        globalCollection.setName("Fiends");
        globalCollection.setGlobal(true);
        globalCollection.setCardsList(new ArrayList<>(List.of(slot(fiend, CardCondition.NEAR_MINT, CardRarity.ULTRA_RARE))));
        DecksAndCollectionsList decks = new DecksAndCollectionsList();
        decks.addCollection(globalCollection);

        OuicheList.createOuicheList(owning(slot(fiend, CardCondition.EXCELLENT, null)), decks);

        JSONObject entry = parse(build())
                .getJSONArray("entries").getJSONObject(0);
        assertEquals("substandard", entry.getString("status"));
        assertEquals("NM", entry.getString("condition"));
        assertEquals("UR", entry.getString("rarity"));
        JSONObject owned = entry.getJSONArray("owned").getJSONObject(0);
        assertEquals("EX", owned.getString("condition"));
        assertTrue(owned.isNull("rarity"));
        assertEquals("Fiends", entry.getJSONArray("origins").getJSONObject(0).getString("collection"));
    }

    @Test
    void build_compactKeysDifferingOnlyByImagePath_areMergedAndCountsAdded() throws Exception {
        Card firstImage = card("KID-A", "901", "img/a-first.jpg");
        Card secondImage = card("KID-A", "901", "img/a-second.jpg");
        DecksAndCollectionsList decks = new DecksAndCollectionsList();
        decks.addDeck(deck("Deck One", slot(firstImage, null, null)));
        decks.addDeck(deck("Deck Two", slot(secondImage, null, null)));

        OuicheList.createOuicheList(owning(), decks);

        JSONArray entries = parse(build()).getJSONArray("entries");
        assertEquals(1, entries.length());
        assertEquals(2, entries.getJSONObject(0).getInt("count"));
        assertEquals(2, entries.getJSONObject(0).getJSONArray("origins").length());
    }

    @Test
    void build_cardWithoutUsablePasscode_isSkippedAndItsCopiesCounted() throws Exception {
        Card noPasscode = card("KID-A", null, "img/a.jpg");
        Card zeroPasscode = card("KID-B", "000", "img/b.jpg");
        Card letters = card("KID-C", "12A4", "img/c.jpg");
        DecksAndCollectionsList decks = new DecksAndCollectionsList();
        decks.addDeck(deck("Deck", slot(noPasscode, null, null), slot(noPasscode, null, null),
                slot(zeroPasscode, null, null), slot(letters, null, null)));

        OuicheList.createOuicheList(owning(), decks);

        OuicheListMobileExporter.MobileExport export = build();
        assertEquals(0, export.entryCount());
        assertEquals(4, export.skippedWithoutPasscode());
        assertEquals(4, parse(export).getInt("skipped_without_passcode"));
    }

    @Test
    void build_substandardSlotWithoutRememberedCopy_hasAnEmptyOwnedArray() throws Exception {
        Card zombie = card("KID-A", "901", "img/a.jpg");
        CardElement unknownMatch = slot(zombie, CardCondition.NEAR_MINT, null);
        Deck detailedDeck = deck("D1", unknownMatch);
        DecksAndCollectionsList detailed = new DecksAndCollectionsList();
        detailed.addDeck(detailedDeck);
        OuicheList.setDetailedOuicheList(detailed);
        unknownMatch.setOwnershipStatus(OwnershipStatus.OWNED_SUBSTANDARD);
        OuicheList.buildCompactMapForStatus(OwnershipStatus.OWNED_SUBSTANDARD,
                OuicheList.getMaOuicheListSubstandard(), OuicheList.getMaOuicheListSubstandardCounts());

        JSONObject entry = parse(build())
                .getJSONArray("entries").getJSONObject(0);

        assertEquals("substandard", entry.getString("status"));
        assertEquals(0, entry.getJSONArray("owned").length());
    }

    @Test
    void build_namesWithQuotesAndAccents_areEscaped() throws Exception {
        Card zombie = card("KID-A", "901", "img/a.jpg");
        DecksAndCollectionsList decks = new DecksAndCollectionsList();
        decks.addDeck(deck("Dé\"ck \\ n°1", slot(zombie, null, null)));

        OuicheList.createOuicheList(owning(), decks);

        JSONObject origin = parse(build())
                .getJSONArray("entries").getJSONObject(0).getJSONArray("origins").getJSONObject(0);
        assertEquals("Dé\"ck \\ n°1", origin.getString("deck"));
    }

    @Test
    void write_createsTheFileCompletelyAndLeavesNoTemporaryFile(@TempDir Path folder) throws Exception {
        Card zombie = card("KID-A", "901", "img/a.jpg");
        DecksAndCollectionsList decks = new DecksAndCollectionsList();
        decks.addDeck(deck("Deck", slot(zombie, null, null)));
        OuicheList.createOuicheList(owning(), decks);
        Path target = folder.resolve("sub").resolve(OuicheListMobileExporter.defaultFileName(LocalDate.of(2026, 12, 4)));
        Files.createDirectories(target.getParent());
        Files.writeString(target, "old content");

        OuicheListMobileExporter.MobileExport export = OuicheListMobileExporter.write(target, EXPORTED_AT, UnaryOperator.identity());

        assertEquals("OuicheListMobile_2026-12-04.txt", target.getFileName().toString());
        assertEquals(export.content(), Files.readString(target, StandardCharsets.UTF_8));
        assertEquals(1, new JSONObject(Files.readString(target)).getJSONArray("entries").length());
        try (var listing = Files.list(target.getParent())) {
            assertEquals(1, listing.count());
        }
    }

    @Test
    void write_beforeTheOuicheListIsComputed_writesNothing(@TempDir Path folder) {
        OuicheList.setMaOuicheList(null);
        Path target = folder.resolve("OuicheListMobile.txt");

        assertThrows(IllegalStateException.class, () -> OuicheListMobileExporter.write(target, EXPORTED_AT, UnaryOperator.identity()));

        assertFalse(Files.exists(target));
    }

    @Test
    void build_missingAndSubstandardCopiesOfTheSameWantedCard_areOneEntry() throws Exception {
        Card cell = card("KID-D", "34541863", "img/d.jpg");
        Deck cellDeck = deck("Cell Deck", slot(cell, CardCondition.NEAR_MINT, null),
                slot(cell, CardCondition.NEAR_MINT, null), slot(cell, CardCondition.NEAR_MINT, null));
        DecksAndCollectionsList decks = new DecksAndCollectionsList();
        decks.addDeck(cellDeck);

        OuicheList.createOuicheList(owning(slot(cell, CardCondition.PLAYED, CardRarity.COMMON),
                slot(cell, CardCondition.EXCELLENT, null)), decks);

        JSONArray entries = parse(build()).getJSONArray("entries");
        assertEquals(1, entries.length());
        JSONObject entry = entries.getJSONObject(0);
        assertEquals(3, entry.getInt("count"));
        assertEquals("missing", entry.getString("status"),
                "one copy is not owned at all, so the line is still missing");
        assertEquals(2, entry.getJSONArray("owned").length(),
                "the two lower quality owned copies are still listed");
    }

    @Test
    void build_everyWantedCopyCoveredByALowerQualityCopy_isSubstandard() throws Exception {
        Card cell = card("KID-D", "34541863", "img/d.jpg");
        DecksAndCollectionsList decks = new DecksAndCollectionsList();
        decks.addDeck(deck("Cell Deck", slot(cell, CardCondition.NEAR_MINT, null)));

        OuicheList.createOuicheList(owning(slot(cell, CardCondition.PLAYED, null)), decks);

        JSONObject entry = parse(build()).getJSONArray("entries").getJSONObject(0);
        assertEquals("substandard", entry.getString("status"));
        assertEquals(1, entry.getJSONArray("owned").length());
    }

    @Test
    void build_sameWantedValuesInTwoPlaces_areOneEntryWithBothOrigins() throws Exception {
        Card zombie = card("KID-A", "901", "img/a.jpg");
        DecksAndCollectionsList decks = new DecksAndCollectionsList();
        decks.addDeck(deck("Deck One", slot(zombie, null, null)));
        ThemeCollection collection = new ThemeCollection();
        collection.setName("Zombies");
        collection.setCardsList(new ArrayList<>(List.of(slot(zombie, null, null))));
        decks.addCollection(collection);

        OuicheList.createOuicheList(owning(), decks);

        JSONArray entries = parse(build()).getJSONArray("entries");
        assertEquals(1, entries.length());
        assertEquals(2, entries.getJSONObject(0).getJSONArray("origins").length());
    }

    @Test
    void build_artworkVariantsOfACard_areWrittenUnderTheBasePassCodeWithTheirArtwork() throws Exception {
        Card firstArtwork = card("KID-A", "900", "img/a1.jpg");
        Card secondArtwork = card("KID-A", "902", "img/a2.jpg");
        secondArtwork.setArtNumber("2");
        DecksAndCollectionsList decks = new DecksAndCollectionsList();
        decks.addDeck(deck("Deck", slot(firstArtwork, null, null), slot(secondArtwork, null, null)));
        OuicheList.createOuicheList(owning(), decks);

        OuicheListMobileExporter.MobileExport export = OuicheListMobileExporter.build(EXPORTED_AT,
                passCode -> "902".equals(passCode) ? "900" : passCode);

        JSONArray entries = parse(export).getJSONArray("entries");
        assertEquals(2, entries.length());
        assertEquals("900", entries.getJSONObject(0).getString("passcode"));
        assertTrue(entries.getJSONObject(0).isNull("artwork"));
        assertEquals("900", entries.getJSONObject(1).getString("passcode"));
        assertEquals(2, entries.getJSONObject(1).getInt("artwork"));
    }

    @Test
    void build_skippedCards_areListedWithTheReasonAndWhereTheyAreWanted() throws Exception {
        Card printCodeOnly = new Card();
        printCodeOnly.setPrintCode("NEW-EN001");
        printCodeOnly.setImagePath("img/p.jpg");
        Card konamiIdOnly = new Card();
        konamiIdOnly.setKonamiId("12345");
        konamiIdOnly.setImagePath("img/k.jpg");
        Card badPasscode = card("KID-C", "12A4", "img/c.jpg");
        DecksAndCollectionsList decks = new DecksAndCollectionsList();
        decks.addDeck(deck("Deck One", slot(printCodeOnly, null, null), slot(printCodeOnly, null, null),
                slot(konamiIdOnly, null, null), slot(badPasscode, null, null)));
        OuicheList.createOuicheList(owning(), decks);

        OuicheListMobileExporter.MobileExport export = build();

        assertEquals(4, export.skippedWithoutPasscode());
        assertEquals(3, export.skippedCards().size());
        OuicheListMobileExporter.SkippedCard first = export.skippedCards().get(0);
        assertEquals("print code not found in the database", first.reason());
        assertEquals("NEW-EN001", first.name());
        assertEquals(2, first.count());
        assertEquals(List.of("Deck One"), first.origins());
        assertEquals("Konami ID has no passcode in the database", export.skippedCards().get(1).reason());
        assertEquals("passcode is not a positive number", export.skippedCards().get(2).reason());
        assertTrue(first.describe().contains("printCode=NEW-EN001"));
    }
}
