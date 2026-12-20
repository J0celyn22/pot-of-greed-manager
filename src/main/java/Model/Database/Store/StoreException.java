package Model.Database.Store;

/**
 * A failure of the card store that the caller cannot repair (the database file cannot be read or written, or it was
 * written by a newer program).
 */
public class StoreException extends RuntimeException {

    public StoreException(String message) {
        super(message);
    }

    public StoreException(String message, Throwable cause) {
        super(message, cause);
    }
}
