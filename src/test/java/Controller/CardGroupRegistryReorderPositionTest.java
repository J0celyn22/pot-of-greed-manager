package Controller;

import Model.CardsLists.Card;
import Model.CardsLists.CardElement;
import Model.CardsLists.CardsGroup;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Direct coverage for {@link CardGroupRegistry#dropInsertIntoGroup}'s <b>position</b> handling --
 * inserting before/after a specific anchor card, and appending past the last one -- as opposed to
 * {@code CardGroupRegistryDropCompatibilityTest}, which only ever passes {@code
 * Integer.MAX_VALUE} and never exercises a specific index. None of the target groups here are
 * named "main"/"extra" deck sections, so the deck-compatibility redirect split in {@code
 * dropInsertIntoGroup} never triggers; every case below is purely about where in the list the
 * element lands.
 *
 * <h2>A same-group reorder defect found while writing these tests</h2>
 * {@code insertIntoGroupTrackingSources} computes {@code clampedIndex} against the target list's
 * size <i>before</i> the MOVE branch removes the dragged element(s) from their source group, then
 * re-clamps only the <i>upper</i> bound afterward ({@code clampedIndex = Math.min(clampedIndex,
 * targetList.size())}). When the source and target are the <i>same</i> group and the dragged
 * element's original position was <i>before</i> the requested insertion index, removing it first
 * shifts every element from that point on down by one -- so the same insertion index that used to
 * point just before/after the intended anchor now points one slot too far right. Dropping onto the
 * anchor's left half (normally "insert before this card") ends up placing the card <i>after</i>
 * it instead. This only affects same-group MOVE with source-before-target; append-at-the-end,
 * source-after-target, and cross-group MOVE are all unaffected (see the passing cases below for
 * why). The two tests that demonstrate it are marked accordingly and are expected to fail until
 * that re-clamp accounts for how many removed elements sat before the insertion point.
 */
class CardGroupRegistryReorderPositionTest {

    private static Card card(String name) {
        Card newCard = new Card();
        newCard.setName_EN(name);
        return newCard;
    }

    private static CardElement element(String name) {
        return new CardElement(card(name));
    }

    /**
     * Builds a {@link CardsGroup} pre-populated with {@code elements} and registers it with the
     * registry (so {@code dropInsertIntoGroup}'s MOVE removal loop, which scans registered
     * groups to find each dragged element's current group, can find elements sourced from it).
     * {@link CardGroupRegistry#observableListFor} wraps the group's existing backing list
     * rather than replacing it, so registering after construction does not lose the initial
     * elements.
     */
    private static CardsGroup registeredGroup(String name, CardElement... elements) {
        CardsGroup group = new CardsGroup(name, new ArrayList<>(List.of(elements)));
        CardGroupRegistry.observableListFor(group);
        return group;
    }

    private static List<String> namesOf(CardsGroup group) {
        List<String> names = new ArrayList<>();
        for (CardElement cardElement : group.getCardList()) {
            names.add(cardElement.getCard().getName_EN());
        }
        return names;
    }

    /**
     * Calls dropInsertIntoGroup, tolerating the FX-toolkit-not-initialized failure -- same
     * reasoning and same pattern as {@code CardGroupRegistryDropCompatibilityTest.drop}.
     */
    private static void drop(CardsGroup targetGroup, int insertionIndex,
                             List<CardElement> sourceElements, List<Card> sourceCards) {
        try {
            CardGroupRegistry.dropInsertIntoGroup(targetGroup, insertionIndex, sourceElements, sourceCards);
        } catch (Throwable ignored) {
            // Expected in this headless test JVM; the list mutation already happened.
        }
    }

    @BeforeEach
    void resetSharedRegistries() {
        CardGroupRegistryTestSupport.resetRegistries();
    }

    @AfterEach
    void cleanUpSharedRegistries() {
        CardGroupRegistryTestSupport.resetRegistries();
    }

    // ── Same-group reorder: source AFTER the target anchor -- correct today ────────────

    @Test
    void move_withinSameGroup_sourceAfterTarget_leftHalfOfAnchor_insertsBeforeAnchor() {
        CardElement cardA = element("A");
        CardElement cardB = element("B");
        CardElement cardC = element("C");
        CardsGroup group = registeredGroup("Category", cardA, cardB, cardC);

        // Drag C (index 2) onto the left half of A (index 0) -> insert before A, at index 0.
        drop(group, 0, List.of(cardC), null);

        assertEquals(List.of("C", "A", "B"), namesOf(group));
    }

    @Test
    void move_withinSameGroup_sourceAfterTarget_rightHalfOfAnchor_insertsAfterAnchor() {
        CardElement cardA = element("A");
        CardElement cardB = element("B");
        CardElement cardC = element("C");
        CardsGroup group = registeredGroup("Category", cardA, cardB, cardC);

        // Drag C (index 2) onto the right half of A (index 0) -> insert after A, at index 1.
        drop(group, 1, List.of(cardC), null);

        assertEquals(List.of("A", "C", "B"), namesOf(group));
    }

    // ── Same-group reorder: source BEFORE the target anchor -- the discovered defect ───

    @Test
    void move_withinSameGroup_sourceBeforeTarget_leftHalfOfLastCard_shouldInsertBeforeAnchor() {
        CardElement cardA = element("A");
        CardElement cardB = element("B");
        CardElement cardC = element("C");
        CardsGroup group = registeredGroup("Category", cardA, cardB, cardC);

        // Drag A (index 0) onto the left half of C (index 2, still the last card at drop time)
        // -> intended: insert immediately before C, giving [B, A, C]. The insertion index (2)
        // is computed against the list as it stood at drop time, before A is removed.
        drop(group, 2, List.of(cardA), null);

        assertEquals(List.of("B", "A", "C"), namesOf(group),
                "dropping on C's left half should place the card immediately before C, not"
                        + " after it -- see this class's Javadoc for why this currently fails");
    }

    @Test
    void move_withinSameGroup_sourceBeforeTarget_rightHalfOfMiddleCard_shouldInsertRightAfterAnchor() {
        CardElement cardA = element("A");
        CardElement cardB = element("B");
        CardElement cardC = element("C");
        CardsGroup group = registeredGroup("Category", cardA, cardB, cardC);

        // Drag A (index 0) onto the right half of B (index 1) -> intended: insert immediately
        // after B and before C, giving [B, A, C]. The insertion index (2) is B's index (1) plus
        // one for the right-half, computed before A is removed.
        drop(group, 2, List.of(cardA), null);

        assertEquals(List.of("B", "A", "C"), namesOf(group),
                "dropping on B's right half should place the card right after B, not all the"
                        + " way past C -- see this class's Javadoc for why this currently fails");
    }

    // ── Same-group reorder: dropping past the last card always appends correctly ───────

    @Test
    void move_withinSameGroup_sourceBeforeTarget_rightHalfOfLastCard_appendsCorrectly() {
        CardElement cardA = element("A");
        CardElement cardB = element("B");
        CardElement cardC = element("C");
        CardsGroup group = registeredGroup("Category", cardA, cardB, cardC);

        // Drag A (index 0) onto the right half of C (the last card) -> insertion index 3, i.e.
        // append. Appending is self-correcting regardless of where the dragged card came from,
        // since the re-clamp to the post-removal size lands exactly on the new end either way.
        drop(group, 3, List.of(cardA), null);

        assertEquals(List.of("B", "C", "A"), namesOf(group));
    }

    // ── Cross-group MOVE: no same-list shift, unaffected by the defect above ───────────

    @Test
    void move_acrossGroups_insertsAtRequestedIndexInTargetAndLeavesSourceIntact() {
        CardElement cardX = element("X");
        CardElement cardY = element("Y");
        CardsGroup sourceGroup = registeredGroup("Source", cardX, cardY);

        CardElement cardP = element("P");
        CardElement cardQ = element("Q");
        CardElement cardR = element("R");
        CardsGroup targetGroup = registeredGroup("Target", cardP, cardQ, cardR);

        // Move Y from Source into Target, between P and Q.
        drop(targetGroup, 1, List.of(cardY), null);

        assertEquals(List.of("X"), namesOf(sourceGroup));
        assertEquals(List.of("P", "Y", "Q", "R"), namesOf(targetGroup));
    }

    @Test
    void move_acrossGroups_multipleElementsInsertedContiguouslyInGivenOrder() {
        CardElement cardX = element("X");
        CardElement cardY = element("Y");
        CardElement cardZ = element("Z");
        CardsGroup sourceGroup = registeredGroup("Source", cardX, cardY, cardZ);

        CardElement cardP = element("P");
        CardElement cardQ = element("Q");
        CardsGroup targetGroup = registeredGroup("Target", cardP, cardQ);

        // Move X and Z (in that order) from Source into Target, right after P.
        drop(targetGroup, 1, List.of(cardX, cardZ), null);

        assertEquals(List.of("Y"), namesOf(sourceGroup));
        assertEquals(List.of("P", "X", "Z", "Q"), namesOf(targetGroup));
    }

    // ── ADD (fresh cards, no pre-existing element to remove): straightforward ──────────

    @Test
    void add_freshCard_insertedAtRequestedIndex() {
        CardsGroup group = registeredGroup("Category", element("A"), element("B"), element("C"));

        // Drop a brand-new card between A and B.
        drop(group, 1, null, List.of(card("New")));

        assertEquals(List.of("A", "New", "B", "C"), namesOf(group));
    }

    @Test
    void add_freshCard_pastTheLastCard_appendsAtEnd() {
        CardsGroup group = registeredGroup("Category", element("A"), element("B"));

        drop(group, 2, null, List.of(card("New")));

        assertEquals(List.of("A", "B", "New"), namesOf(group));
    }
}