package Model.Database.Store;

/**
 * The database file was written by a newer program: it is refused and left untouched ({@code card-database.md} section 5).
 */
public class NewerSchemaException extends StoreException {

    public NewerSchemaException(String message) {
        super(message);
    }
}
