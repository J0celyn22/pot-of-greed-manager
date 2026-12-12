package Controller;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The warning before the OuicheList is saved while My Collection or the Decks and Collections are unsaved
 * ({@code ouichelist.md}, point 4, {@code [S4-80]}; the wording of the popup is a proposal, {@code [CONFIRM]}).
 *
 * <p>Partitions. Unsaved sources: none (no question asked, save) / My Collection only / Decks and Collections
 * only / both (both named). Answer: save anyway / cancel.</p>
 */
class OuicheListSaveGuardTest {

    private final List<List<String>> questions = new ArrayList<>();

    @BeforeEach
    void clean() {
        CollectionStateTracker.clearMyCollectionDirty();
        CollectionStateTracker.clearAllDirtyDecksAndCollections();
    }

    @AfterEach
    void restore() {
        OuicheListSaveGuard.setConfirmation(null);
        clean();
    }

    private void answering(boolean answer) {
        OuicheListSaveGuard.setConfirmation(unsaved -> {
            questions.add(unsaved);
            return answer;
        });
    }

    @Test
    @DisplayName("Nothing unsaved: saves without asking")
    void nothingUnsaved() {
        answering(false);

        assertTrue(OuicheListSaveGuard.confirmSave());
        assertTrue(questions.isEmpty());
    }

    @Test
    @DisplayName("My Collection unsaved: asks, naming it; the answer decides")
    void myCollectionUnsaved() {
        CollectionStateTracker.markMyCollectionDirty();

        answering(true);
        assertTrue(OuicheListSaveGuard.confirmSave());
        answering(false);
        assertFalse(OuicheListSaveGuard.confirmSave());

        assertEquals(List.of("My Collection"), questions.get(0));
    }

    @Test
    @DisplayName("A Deck or Collection unsaved: asks, naming Decks and Collections")
    void decksUnsaved() {
        CollectionStateTracker.markDirty(new Object());
        answering(false);

        assertFalse(OuicheListSaveGuard.confirmSave());

        assertEquals(List.of("Decks and Collections"), questions.get(0));
    }

    @Test
    @DisplayName("Both unsaved: both are named, in the order of the tabs")
    void bothUnsaved() {
        CollectionStateTracker.markMyCollectionDirty();
        CollectionStateTracker.markDirty(new Object());
        answering(true);

        assertTrue(OuicheListSaveGuard.confirmSave());

        assertEquals(List.of("My Collection", "Decks and Collections"), questions.get(0));
    }
}
