package Model.Database;

import Model.Database.Store.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;

import static Model.FilePaths.databaseDir;

/**
 * Owns the one card store of the application: the SQLite file {@code <databaseDir>/cards.sqlite}
 * ({@code card-database.md} section 5), opened on first use. The first time a store is opened, the small state files
 * of the earlier versions are imported once ({@link LegacyStateImport}).
 */
public final class CardStores {

    private static final Logger logger = LoggerFactory.getLogger(CardStores.class);
    private static final String FILE_NAME = "cards.sqlite";

    private static CardStore shared;

    private CardStores() {
    }

    /**
     * @return the store of the application, opened on the first call
     */
    public static synchronized CardStore shared() {
        if (shared == null) {
            shared = open(databaseDir.resolve(FILE_NAME));
            LegacyStateImport.run(shared, databaseDir);
        }
        return shared;
    }

    /**
     * Makes the given store the one of the application (tests). Pass {@code null} to open the real file again at the next
     * use.
     */
    public static synchronized void useForTests(CardStore store) {
        shared = store;
    }

    /**
     * Opens the SQLite store of a file. A file that cannot be read as a database is moved aside and a new one is
     * created, since everything in it can be built again from the downloaded files; a file written by a newer program is
     * refused.
     */
    static CardStore open(Path file) {
        try {
            Files.createDirectories(file.getParent());
            return tryOpen(file);
        } catch (NewerSchemaException exception) {
            throw exception;
        } catch (StoreException | IOException | SQLException exception) {
            logger.warn("The card database {} cannot be used ({}): it is moved aside and a new one is created", file,
                    exception.getMessage());
            moveAside(file);
            try {
                return tryOpen(file);
            } catch (SQLException newException) {
                throw new StoreException("Cannot create the card database " + file, newException);
            }
        }
    }

    private static CardStore tryOpen(Path file) throws SQLException {
        Connection connection = DriverManager.getConnection("jdbc:sqlite:" + file);
        try {
            return new SqlCardStore(new JdbcSqlExecutor(connection));
        } catch (RuntimeException exception) {
            connection.close();
            throw exception;
        }
    }

    private static void moveAside(Path file) {
        try {
            Files.move(file, file.resolveSibling(FILE_NAME + ".damaged-" + System.currentTimeMillis()));
        } catch (IOException exception) {
            logger.warn("Could not move the damaged card database aside: {}", exception.getMessage());
        }
    }
}
