package Model.Database;

import java.util.List;
import java.util.Set;

/**
 * The ygoprodeck card files that are read as a stream and never kept as a JSON tree: the card file itself and its format
 * overlays ({@code cardinfo.php?misc=yes&format=genesys} and {@code ...&format=genesys%20ocg}, {@code desktop_database_changes.md}
 * B7). Their addresses are in {@code addresses.json}.
 */
final class StreamedCardFiles {

    static final String CARD_FILE = "cardinfo.json";
    static final String GENESYS_OVERLAY = "cardinfo_genesys.json";
    static final String GENESYS_OCG_OVERLAY = "cardinfo_genesys_ocg.json";
    static final List<String> OVERLAYS = List.of(GENESYS_OVERLAY, GENESYS_OCG_OVERLAY);
    private static final Set<String> ALL = Set.of(CARD_FILE, GENESYS_OVERLAY, GENESYS_OCG_OVERLAY);

    private StreamedCardFiles() {
    }

    static boolean isStreamed(String fileName) {
        return ALL.contains(fileName);
    }

    static boolean isOverlay(String fileName) {
        return OVERLAYS.contains(fileName);
    }
}
