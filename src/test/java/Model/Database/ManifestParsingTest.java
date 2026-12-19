package Model.Database;

import org.json.JSONObject;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@code card-database.md} section 3 ({@code [S4-101]}): the shape of a ygoresources manifest as seen on
 * {@code /manifest/33000} and {@code /manifest/33651} (19/12/2026). {@code data.idx.card.name.<language>} names a name
 * index, {@code data.idx.printcode.<code>} a print code file ({@code _sets} is the set list); a value of 0 means the
 * path no longer exists. {@code data.card}, {@code data.qa}, {@code meta} and the other {@code idx} entries are not files
 * of the Desktop's database.
 *
 * <p>Partitions. Manifest: with name indexes; with print codes and {@code _sets}; with a removed print code; with only
 * card ids; empty; not an object.</p>
 */
class ManifestParsingTest {

    @Test
    @DisplayName("Name indexes become <language>.json")
    void nameIndexes() {
        JSONObject manifest = new JSONObject("{\"data\":{\"idx\":{\"card\":{\"all\":1,\"name\":{\"en\":1,\"fr\":1,\"ja\":1},"
                + "\"effectText\":{\"en\":1}}}}}");

        assertEquals(Set.of("en.json", "fr.json", "ja.json"), DataBaseUpdate.manifestKeys(manifest));
    }

    @Test
    @DisplayName("Print codes become <code>.json and _sets becomes _sets.txt")
    void printCodes() {
        JSONObject manifest = new JSONObject("{\"data\":{\"idx\":{\"printcode\":{\"LOB-EN\":1,\"ABYR-FR\":1,\"_sets\":1}}}}");

        assertEquals(Set.of("LOB-EN.json", "ABYR-FR.json", "_sets.txt"), DataBaseUpdate.manifestKeys(manifest));
    }

    @Test
    @DisplayName("A value of 0 (path removed) is not requested again")
    void removedPrintCode() {
        JSONObject manifest = new JSONObject("{\"data\":{\"idx\":{\"printcode\":{\"LOB-EN\":1,\"2015-JP\":0}}}}");

        assertEquals(Set.of("LOB-EN.json"), DataBaseUpdate.manifestKeys(manifest));
    }

    @Test
    @DisplayName("Card ids, Q&A, meta and the other idx entries name no file of the Desktop")
    void otherSectionsIgnored() {
        JSONObject manifest = new JSONObject("{\"data\":{\"card\":{\"12353\":1,\"24058\":1},\"qa\":{\"22\":1},"
                + "\"meta\":{\"recent\":{\"en\":{\"qa\":1}}},\"idx\":{\"qa\":{\"all\":1},\"card\":{\"atk\":1}}}}");

        assertTrue(DataBaseUpdate.manifestKeys(manifest).isEmpty());
    }

    @Test
    @DisplayName("An empty object and a manifest without data give nothing")
    void emptyManifests() {
        assertTrue(DataBaseUpdate.manifestKeys(new JSONObject()).isEmpty());
        assertTrue(DataBaseUpdate.manifestKeys(new JSONObject("{\"data\":{}}")).isEmpty());
    }

    @Test
    @DisplayName("A6: data.card lists Konami IDs (ygoresources card ids), the 0 ones too: the source has news about them")
    void konamiIds() {
        JSONObject manifest = new JSONObject("{\"data\":{\"card\":{\"12353\":1,\"4007\":0},\"idx\":{\"printcode\":{\"LOB-EN\":1}}}}");

        assertEquals(Set.of(12353, 4007), DataBaseUpdate.manifestKonamiIds(manifest));
        assertTrue(DataBaseUpdate.manifestKonamiIds(new JSONObject()).isEmpty());
    }
}
