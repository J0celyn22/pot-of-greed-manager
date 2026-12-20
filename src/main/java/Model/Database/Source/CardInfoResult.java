package Model.Database.Source;

import java.util.List;

/**
 * What reading a card file gave: the cards, and one line for each card that was skipped (and why).
 */
public record CardInfoResult(List<SourceCard> cards, List<String> skipped) {
}
