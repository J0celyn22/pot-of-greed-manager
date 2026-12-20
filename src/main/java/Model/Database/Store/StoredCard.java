package Model.Database.Store;

import Model.Database.Source.JoinKind;

import java.util.List;
import java.util.Map;

/**
 * A card as the store keeps it.
 *
 * @param passcode  the main pass code
 * @param names     the name in each language that is known (language code to name)
 * @param imageIds  the image id of each artwork, artwork N is {@code imageIds[N - 1]}
 * @param konamiIds the Konami IDs of the card in claim order (empty when unjoined)
 * @param joinKind  how the card got its Konami IDs
 * @param setCodes  the set codes of the card file
 */
public record StoredCard(String passcode, Map<String, String> names, List<String> imageIds, List<Integer> konamiIds,
                         JoinKind joinKind, List<String> setCodes) {
}
