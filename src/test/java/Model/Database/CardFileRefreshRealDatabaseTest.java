package Model.Database;

import Model.CardsLists.Card;
import org.json.JSONObject;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * {@code card-database.md}, section 3, "A new cardinfo is used at once" ({@code [S4-93]}), {@code desktop_database_changes.md}
 * A3, checked on the real card database: the held {@code cardinfo.json} is read again and put in use through
 * {@link Database#prepareRefresh}, as a download would be. Needs the real database on disk (like
 * {@code DatabaseTest}); it is skipped unless {@code -Dpogm.realDatabaseTests=true} is given (building the maps may use the network)
 * and when no card file is held.
 *
 * <p>Partitions. New state: same file as the one in use (nothing may be lost or changed in size); listeners told once;
 * the print code list is rebuilt from the new cards; a file that gives far fewer cards is refused and the state in use
 * stays.</p>
 */
class CardFileRefreshRealDatabaseTest {

    private static JSONObject heldCardFile() throws Exception {
        assumeTrue(Boolean.getBoolean("pogm.realDatabaseTests"),
                "opt-in: run with -Dpogm.realDatabaseTests=true (it may download from the network)");
        String[] addresses = DataBaseUpdate.getAddresses("cardinfo.json");
        assumeTrue(addresses.length > 0, "no address for cardinfo.json");
        Path file = Paths.get(addresses[0]);
        assumeTrue(Files.exists(file), "no card file held: " + file);
        return new JSONObject(Files.readString(file, StandardCharsets.UTF_8));
    }

    @Test
    @DisplayName("Putting the held card file in use again keeps every image id and tells the listeners once")
    void sameFile_keepsEveryCard() throws Exception {
        JSONObject cardFile = heldCardFile();
        Map<Integer, Card> before = Database.getAllCardsList();
        assumeTrue(!before.isEmpty(), "the card database is not loaded");
        Set<Integer> idsBefore = new HashSet<>(before.keySet());
        AtomicInteger told = new AtomicInteger();
        Database.addRefreshListener(told::incrementAndGet);

        Runnable publisher = Database.prepareRefresh(cardFile);
        assertSame(before, Database.getAllCardsList(), "preparing must not change what is in use");
        publisher.run();

        Map<Integer, Card> after = Database.getAllCardsList();
        assertNotSame(before, after);
        assertEquals(idsBefore, after.keySet());
        assertEquals(1, told.get());
        Card anyCard = after.values().iterator().next();
        assertNotNull(anyCard.getPassCode());
    }

    @Test
    @DisplayName("A card file that gives far fewer cards than the one in use is refused and nothing changes")
    void muchSmallerFile_isRefused() throws Exception {
        JSONObject cardFile = heldCardFile();
        Map<Integer, Card> before = Database.getAllCardsList();
        assumeTrue(before.size() > 10, "the card database is not loaded");
        JSONObject tiny = new JSONObject();
        tiny.put("data", new org.json.JSONArray().put(cardFile.getJSONArray("data").getJSONObject(0)));

        assertThrows(IllegalStateException.class, () -> Database.prepareRefresh(tiny));

        assertSame(before, Database.getAllCardsList());
    }
}
