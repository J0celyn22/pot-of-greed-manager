package Model.Database.Store;

import java.util.List;

/**
 * The schema (version 1) and the statements of the card store. The text is the same as the phone's
 * {@code CardStoreSql} ({@code card-database.md} section 5, {@code [S4-93]}), so that one file layout serves both
 * applications; {@code src/test/resources/card-store-schema-v1.sql} is the reference copy and a test compares them.
 * The numbers stored in {@code card.join_kind} are never renumbered (see {@link JoinCodes}).
 */
public final class CardStoreSql {

    public static final int SCHEMA_VERSION = 1;

    public static final List<String> SCHEMA = List.of(
            "CREATE TABLE meta (key TEXT PRIMARY KEY, value TEXT NOT NULL)",
            "CREATE TABLE fetch_log (key TEXT PRIMARY KEY, status INTEGER NOT NULL, epoch TEXT NOT NULL, fetched_at INTEGER NOT NULL)",
            "CREATE TABLE card (passcode INTEGER PRIMARY KEY, name_en TEXT NOT NULL, join_kind INTEGER NOT NULL)",
            "CREATE TABLE artwork (image_id INTEGER PRIMARY KEY, passcode INTEGER NOT NULL REFERENCES card(passcode), number INTEGER NOT NULL, UNIQUE (passcode, number))",
            "CREATE TABLE konami (konami_id INTEGER PRIMARY KEY, passcode INTEGER NOT NULL REFERENCES card(passcode), position INTEGER NOT NULL)",
            "CREATE TABLE konami_answer (konami_id INTEGER PRIMARY KEY, passcode INTEGER NOT NULL)",
            "CREATE TABLE card_name (passcode INTEGER NOT NULL REFERENCES card(passcode), language TEXT NOT NULL, name TEXT NOT NULL, PRIMARY KEY (passcode, language)) WITHOUT ROWID",
            "CREATE TABLE card_set (passcode INTEGER NOT NULL REFERENCES card(passcode), set_code TEXT NOT NULL, PRIMARY KEY (passcode, set_code)) WITHOUT ROWID",
            "CREATE TABLE card_fact (passcode INTEGER NOT NULL REFERENCES card(passcode), key TEXT NOT NULL, value TEXT NOT NULL, PRIMARY KEY (passcode, key)) WITHOUT ROWID",
            "CREATE TABLE print_code (set_code TEXT NOT NULL, suffix TEXT NOT NULL, konami_id INTEGER NOT NULL, PRIMARY KEY (set_code, suffix)) WITHOUT ROWID",
            "CREATE INDEX print_code_konami ON print_code(konami_id)"
    );

    /**
     * The tables rewritten by {@code saveIndex}, children first.
     */
    public static final List<String> INDEX_TABLES = List.of("card_fact", "card_set", "card_name", "konami", "artwork", "card");

    public static final String SELECT_META = "SELECT value FROM meta WHERE key = ?";
    public static final String REPLACE_META = "INSERT OR REPLACE INTO meta(key, value) VALUES (?, ?)";
    public static final String INSERT_CARD = "INSERT INTO card(passcode, name_en, join_kind) VALUES (?, ?, ?)";
    public static final String INSERT_ARTWORK = "INSERT INTO artwork(image_id, passcode, number) VALUES (?, ?, ?)";
    public static final String INSERT_KONAMI = "INSERT INTO konami(konami_id, passcode, position) VALUES (?, ?, ?)";
    public static final String INSERT_NAME = "INSERT INTO card_name(passcode, language, name) VALUES (?, ?, ?)";
    public static final String INSERT_SET = "INSERT OR IGNORE INTO card_set(passcode, set_code) VALUES (?, ?)";
    public static final String INSERT_FACT = "INSERT OR REPLACE INTO card_fact(passcode, key, value) VALUES (?, ?, ?)";
    public static final String SELECT_CARDS = "SELECT passcode, name_en, join_kind FROM card ORDER BY passcode";
    public static final String SELECT_ARTWORKS = "SELECT image_id, passcode, number FROM artwork";
    public static final String SELECT_KONAMI = "SELECT konami_id, passcode, position FROM konami";
    public static final String SELECT_NAMES = "SELECT passcode, language, name FROM card_name";
    public static final String SELECT_SETS = "SELECT passcode, set_code FROM card_set";
    public static final String SELECT_FACTS_OF = "SELECT key, value FROM card_fact WHERE passcode = ? ORDER BY key";
    public static final String SELECT_ALL_FACTS = "SELECT passcode, key, value FROM card_fact ORDER BY passcode, key";
    // Desktop only, outside the schema shared with the phone: the content of the manual print code files.
    public static final String CREATE_MANUAL_PRINT_CODES = "CREATE TABLE IF NOT EXISTS print_code_manual (print_code TEXT NOT NULL, position INTEGER NOT NULL, konami_id INTEGER NOT NULL, PRIMARY KEY (print_code, position)) WITHOUT ROWID";
    public static final String DELETE_MANUAL_PRINT_CODES = "DELETE FROM print_code_manual";
    public static final String INSERT_MANUAL_PRINT_CODE = "INSERT INTO print_code_manual(print_code, position, konami_id) VALUES (?, ?, ?)";
    public static final String SELECT_MANUAL_PRINT_CODES = "SELECT print_code, konami_id FROM print_code_manual ORDER BY print_code, position";

    public static final String DELETE_PRINT_CODES = "DELETE FROM print_code WHERE set_code = ?";
    public static final String INSERT_PRINT_CODE = "INSERT OR REPLACE INTO print_code(set_code, suffix, konami_id) VALUES (?, ?, ?)";
    public static final String SELECT_SET_CODES = "SELECT DISTINCT set_code FROM print_code";
    public static final String SELECT_PRINT_CODES = "SELECT set_code, suffix, konami_id FROM print_code";
    public static final String SELECT_ANSWERS = "SELECT konami_id, passcode FROM konami_answer";
    public static final String REPLACE_ANSWER = "INSERT OR REPLACE INTO konami_answer(konami_id, passcode) VALUES (?, ?)";
    public static final String DELETE_ANSWER = "DELETE FROM konami_answer WHERE konami_id = ?";
    public static final String DELETE_NEGATIVES = "DELETE FROM fetch_log WHERE status = 404";
    public static final String INSERT_NEGATIVE = "INSERT OR REPLACE INTO fetch_log(key, status, epoch, fetched_at) VALUES (?, 404, ?, ?)";
    public static final String SELECT_NEGATIVES = "SELECT key, epoch FROM fetch_log WHERE status = 404";

    private CardStoreSql() {
    }
}
