package Model.Database;

import org.junit.jupiter.api.Test;

import java.net.URISyntaxException;
import java.util.HashMap;

import static Model.Database.PrintCodeToKonamiId.getPrintCodeToKonamiId;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Needs the owner's real card store ({@code card-database.md} section 5), so it runs only with
 * {@code -Dpogm.realDatabaseTests=true}, like {@link RealDatabaseAcceptanceTest}.
 */
class PrintCodeToKonamiIdTest {

    @Test
    public void testGetPrintCodeKonamiIdPairs() throws URISyntaxException {
        assumeTrue(RealDatabaseFiles.enabled(), "opt-in: needs the real card store, run with -D"
                + RealDatabaseFiles.ENABLED_PROPERTY + "=true");
        HashMap<String, String> printCodeToKonamiId = getPrintCodeToKonamiId();

        assertNotNull(printCodeToKonamiId, "getPrintCodeToKonamiId() should never return null");
        assertFalse(printCodeToKonamiId.isEmpty(), "The print code to Konami ID map should contain at least one entry");
    }
}