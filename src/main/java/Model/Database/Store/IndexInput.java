package Model.Database.Store;

import Model.Database.Source.BuildResult;
import Model.Database.Source.SourceCard;

import java.util.List;
import java.util.Map;

/**
 * Everything {@link CardStore#saveIndex(IndexInput)} writes: the join, the cards of the card file (artworks, set codes,
 * facts) and the name of each card in each language.
 *
 * @param languages       the language codes of the name indexes, in the order they are listed
 * @param result          the join of the cards with their Konami IDs
 * @param sourceCards     the cards of the card file (after the format overlays)
 * @param namesByPasscode for each pass code, the name in each language (see {@link LanguageNames})
 */
public record IndexInput(List<String> languages, BuildResult result, List<SourceCard> sourceCards,
                         Map<String, Map<String, String>> namesByPasscode) {
}
