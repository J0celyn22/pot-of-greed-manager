package Model.Database;

import Model.CardsLists.Card;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Needs the owner's real card files ({@code card-database.md} section 6), so it runs only with
 * {@code -Dpogm.realDatabaseTests=true}, like {@link RealDatabaseAcceptanceTest}.
 */
class DatabaseTest {

    @Test
    void createAllCardsListTest() {
        assumeTrue(RealDatabaseFiles.enabled(), "opt-in: needs the real card files, run with -D"
                + RealDatabaseFiles.ENABLED_PROPERTY + "=true");
        Map<Integer, Card> cardsList = Database.getAllCardsList();

        assertNotNull(cardsList, "getAllCardsList() should never return null");
        assertFalse(cardsList.isEmpty(), "The card database should contain at least one card");
    }
}