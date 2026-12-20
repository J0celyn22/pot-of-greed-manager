package Model.Database.Store;

import Model.Database.Source.JoinKind;

/**
 * The numbers stored in {@code card.join_kind}. They are in the file and shared with the phone: never renumber.
 */
public final class JoinCodes {

    private JoinCodes() {
    }

    public static int code(JoinKind kind) {
        return switch (kind) {
            case NONE -> 0;
            case EXACT_NAME -> 1;
            case NORMALIZED_NAME -> 2;
            case PRINT_CODE -> 3;
            case KONAMI_REQUEST -> 4;
            case KONAMI_FIELD -> 5;
        };
    }

    public static JoinKind kind(int code) {
        return switch (code) {
            case 1 -> JoinKind.EXACT_NAME;
            case 2 -> JoinKind.NORMALIZED_NAME;
            case 3 -> JoinKind.PRINT_CODE;
            case 4 -> JoinKind.KONAMI_REQUEST;
            case 5 -> JoinKind.KONAMI_FIELD;
            default -> JoinKind.NONE;
        };
    }
}
