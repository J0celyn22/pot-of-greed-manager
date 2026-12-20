package Model.Database.Source;

import java.util.List;

/**
 * What a build of the join found ({@code desktop_database_changes.md} B6).
 *
 * @param cardCount              the distinct cards
 * @param fieldJoins             cards joined by the {@code konami_id} of the card file
 * @param exactJoins             cards joined by their exact English name
 * @param normalizedJoins        cards joined by their normalised English name
 * @param printCodeJoins         cards joined through one of their print codes
 * @param unjoinedPasscodes      cards that could not be joined (they keep their English name), in file order
 * @param unreachedKonamiIds     Konami IDs of the English index that no card reaches (to ask the network, once each)
 * @param konamiIdConflicts      Konami IDs wanted by two cards: the first card keeps it
 * @param conflictDetails        one line for each refused claim, for the log
 * @param fieldNameDisagreements cards whose {@code konami_id} is not among the IDs of their English name
 * @param placeholderKonamiIds   zero or negative Konami IDs of the English index (placeholders, never claimed)
 * @param skippedSourceCards     the cards of the file that could not be read
 */
public record BuildReport(int cardCount, int fieldJoins, int exactJoins, int normalizedJoins, int printCodeJoins,
                          List<String> unjoinedPasscodes, List<Integer> unreachedKonamiIds, int konamiIdConflicts,
                          List<String> conflictDetails, List<String> fieldNameDisagreements, int placeholderKonamiIds,
                          List<String> skippedSourceCards) {
}
