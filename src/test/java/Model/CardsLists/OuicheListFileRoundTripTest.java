package Model.CardsLists;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Save and re-import coverage of {@code OuicheListDetailed.txt} ({@code OuicheListIO.ouicheListSave} then
 * {@code importOuicheList}), of the unused-cards file and of the third-party list import.
 *
 * <p>Spec basis: {@code ouichelist.md} "Save" (all cards of the detailed list, owned ones
 * included, headers {@code ===Collection===}, {@code ---Deck---}, {@code ---Collection---},
 * {@code ===Decks===}) and "Load" (keeps only MISSING cards and replaces the same in-memory
 * lists); owner rule of 06/12/2026: no data lost, transformed or added wrongly, so a name or a
 * card must come back as it was written.</p>
 *
 * <p>Partitions. Origin of a card: Collection's own list / linked deck / standalone deck. Several
 * of each / none. Card state: missing / owned (written with {@code ,O}, not re-imported).
 * Artwork: none / {@code *N}. Names: plain / space / accents. Compact list: counts of identical
 * missing cards rebuilt from the file. Files: {@code OuicheListDetailed.txt}, unused cards, third-party
 * list.</p>
 *
 * <p>Not covered here: the complete format 2 (sections, groups, condition, rarity, substandard,
 * Global) is tested in {@code OuicheListDetailedSaveFormatTest}; this class covers the legacy
 * import used by the Friend's Collection tab.</p>
 */
class OuicheListFileRoundTripTest {

    @TempDir
    Path folder;

    private static Deck deck(String name, String... codes) throws Exception {
        Deck deck = new Deck();
        deck.setName(name);
        for (String code : codes) {
            deck.getMainDeck().add(new CardElement(code));
        }
        return deck;
    }

    private static ThemeCollection collection(String name, String... ownCards) throws Exception {
        ThemeCollection collection = new ThemeCollection();
        collection.setName(name);
        for (String code : ownCards) {
            collection.getCardsList().add(new CardElement(code));
        }
        return collection;
    }

    private static List<String> codes(List<CardElement> cards) {
        List<String> result = new ArrayList<>();
        for (CardElement card : cards) {
            result.add(card.toString());
        }
        return result;
    }

    private static List<String> deckNames(List<Deck> decks) {
        List<String> names = new ArrayList<>();
        for (Deck deck : decks) {
            names.add(deck.getName());
        }
        return names;
    }

    @BeforeEach
    void reset() {
        OuicheListTestSupport.resetAll();
    }

    @AfterEach
    void cleanUp() {
        OuicheListTestSupport.resetAll();
    }

    private void saveAndImport(DecksAndCollectionsList detailed) throws Exception {
        OuicheList.setDetailedOuicheList(detailed);
        Path file = folder.resolve("OuicheListDetailed.txt");
        OuicheListIO.ouicheListSave(file.toString());
        OuicheListTestSupport.resetAll();
        OuicheListIO.importOuicheList(file.toString());
    }

    // ── Collections: names and own cards ────────────────────────────────────

    @Test
    @DisplayName("Collections: the names, the own cards and their order come back as saved")
    void collectionNamesAndOwnCards_comeBackAsSaved() throws Exception {
        DecksAndCollectionsList detailed = new DecksAndCollectionsList();
        detailed.addCollection(collection("Hero", "TESTCARD1", "TESTCARD2", "TESTCARD1"));
        detailed.addCollection(collection("Magicien Sombre", "TESTCARD3"));

        saveAndImport(detailed);

        List<ThemeCollection> loaded = OuicheList.getDetailedOuicheList().getCollections();
        List<String> names = new ArrayList<>();
        for (ThemeCollection c : loaded) {
            names.add(c.getName());
        }
        assertEquals(List.of("Hero", "Magicien Sombre"), names, "collection names, no decoration, no extra collection");
        assertEquals(List.of("TESTCARD1", "TESTCARD2", "TESTCARD1"), codes(loaded.get(0).getCardsList()),
                "the Collection's own cards are not turned into a deck");
        assertEquals(List.of("TESTCARD3"), codes(loaded.get(1).getCardsList()));
    }

    @Test
    @DisplayName("Collections: no deck is invented for the Collection's own card list")
    void ownCardList_doesNotBecomeADeck() throws Exception {
        DecksAndCollectionsList detailed = new DecksAndCollectionsList();
        detailed.addCollection(collection("Hero", "TESTCARD1"));

        saveAndImport(detailed);

        List<Deck> decks = new ArrayList<>();
        for (List<Deck> group : OuicheList.getDetailedOuicheList().getCollections().get(0).getLinkedDecks()) {
            decks.addAll(group);
        }
        assertEquals(List.of(), deckNames(decks));
    }

    // ── Linked decks ────────────────────────────────────────────────────────

    @Test
    @DisplayName("Linked decks: names and cards come back as saved, in order")
    void linkedDecks_comeBackAsSaved() throws Exception {
        ThemeCollection hero = collection("Hero", "TESTCARD1");
        hero.addDeck(deck("Deck X", "TESTCARD2", "TESTCARD3"));
        hero.addDeck(deck("Deck Éclair", "TESTCARD4"));
        DecksAndCollectionsList detailed = new DecksAndCollectionsList();
        detailed.addCollection(hero);

        saveAndImport(detailed);

        ThemeCollection loaded = OuicheList.getDetailedOuicheList().getCollections().get(0);
        List<Deck> decks = new ArrayList<>();
        for (List<Deck> group : loaded.getLinkedDecks()) {
            decks.addAll(group);
        }
        assertEquals(List.of("Deck X", "Deck Éclair"), deckNames(decks));
        assertEquals(List.of("TESTCARD2", "TESTCARD3"), codes(decks.get(0).toList()));
        assertEquals(List.of("TESTCARD4"), codes(decks.get(1).toList()));
    }

    // ── Standalone decks ────────────────────────────────────────────────────

    @Test
    @DisplayName("Standalone decks: they come back as decks, not as cards of a collection named Decks")
    void standaloneDecks_comeBackAsDecks() throws Exception {
        DecksAndCollectionsList detailed = new DecksAndCollectionsList();
        detailed.addCollection(collection("Hero", "TESTCARD1"));
        detailed.addDeck(deck("Solo", "TESTCARD5", "TESTCARD6"));
        detailed.addDeck(deck("Duo", "TESTCARD7"));

        saveAndImport(detailed);

        DecksAndCollectionsList loaded = OuicheList.getDetailedOuicheList();
        assertEquals(1, loaded.getCollections().size(), "only Hero is a collection");
        assertEquals(List.of("Solo", "Duo"), deckNames(loaded.getDecks()));
        assertEquals(List.of("TESTCARD5", "TESTCARD6"), codes(loaded.getDecks().get(0).toList()));
    }

    // ── Card states and artwork ─────────────────────────────────────────────

    @Test
    @DisplayName("Owned cards: written with the O flag, not imported (only MISSING cards are loaded)")
    void ownedCards_areNotImported() throws Exception {
        ThemeCollection hero = collection("Hero", "TESTCARD1", "TESTCARD2,O", "TESTCARD3");
        DecksAndCollectionsList detailed = new DecksAndCollectionsList();
        detailed.addCollection(hero);
        OuicheList.setDetailedOuicheList(detailed);
        Path file = folder.resolve("Owned.txt");
        OuicheListIO.ouicheListSave(file.toString());

        assertTrue(Files.readAllLines(file).contains("TESTCARD2,O"), "the owned card is written");

        OuicheListIO.importOuicheList(file.toString());

        assertEquals(List.of("TESTCARD1", "TESTCARD3"),
                codes(OuicheList.getDetailedOuicheList().getCollections().get(0).getCardsList()));
    }

    @Test
    @DisplayName("Artwork: a specific artwork (*N) comes back on the missing card")
    void artwork_comesBack() throws Exception {
        DecksAndCollectionsList detailed = new DecksAndCollectionsList();
        detailed.addCollection(collection("Hero", "TESTCARD1,*2", "TESTCARD2"));

        saveAndImport(detailed);

        assertEquals(List.of("TESTCARD1,*2", "TESTCARD2"),
                codes(OuicheList.getDetailedOuicheList().getCollections().get(0).getCardsList()));
    }

    // ── Compact list rebuilt on import ──────────────────────────────────────

    @Test
    @DisplayName("Compact list: the count of each identical missing card is rebuilt from the file, nothing extra")
    void compactCounts_areRebuilt() throws Exception {
        ThemeCollection hero = collection("Hero", "TESTCARD1", "TESTCARD1");
        hero.addDeck(deck("Deck X", "TESTCARD1", "TESTCARD2"));
        DecksAndCollectionsList detailed = new DecksAndCollectionsList();
        detailed.addCollection(hero);
        detailed.addDeck(deck("Solo", "TESTCARD2"));

        saveAndImport(detailed);

        LinkedHashMap<String, Integer> counts = OuicheList.getMaOuicheListCounts();
        int total = 0;
        for (int count : counts.values()) {
            total += count;
        }
        assertEquals(5, total, "five missing cards written, five counted");
    }

    // ── Unused cards and third-party list ───────────────────────────────────

    @Test
    @DisplayName("Unused cards file: one line per card, order and duplicates kept, readable by the third-party import")
    void unusedCards_roundTripThroughThirdPartyImport() throws Exception {
        List<CardElement> unused = new ArrayList<>();
        unused.add(new CardElement("TESTCARD2,O"));
        unused.add(new CardElement("TESTCARD1,O"));
        unused.add(new CardElement("TESTCARD2,O"));
        OuicheList.setUnusedCards(unused);
        Path file = folder.resolve("Unused.txt");

        OuicheListIO.unusedCardsSave(file.toString());
        assertEquals(List.of("TESTCARD2,O", "TESTCARD1,O", "TESTCARD2,O"), Files.readAllLines(file));

        OuicheListIO.importThirdPartyList(file.toString());
        assertEquals(List.of("TESTCARD2,O", "TESTCARD1,O", "TESTCARD2,O"), codes(OuicheList.getThirdPartyList()));
    }

    @Test
    @DisplayName("Third-party list: comment, box, category and blank lines are ignored, every card line is kept")
    void thirdPartyImport_ignoresDecorationsOnly() throws Exception {
        Path file = folder.resolve("Third.txt");
        Files.write(file, List.of("# comment", "=====Box=====", "---Cat---", "", "   ", "TESTCARD1", "TESTCARD2,*2",
                "TESTCARD1"));

        OuicheListIO.importThirdPartyList(file.toString());

        assertEquals(List.of("TESTCARD1", "TESTCARD2,*2", "TESTCARD1"), codes(OuicheList.getThirdPartyList()));
    }
}
