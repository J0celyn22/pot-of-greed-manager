package Model.Database.Source;

import java.util.List;

/**
 * A card with the Konami IDs that belong to it ({@code konamiIds} is empty when the card is unjoined).
 */
public record BuiltCard(String passcode, List<Integer> konamiIds, JoinKind joinKind) {
}
