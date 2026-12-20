package Model.Database.Store;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;

/**
 * {@link SqlExecutor} over one JDBC connection (sqlite-jdbc). The Desktop reads on the JavaFX thread while the update
 * writes on a background thread, so every call, and a whole transaction, holds one lock: a reader never sees half of a
 * transaction, and two threads never use the connection together.
 */
public final class JdbcSqlExecutor implements SqlExecutor {

    private final Connection connection;
    private final ReentrantLock lock = new ReentrantLock();
    private int depth;

    public JdbcSqlExecutor(Connection connection) {
        this.connection = connection;
        try {
            connection.setAutoCommit(true);
        } catch (SQLException exception) {
            throw new StoreException("Cannot prepare the database connection", exception);
        }
    }

    private static void bind(PreparedStatement statement, List<Object> arguments) throws SQLException {
        for (int position = 0; position < arguments.size(); position++) {
            Object value = arguments.get(position);
            if (value == null) {
                statement.setNull(position + 1, Types.NULL);
            } else if (value instanceof Long longValue) {
                statement.setLong(position + 1, longValue);
            } else if (value instanceof Integer integerValue) {
                statement.setLong(position + 1, integerValue.longValue());
            } else {
                statement.setString(position + 1, value.toString());
            }
        }
    }

    @Override
    public void execute(String sql, Object... arguments) {
        lock.lock();
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            bind(statement, List.of(arguments));
            statement.execute();
        } catch (SQLException exception) {
            throw new StoreException("SQL failed: " + sql, exception);
        } finally {
            lock.unlock();
        }
    }

    @Override
    public void executeBatch(String sql, List<List<Object>> rows) {
        lock.lock();
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            for (List<Object> row : rows) {
                bind(statement, row);
                statement.addBatch();
            }
            statement.executeBatch();
        } catch (SQLException exception) {
            throw new StoreException("SQL batch failed: " + sql, exception);
        } finally {
            lock.unlock();
        }
    }

    @Override
    public List<List<Object>> query(String sql, Object... arguments) {
        lock.lock();
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            bind(statement, List.of(arguments));
            try (ResultSet result = statement.executeQuery()) {
                int columnCount = result.getMetaData().getColumnCount();
                List<List<Object>> rows = new ArrayList<>();
                while (result.next()) {
                    List<Object> row = new ArrayList<>(columnCount);
                    for (int column = 1; column <= columnCount; column++) {
                        Object value = result.getObject(column);
                        row.add(value instanceof Integer integerValue ? Long.valueOf(integerValue) : value);
                    }
                    rows.add(row);
                }
                return rows;
            }
        } catch (SQLException exception) {
            throw new StoreException("SQL query failed: " + sql, exception);
        } finally {
            lock.unlock();
        }
    }

    @Override
    public <T> T transaction(Supplier<T> block) {
        lock.lock();
        try {
            if (depth > 0) {
                return block.get();
            }
            depth++;
            try {
                connection.setAutoCommit(false);
                T result = block.get();
                connection.commit();
                return result;
            } catch (RuntimeException | Error failure) {
                rollBack(failure);
                throw failure;
            } catch (SQLException failure) {
                rollBack(failure);
                throw new StoreException("Transaction failed", failure);
            } finally {
                depth--;
                restoreAutoCommit();
            }
        } finally {
            lock.unlock();
        }
    }

    private void rollBack(Throwable failure) {
        try {
            connection.rollback();
        } catch (SQLException rollbackFailure) {
            failure.addSuppressed(rollbackFailure);
        }
    }

    private void restoreAutoCommit() {
        try {
            connection.setAutoCommit(true);
        } catch (SQLException exception) {
            throw new StoreException("Cannot end the transaction", exception);
        }
    }
}
