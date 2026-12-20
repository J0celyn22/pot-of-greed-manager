package Model.Database.Source;

/**
 * The base cards with an overlay merged in, how many cards of the overlay were found in the base, and how many were not.
 */
public record OverlayResult(CardInfoResult result, int matched, int unknown) {
}
