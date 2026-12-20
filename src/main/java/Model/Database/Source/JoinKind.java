package Model.Database.Source;

/**
 * How a card got its Konami IDs.
 */
public enum JoinKind {
    /**
     * By the {@code misc_info.konami_id} of the card file (an ID join, no name involved).
     */
    KONAMI_FIELD,
    EXACT_NAME,
    NORMALIZED_NAME,
    /**
     * Through one of the card's print codes.
     */
    PRINT_CODE,
    /**
     * Through a Konami ID asked from the network ({@code cardinfo.php?konami_id=}), because no card reached it otherwise.
     */
    KONAMI_REQUEST,
    NONE
}
