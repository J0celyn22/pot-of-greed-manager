package Model.Database;

import Model.CardsLists.CardElement;
import Model.Database.Store.PrintCodeTable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("Manual print codes (card-database.md section 7 point 5, S4-130, S4-131)")
class ManualPrintCodesTest {

    @AfterEach
    void forgetMaps() {
        PrintCodeToKonamiId.createKonamiIdPrintCodeMaps(new PrintCodeTable());
        new PrintCodeToKonamiId().setPrintCodeToKonamiId(null);
        new PrintCodeToKonamiId().setKonamiIdToPrintCodes(null);
    }

    @Test
    void filesGiveOneOrSeveralIdentifiersAndIgnoreNullAndInvalidValues(@TempDir Path folder) throws Exception {
        Files.writeString(folder.resolve("DL1.json"),
                "{\"DL1-001\": [10, 20], \"DL1-002\": 30, \"DL1-003\": null, \"DL1-004\": \"abc\"}");
        Files.writeString(folder.resolve("broken.json"), "{not json");

        assertEquals(Map.of("DL1-001", List.of(10, 20), "DL1-002", List.of(30)), ManualPrintCodes.read(folder));
        assertEquals(Map.of(), ManualPrintCodes.read(folder.resolve("absent")));
    }

    @Test
    void manualValueReplacesTheSetFileValueAndAListIsShared() throws Exception {
        PrintCodeTable table = new PrintCodeTable();
        table.addSet("DL1", Map.of("-001", 10, "-002", 11));

        PrintCodeToKonamiId.createKonamiIdPrintCodeMaps(table,
                Map.of("DL1-001", List.of(10, 20), "DL1-002", List.of(30)));

        assertEquals("10", PrintCodeToKonamiId.getPrintCodeToKonamiId().get("DL1-001"));
        assertEquals("30", PrintCodeToKonamiId.getPrintCodeToKonamiId().get("DL1-002"));
        assertEquals(List.of("10", "20"), PrintCodeToKonamiId.candidatesOf("dl1-001"));
        assertEquals(List.of(), PrintCodeToKonamiId.candidatesOf("DL1-002"));
        assertEquals(List.of("DL1-001"), PrintCodeToKonamiId.getKonamiIdToPrintCodes().get("20"));
        assertEquals(List.of(), PrintCodeToKonamiId.getKonamiIdToPrintCodes().get("11"));
    }

    @Test
    void sharedPrintCodeAwaitsAChoiceAndAChosenOneKeepsThePassCode() throws Exception {
        PrintCodeToKonamiId.createKonamiIdPrintCodeMaps(new PrintCodeTable(),
                Map.of("DL1-001", List.of(10, 20)));

        CardElement waiting = new CardElement("DL1-001,O");
        assertTrue(waiting.isAwaitingCardChoice());
        assertEquals("DL1-001,O", waiting.toCollectionString());

        CardElement chosen = new CardElement("DL1-001=99999999,O");
        assertEquals("99999999", chosen.getCard().getPassCode());
        assertEquals("DL1-001", chosen.getCard().getPrintCode());
        assertEquals("DL1-001=99999999,O", chosen.toCollectionString());
    }
}
