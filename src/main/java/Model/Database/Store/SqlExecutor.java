package Model.Database.Store;

import java.util.List;
import java.util.function.Supplier;

/**
 * The few SQL operations the card store needs, so that the store logic does not depend on one database engine
 * ({@code card-database.md} section 5). Every method may block on the disk: call them off the JavaFX thread.
 */
public interface SqlExecutor {

    void execute(String sql, Object... arguments);

    /**
     * Runs the same statement for many rows (one prepared statement), inside the current transaction.
     */
    void executeBatch(String sql, List<List<Object>> rows);

    /**
     * @return one list per row; integers are returned as {@link Long}, text as {@link String}
     */
    List<List<Object>> query(String sql, Object... arguments);

    /**
     * Commits when the block returns, rolls back when it throws. A nested call joins the outer transaction.
     */
    <T> T transaction(Supplier<T> block);
}
