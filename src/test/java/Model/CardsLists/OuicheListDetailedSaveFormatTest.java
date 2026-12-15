package Model.CardsLists;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The saved detailed OuicheList, format 2 ({@code ouichelist.md}, points to validate n° 4, {@code [S4-79]},
 * {@code [S4-80]}): the file carries everything the loaded list needs to be used instead of a regeneration.
 * Decisions of the owner (11/12/2026): the detailed list is saved with the wanted condition, rarity and tags
 * of each slot and its substandard state; the flag {@code S} replaces {@code O} for an owned copy that fails the
 * requirement and the owned copy's condition and rarity are two extra fields after the tags
 * ({@code code,SD|NM|R||PL|C}). Proposals of the author, {@code [CONFIRM]}: the first line
 * {@code #OuicheList format 3}, the sections {@code #main}, {@code #extra}, {@code !side} of a deck, the line
 * {@code ##} between two groups of linked decks, {@code #Global} under a Global Collection's header (the old {@code #Loose} is still read).
 *
 * <p>Partitions. Slot: missing / owned / substandard with both owned values / with one / with none; flags
 * {@code D}, {@code +}, {@code *N}; wanted condition, rarity and tags set or not. Deck: main only / main, extra
 * and side / only side; linked groups: one / two / none; Collection: normal / Global / legacy Loose marker / own cards only; standalone
 * Decks. Reader: complete load ({@code loadSavedOuicheList}) / file of the old format / newer version /
 * blank lines / accents / no {@code #Available} section (not complete) / unused cards (none, some) kept and not read as
 * slots; compact lists rebuilt from the detailed list (missing and substandard). Legacy
 * import ({@code importOuicheList}, the Friend's Collection Load): reads the new file, keeps wanted cards only
 * (a substandard slot is still a wanted card), never reads a section marker as a card. Save: complete or not
 * at all, replaces an existing file.</p>
 */
class OuicheListDetailedSaveFormatTest {

    private static final String MARKER = "#OuicheList format 3";

    @TempDir
    Path folder;

    private static Deck deck(String name, List<String> main, List<String> extra, List<String> side) throws Exception {
        Deck deck = new Deck();
        deck.setName(name);
        for (String code : main) {
            deck.getMainDeck().add(new CardElement(code));
        }
        for (String code : extra) {
            deck.getExtraDeck().add(new CardElement(code));
        }
        for (String code : side) {
            deck.getSideDeck().add(new CardElement(code));
        }
        return deck;
    }

    private static Deck mainOnly(String name, String... codes) throws Exception {
        return deck(name, List.of(codes), List.of(), List.of());
    }

    private static ThemeCollection collection(String name, boolean global, String... ownCards) throws Exception {
        ThemeCollection collection = new ThemeCollection();
        collection.setName(name);
        collection.setGlobal(global);
        for (String code : ownCards) {
            collection.getCardsList().add(new CardElement(code));
        }
        return collection;
    }

    private static void group(ThemeCollection collection, Deck... decks) {
        List<List<Deck>> groups = new ArrayList<>(collection.getLinkedDecks());
        groups.add(new ArrayList<>(List.of(decks)));
        collection.setLinkedDecks(groups);
    }

    private static DecksAndCollectionsList fullExample() throws Exception {
        ThemeCollection hero = collection("Hero", false, "TESTCARD1,*2+|NM|R|tagA;tagB", "TESTCARD2,O|EX|SR");
        Deck deckA = deck("Deck A", List.of("TESTCARD3", "TESTCARD4,OD", "TESTCARD5,SD|NM|R||PL|C"),
                List.of("TESTCARD6"), List.of("TESTCARD7,S|||PL"));
        Deck deckB = mainOnly("Deck B", "TESTCARD8");
        Deck deckC = deck("Deck C", List.of(), List.of(), List.of("TESTCARD9"));
        group(hero, deckA, deckB);
        group(hero, deckC);
        ThemeCollection globalCollection = collection("Dino", true, "TESTCARD1");
        DecksAndCollectionsList detailed = new DecksAndCollectionsList();
        detailed.addCollection(hero);
        detailed.addCollection(globalCollection);
        detailed.addDeck(deck("Solo", List.of("TESTCARD2"), List.of("TESTCARD10"), List.of()));
        return detailed;
    }

    private static void assertNotEquals(Object unexpected, Object actual) {
        org.junit.jupiter.api.Assertions.assertNotEquals(unexpected, actual);
    }

    @BeforeEach
    void reset() {
        OuicheListTestSupport.resetAll();
    }

    @AfterEach
    void cleanUp() {
        OuicheListTestSupport.resetAll();
    }

    private Path save(DecksAndCollectionsList detailed, String fileName) throws Exception {
        OuicheList.setDetailedOuicheList(detailed);
        Path file = folder.resolve(fileName);
        OuicheListIO.ouicheListSave(file.toString());
        return file;
    }

    private List<String> lines(Path file) throws Exception {
        return Files.readAllLines(file, StandardCharsets.UTF_8);
    }

    // ── Written file ────────────────────────────────────────────────────────

    /**
     * Saves, loads with the complete reader, saves again, and returns the two files' lines.
     */
    private List<List<String>> saveLoadSave(DecksAndCollectionsList detailed) throws Exception {
        Path first = save(detailed, "first.txt");
        assertTrue(OuicheListIO.loadSavedOuicheList(first.toString()), "the file is read");
        Path second = folder.resolve("second.txt");
        OuicheListIO.ouicheListSave(second.toString());
        return List.of(lines(first), lines(second));
    }

    @Test
    @DisplayName("Save: first line is the format marker, then Collection, groups, sections, own cards, standalone Decks")
    void save_layout() throws Exception {
        Path file = save(fullExample(), "layout.txt");

        List<String> written = lines(file);

        assertEquals(MARKER, written.get(0));
        int hero = written.indexOf("===Hero========");
        int dino = written.indexOf("===Dino========");
        assertTrue(hero > 0 && dino > hero);
        assertEquals("---Deck A------------", written.get(hero + 1));
        assertEquals(List.of("#main", "TESTCARD3", "TESTCARD4,OD", "TESTCARD5,SD|NM|R||PL|C",
                        "#extra", "TESTCARD6", "!side", "TESTCARD7,S|||PL"),
                written.subList(hero + 2, hero + 10));
        assertEquals(List.of("---Deck B------------", "#main", "TESTCARD8", "##", "---Deck C------------", "!side",
                        "TESTCARD9"),
                written.subList(hero + 10, hero + 17));
        assertEquals("#Global", written.get(dino + 1));
        assertEquals("===Decks===============", written.get(written.indexOf("#Available") - 6));
    }

    @Test
    @DisplayName("Save: flags, artwork, wanted condition, rarity and tags of a slot are written")
    void save_slotLines() throws Exception {
        Path file = save(fullExample(), "slots.txt");

        List<String> written = lines(file);

        assertTrue(written.contains("TESTCARD1,*2+|NM|R|tagA;tagB"));
        assertTrue(written.contains("TESTCARD2,O|EX|SR"));
    }

    @Test
    @DisplayName("Save: a substandard slot is written with S and the owned copy's condition and rarity")
    void save_substandardSlot() throws Exception {
        CardElement slot = new CardElement("TESTCARD5,SD|NM|R");
        CardElement owned = new CardElement("TESTCARD5");
        owned.setCondition(CardCondition.fromCode("PL"));
        owned.setRarity(CardRarity.fromCode("C"));
        slot.setMatchedOwnedCopy(owned);
        Deck deck = new Deck();
        deck.setName("D");
        deck.getMainDeck().add(slot);
        DecksAndCollectionsList detailed = new DecksAndCollectionsList();
        detailed.addDeck(deck);

        assertTrue(lines(save(detailed, "sub.txt")).contains("TESTCARD5,SD|NM|R||PL|C"));
    }

    @Test
    @DisplayName("Save: complete or not at all, an existing file is replaced, no temporary file is left")
    void save_isAtomic() throws Exception {
        Path file = folder.resolve("existing.txt");
        Files.writeString(file, "old");
        OuicheList.setDetailedOuicheList(fullExample());

        OuicheListIO.ouicheListSave(file.toString());

        assertEquals(MARKER, lines(file).get(0));
        assertFalse(Files.exists(folder.resolve("existing.txt.tmp")));
    }

    // ── Complete reader ─────────────────────────────────────────────────────

    @Test
    @DisplayName("Save: an empty detailed list is still a valid file")
    void save_emptyList() throws Exception {
        Path file = save(new DecksAndCollectionsList(), "empty.txt");

        assertTrue(OuicheListIO.loadSavedOuicheList(file.toString()));
        assertTrue(OuicheList.getDetailedOuicheList().getCollections().isEmpty());
        assertTrue(OuicheList.getDetailedOuicheList().getDecks().isEmpty());
    }

    @Test
    @DisplayName("Load: saving again after loading gives the same file (nothing lost, nothing added)")
    void load_isIdempotent() throws Exception {
        List<List<String>> files = saveLoadSave(fullExample());

        assertEquals(files.get(0), files.get(1));
    }

    @Test
    @DisplayName("Load: statuses, owned copy values, wanted condition and rarity come back on the slots")
    void load_slotStates() throws Exception {
        saveLoadSave(fullExample());
        Deck deckA = OuicheList.getDetailedOuicheList().getCollections().get(0).getLinkedDecks().get(0).get(0);

        CardElement owned = deckA.getMainDeck().get(1);
        CardElement substandard = deckA.getMainDeck().get(2);
        CardElement missing = deckA.getMainDeck().get(0);

        assertEquals(OwnershipStatus.OWNED, owned.getOwnershipStatus());
        assertTrue(owned.getIsInDeck());
        assertEquals(OwnershipStatus.MISSING, missing.getOwnershipStatus());
        assertEquals(OwnershipStatus.OWNED_SUBSTANDARD, substandard.getOwnershipStatus());
        assertEquals(CardCondition.fromCode("NM"), substandard.getCondition());
        assertEquals(CardRarity.fromCode("R"), substandard.getRarity());
        assertNotNull(substandard.getMatchedOwnedCopy());
        assertEquals(CardCondition.fromCode("PL"), substandard.getMatchedOwnedCopy().getCondition());
        assertEquals(CardRarity.fromCode("C"), substandard.getMatchedOwnedCopy().getRarity());
        assertNull(missing.getMatchedOwnedCopy());
    }

    @Test
    @DisplayName("Load: the legacy #Loose marker under a Collection header still makes it Global")
    void load_legacyLooseMarker_makesCollectionGlobal() throws Exception {
        Path file = folder.resolve("legacy.txt");
        Files.write(file, List.of(MARKER, "===C========", "#Loose", "---Collection----------", "TESTCARD1", "#Available"));

        assertTrue(OuicheListIO.loadSavedOuicheList(file.toString()));

        assertTrue(OuicheList.getDetailedOuicheList().getCollections().get(0).isGlobal());
        assertEquals(1, OuicheList.getDetailedOuicheList().getCollections().get(0).getCardsList().size());
    }

    @Test
    @DisplayName("Load: a substandard slot with no owned value written has no remembered owned copy")
    void load_substandardWithoutOwnedValues() throws Exception {
        Path file = folder.resolve("noowned.txt");
        Files.write(file, List.of(MARKER, "===C========", "---Collection----------", "TESTCARD1,S|NM|R", "#Available"));

        assertTrue(OuicheListIO.loadSavedOuicheList(file.toString()));

        CardElement slot = OuicheList.getDetailedOuicheList().getCollections().get(0).getCardsList().get(0);
        assertEquals(OwnershipStatus.OWNED_SUBSTANDARD, slot.getOwnershipStatus());
        assertNull(slot.getMatchedOwnedCopy());
    }

    @Test
    @DisplayName("Load: deck sections, groups of linked decks, own cards, Global flag and standalone Decks come back")
    void load_structure() throws Exception {
        saveLoadSave(fullExample());
        DecksAndCollectionsList loaded = OuicheList.getDetailedOuicheList();
        ThemeCollection hero = loaded.getCollections().get(0);
        ThemeCollection dino = loaded.getCollections().get(1);

        assertEquals(2, hero.getLinkedDecks().size());
        assertEquals(2, hero.getLinkedDecks().get(0).size());
        assertEquals("Deck C", hero.getLinkedDecks().get(1).get(0).getName());
        assertEquals(1, hero.getLinkedDecks().get(0).get(0).getExtraDeck().size());
        assertEquals(1, hero.getLinkedDecks().get(0).get(0).getSideDeck().size());
        assertEquals(1, hero.getLinkedDecks().get(1).get(0).getSideDeck().size());
        assertEquals(0, hero.getLinkedDecks().get(1).get(0).getMainDeck().size());
        assertEquals(2, hero.getCardsList().size());
        assertTrue(dino.isGlobal());
        assertFalse(hero.isGlobal());
        assertEquals("Solo", loaded.getDecks().get(0).getName());
        assertEquals(1, loaded.getDecks().get(0).getExtraDeck().size());
    }

    @Test
    @DisplayName("Load: the compact lists are rebuilt from the detailed list, missing and substandard apart")
    void load_compactListsRebuilt() throws Exception {
        saveLoadSave(fullExample());

        int missingTotal = OuicheList.getMaOuicheListCounts().values().stream().mapToInt(Integer::intValue).sum();
        int substandardTotal = OuicheList.getMaOuicheListSubstandardCounts().values().stream()
                .mapToInt(Integer::intValue).sum();

        assertTrue(missingTotal > 0);
        assertEquals(2, substandardTotal, "TESTCARD5 and TESTCARD7 are the two substandard slots");
    }

    @Test
    @DisplayName("Load: accents and spaces in names, blank lines between lines")
    void load_namesAndBlankLines() throws Exception {
        Path file = folder.resolve("names.txt");
        Files.write(file, List.of(MARKER, "", "===Ça marche========", "", "---Dé luxe------------", "#main",
                "", "TESTCARD1", "#Available"), StandardCharsets.UTF_8);

        assertTrue(OuicheListIO.loadSavedOuicheList(file.toString()));

        ThemeCollection loaded = OuicheList.getDetailedOuicheList().getCollections().get(0);
        assertEquals("Ça marche", loaded.getName());
        assertEquals("Dé luxe", loaded.getLinkedDecks().get(0).get(0).getName());
        assertEquals(1, loaded.getLinkedDecks().get(0).get(0).getMainDeck().size());
    }

    // ── Legacy import (Friend's Collection tab, Load) ───────────────────────

    @Test
    @DisplayName("Load: a file of the old format, or of a newer one, is not used and nothing is replaced")
    void load_refusesOtherFormats() throws Exception {
        OuicheList.setDetailedOuicheList(fullExample());
        Path old = folder.resolve("old.txt");
        Files.write(old, List.of("===Hero========", "---Collection----------", "TESTCARD1"));
        Path newer = folder.resolve("newer.txt");
        Files.write(newer, List.of("#OuicheList format 3", "===Hero========"));
        Path missing = folder.resolve("absent.txt");

        assertFalse(OuicheListIO.loadSavedOuicheList(old.toString()));
        assertFalse(OuicheListIO.loadSavedOuicheList(newer.toString()));
        assertFalse(OuicheListIO.loadSavedOuicheList(missing.toString()));
        assertEquals(2, OuicheList.getDetailedOuicheList().getCollections().size());
    }

    // ── "Available cards" (the #Available section) ─────────────────────────────

    @Test
    @DisplayName("Legacy import: reads the new file, keeps wanted cards (a substandard slot is still wanted), "
            + "never reads a marker as a card")
    void legacyImport_readsTheNewFile() throws Exception {
        Path file = save(fullExample(), "friend.txt");

        OuicheListIO.importOuicheList(file.toString());

        ThemeCollection hero = OuicheList.getDetailedOuicheList().getCollections().get(0);
        List<String> cards = new ArrayList<>();
        for (List<Deck> group : hero.getLinkedDecks()) {
            for (Deck deck : group) {
                for (CardElement card : deck.toList()) {
                    cards.add(card.toString());
                }
            }
        }
        assertFalse(cards.stream().anyMatch(line -> line.startsWith("#") || line.startsWith("!")));
        assertTrue(cards.contains("TESTCARD3"));
        assertFalse(cards.contains("TESTCARD4,OD"), "an owned card is not a wanted card");
        assertTrue(cards.stream().anyMatch(line -> line.startsWith("TESTCARD5")), "a substandard slot is still wanted");
        for (CardElement card : hero.getCardsList()) {
            assertNotEquals(OwnershipStatus.OWNED_SUBSTANDARD, card.getOwnershipStatus());
        }
    }

    @Test
    @DisplayName("Save: the Available cards are the last section, after the standalone Decks")
    void save_unusedSectionIsLast() throws Exception {
        OuicheList.setUnusedCards(new ArrayList<>(List.of(new CardElement("TESTCARD20,O|NM|R"),
                new CardElement("TESTCARD21,O"))));

        List<String> written = lines(save(fullExample(), "unused.txt"));

        int unused = written.indexOf("#Available");
        assertTrue(unused > written.indexOf("===Decks==============="));
        assertEquals(List.of("#Available", "TESTCARD20,O|NM|R", "TESTCARD21,O"), written.subList(unused, written.size()));
    }

    @Test
    @DisplayName("Load: the Available cards come back (so an owned card removed later can be given back), "
            + "and are not read as slots")
    void load_unusedCardsComeBack() throws Exception {
        OuicheList.setUnusedCards(new ArrayList<>(List.of(new CardElement("TESTCARD20,O|NM|R"),
                new CardElement("TESTCARD21,O"))));
        Path file = save(fullExample(), "unused.txt");
        OuicheList.setUnusedCards(new ArrayList<>());

        assertTrue(OuicheListIO.loadSavedOuicheList(file.toString()));

        assertEquals(2, OuicheList.getUnusedCards().size());
        assertEquals("TESTCARD20,O|NM|R", OuicheList.getUnusedCards().get(0).toOuicheListLine());
        List<String> everySlot = new ArrayList<>();
        for (CardElement card : OuicheList.getDetailedOuicheList().toList()) {
            everySlot.add(card.toOuicheListLine());
        }
        assertFalse(everySlot.contains("TESTCARD20,O|NM|R"));
    }

    @Test
    @DisplayName("Load: a file without the #Available section is not complete: not used, nothing replaced")
    void load_withoutUnusedSectionIsRefused() throws Exception {
        OuicheList.setDetailedOuicheList(fullExample());
        Path file = folder.resolve("nounused.txt");
        Files.write(file, List.of(MARKER, "===C========", "---Collection----------", "TESTCARD1"));

        assertFalse(OuicheListIO.loadSavedOuicheList(file.toString()));
        assertEquals(2, OuicheList.getDetailedOuicheList().getCollections().size());
    }

    @Test
    @DisplayName("Legacy import: the Available cards are not read as wanted cards")
    void legacyImport_ignoresTheUnusedSection() throws Exception {
        OuicheList.setUnusedCards(new ArrayList<>(List.of(new CardElement("TESTCARD20"))));
        Path file = save(fullExample(), "friend2.txt");

        OuicheListIO.importOuicheList(file.toString());

        assertFalse(OuicheList.getMaOuicheListCounts().containsKey("TESTCARD20"));
        for (CardElement card : OuicheList.getDetailedOuicheList().toList()) {
            assertFalse(card.toString().startsWith("TESTCARD20"));
        }
    }
}
