package Model.CardsLists;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Load, save, reload tests for My Collection files.
 *
 * <p>Spec basis: {@code my-collection.md} "File format" and "Model rules": box line
 * {@code =} x (5 + 3 x depth) + name, category line {@code ---name}, card line
 * {@code code[,flags][|condition|rarity|tags]}, unnamed groups written without a category line,
 * order kept, and (confirmed, "not intended" today) sub-boxes kept on load and on save.
 * Unrecognised cards keep their code ({@code [S4-64]} {@code [CONFIRM]}).</p>
 *
 * <p>Partitions: box depth (top level / sub-box / sub-sub-box), group naming (named / unnamed),
 * card line shape (plain / flags / quality / unknown code), box content (empty / cards only /
 * cards and sub-boxes).</p>
 */
class OwnedCardsCollectionRoundTripTest {

    @TempDir
    Path folder;

    private static List<String> readLines(Path file) throws IOException {
        return Files.readAllLines(file);
    }

    private static String box(String name, int depth) {
        int leading = 5 + depth * 3;
        int trailing = Math.max(3, 50 - leading - name.length());
        return "=".repeat(leading) + name + "=".repeat(trailing);
    }

    private static String category(String name) {
        return "---" + name + "-".repeat(Math.max(3, 50 - 3 - name.length()));
    }

    private static List<String> boxNames(List<Box> boxes) {
        List<String> names = new ArrayList<>();
        for (Box current : boxes) {
            names.add(current.getName());
        }
        return names;
    }

    private static Card cardWithCode(String code) {
        Card card = new Card();
        card.setPassCode(code);
        return card;
    }

    private List<String> reSave(String... lines) throws Exception {
        Path source = folder.resolve("source.txt");
        Files.write(source, List.of(lines));
        OwnedCardsCollection loaded = new OwnedCardsCollection(source.toString());
        Path target = folder.resolve("target.txt");
        loaded.SaveCollection(target.toString());
        return readLines(target);
    }

    @Test
    @DisplayName("Flat box, named category, unknown codes with flags and quality survive")
    void flatBox_cardsWithFlagsAndQuality_roundTrip() throws Exception {
        String[] lines = {
                box("Box1", 0), category("Cat1"),
                "TESTCARD1", "TESTCARD2,O", "TESTCARD3,*2OD+", "TESTCARD4,O|NM|SR|tagA;tagB"
        };

        assertEquals(List.of(lines), reSave(lines));
    }

    @Test
    @DisplayName("Unnamed group: cards directly under the box are written without a category line")
    void unnamedGroup_roundTrips() throws Exception {
        String[] lines = {box("Box1", 0), "TESTCARD1", "TESTCARD2"};

        assertEquals(List.of(lines), reSave(lines));
    }

    @Test
    @DisplayName("Several boxes and categories keep their order")
    void severalBoxes_keepOrder() throws Exception {
        String[] lines = {
                box("Box1", 0), category("A"), "TESTCARD1", category("B"), "TESTCARD2",
                box("Box2", 0), category("C"), "TESTCARD3"
        };

        assertEquals(List.of(lines), reSave(lines));
    }

    @Test
    @DisplayName("Empty box is kept")
    void emptyBox_roundTrips() throws Exception {
        String[] lines = {box("Empty", 0), box("Box2", 0), "TESTCARD1"};

        assertEquals(List.of(lines), reSave(lines));
    }

    @Test
    @DisplayName("Sub-box: nesting is kept on load [my-collection.md Model rules, confirmed]")
    void subBox_isKeptOnLoad() throws Exception {
        Path source = folder.resolve("sub.txt");
        Files.write(source, List.of(box("Parent", 0), category("A"), "TESTCARD1",
                box("Child", 1), category("B"), "TESTCARD2", box("Other", 0)));

        OwnedCardsCollection loaded = new OwnedCardsCollection(source.toString());

        assertEquals(List.of("Parent", "Other"), boxNames(loaded.getOwnedCollection()), "top-level boxes");
        Box parent = loaded.getOwnedCollection().get(0);
        assertEquals(List.of("Child"), boxNames(parent.getSubBoxes()), "sub-boxes of Parent");
    }

    @Test
    @DisplayName("Sub-box and sub-sub-box: written depth is kept after load and save")
    void subBoxes_roundTrip() throws Exception {
        String[] lines = {
                box("Parent", 0), category("A"), "TESTCARD1",
                box("Child", 1), category("B"), "TESTCARD2",
                box("Grandchild", 2), category("C"), "TESTCARD3",
                box("Other", 0), "TESTCARD4"
        };

        assertEquals(List.of(lines), reSave(lines));
    }

    @Test
    @DisplayName("Card count is the same after reload when sub-boxes exist")
    void subBoxes_cardCountIsKept() throws Exception {
        Path source = folder.resolve("count.txt");
        Files.write(source, List.of(box("Parent", 0), "TESTCARD1", box("Child", 1), "TESTCARD2", "TESTCARD3"));

        OwnedCardsCollection loaded = new OwnedCardsCollection(source.toString());
        Path target = folder.resolve("count_out.txt");
        loaded.SaveCollection(target.toString());
        OwnedCardsCollection reloaded = new OwnedCardsCollection(target.toString());

        assertEquals(loaded.getCardCount(), reloaded.getCardCount());
        assertEquals(boxNames(loaded.getOwnedCollection()), boxNames(reloaded.getOwnedCollection()));
    }

    @Test
    @DisplayName("Box depth comes from the '=' before the name only; the '=' after the name are cosmetic")
    void boxDepth_ignoresTrailingEquals() throws Exception {
        Path source = folder.resolve("trailing.txt");
        Files.write(source, List.of(
                "=====Parent=", "TESTCARD1",
                "========Child==================================================", "TESTCARD2",
                "=====Other", "TESTCARD3",
                "========Child2", "TESTCARD4"));

        OwnedCardsCollection loaded = new OwnedCardsCollection(source.toString());

        assertEquals(List.of("Parent", "Other"), boxNames(loaded.getOwnedCollection()));
        assertEquals(List.of("Child"), boxNames(loaded.getOwnedCollection().get(0).getSubBoxes()));
        assertEquals(List.of("Child2"), boxNames(loaded.getOwnedCollection().get(1).getSubBoxes()));
    }

    @Test
    @DisplayName("Sub-box cards are part of toList, so the OuicheList owned pool does not lose them")
    void subBoxes_cardsAreInToList() throws Exception {
        Path source = folder.resolve("tolist.txt");
        Files.write(source, List.of(box("Parent", 0), "TESTCARD1", box("Child", 1), "TESTCARD2",
                box("Grandchild", 2), "TESTCARD3", box("Other", 0), "TESTCARD4"));

        OwnedCardsCollection loaded = new OwnedCardsCollection(source.toString());

        List<String> codes = new ArrayList<>();
        for (CardElement element : loaded.toList()) {
            codes.add(element.toCollectionString());
        }
        assertEquals(List.of("TESTCARD1", "TESTCARD2", "TESTCARD3", "TESTCARD4"), codes);
    }

    @Test
    @DisplayName("Collection totals (cards, categories) include sub-boxes, as they did when sub-boxes were flattened")
    void subBoxes_totalsIncludeSubBoxes() throws Exception {
        Path source = folder.resolve("totals.txt");
        Files.write(source, List.of(box("Parent", 0), category("A"), "TESTCARD1",
                box("Child", 1), category("B"), "TESTCARD2", "TESTCARD3", box("Other", 0), "TESTCARD4"));

        OwnedCardsCollection loaded = new OwnedCardsCollection(source.toString());

        assertEquals(4, loaded.getCardCount());
        assertEquals(3, loaded.getCategoryCount(), "categories A, B and the unnamed group of Other");
    }

    @Test
    @DisplayName("Sub-box in memory (Add Box in): totals and toList count its cards without any reload")
    void subBoxInMemory_totalsIncludeSubBoxes() {
        OwnedCardsCollection collection = new OwnedCardsCollection();
        collection.addBox("Parent");
        collection.addCategoryToLastBox("A");
        Box child = new Box("Child");
        child.AddCategory("B");
        child.AddCardToLastCategory(new CardElement(cardWithCode("TESTCARD1")));
        collection.getOwnedCollection().get(0).getSubBoxes().add(child);

        assertEquals(1, collection.getCardCount());
        assertEquals(1, collection.toList().size());
        assertEquals(2, collection.getCategoryCount());
    }
}
