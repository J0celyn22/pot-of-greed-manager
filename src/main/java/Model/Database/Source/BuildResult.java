package Model.Database.Source;

import java.util.List;
import java.util.Map;

/**
 * The distinct cards of a card file in file order with their Konami IDs, the Konami ID to main pass code map, and the report.
 */
public record BuildResult(List<BuiltCard> cards, Map<Integer, String> passcodeByKonamiId, BuildReport report) {
}
