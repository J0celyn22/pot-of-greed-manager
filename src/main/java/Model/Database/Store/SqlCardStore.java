package Model.Database.Store;

import java.util.*;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * {@link CardStore} over any SQL engine. All the logic is here, so one contract test serves every engine.
 */
public final class SqlCardStore implements CardStore {

    private final SqlExecutor sql;
    private final LongSupplier clock;

    public SqlCardStore(SqlExecutor sql) {
        this(sql, System::currentTimeMillis);
    }

    SqlCardStore(SqlExecutor sql, LongSupplier clock) {
        this.sql = sql;
        this.clock = clock;
        sql.transaction(() -> {
            createOrCheckSchema();
            return null;
        });
    }

    private static <R> List<List<Object>> mapRows(List<R> rows, java.util.function.Function<R, List<? extends Object>> converter) {
        List<List<Object>> result = new ArrayList<>(rows.size());
        for (R row : rows) {
            result.add(new ArrayList<Object>(converter.apply(row)));
        }
        return result;
    }

    private void createOrCheckSchema() {
        List<List<Object>> rows = sql.query("PRAGMA user_version");
        long version = rows.isEmpty() ? 0L : (Long) rows.get(0).get(0);
        if (version == 0L) {
            for (String statement : CardStoreSql.SCHEMA) {
                sql.execute(statement);
            }
            sql.execute("PRAGMA user_version = " + CardStoreSql.SCHEMA_VERSION);
        } else if (version > CardStoreSql.SCHEMA_VERSION) {
            throw new NewerSchemaException("the card database is newer than this program (schema " + version
                    + "): update the program");
        }
        sql.execute(CardStoreSql.CREATE_MANUAL_PRINT_CODES);
    }

    @Override
    public <T> T inTransaction(Supplier<T> block) {
        return sql.transaction(block);
    }

    @Override
    public String meta(String key) {
        List<List<Object>> rows = sql.query(CardStoreSql.SELECT_META, key);
        return rows.isEmpty() ? null : (String) rows.get(0).get(0);
    }

    @Override
    public void setMeta(String key, String value) {
        sql.execute(CardStoreSql.REPLACE_META, key, value);
    }

    @Override
    public void saveIndex(IndexInput input) {
        IndexRows rows = IndexRows.from(input);
        sql.transaction(() -> {
            for (String table : CardStoreSql.INDEX_TABLES) {
                sql.execute("DELETE FROM " + table);
            }
            sql.executeBatch(CardStoreSql.INSERT_CARD, mapRows(rows.cards(),
                    row -> List.of(row.passcode(), row.nameEnglish(), (long) row.joinKind())));
            sql.executeBatch(CardStoreSql.INSERT_ARTWORK, mapRows(rows.artworks(),
                    row -> List.of(row.imageId(), row.passcode(), (long) row.number())));
            sql.executeBatch(CardStoreSql.INSERT_KONAMI, mapRows(rows.konamis(),
                    row -> List.of((long) row.konamiId(), row.passcode(), (long) row.position())));
            sql.executeBatch(CardStoreSql.INSERT_NAME, mapRows(rows.names(),
                    row -> List.of(row.passcode(), row.language(), row.name())));
            sql.executeBatch(CardStoreSql.INSERT_SET, mapRows(rows.sets(),
                    row -> List.of(row.passcode(), row.setCode())));
            sql.executeBatch(CardStoreSql.INSERT_FACT, mapRows(rows.facts(),
                    row -> List.of(row.passcode(), row.key(), row.value())));
            sql.execute(CardStoreSql.REPLACE_META, "languages", String.join(",", rows.languages()));
            sql.execute(CardStoreSql.REPLACE_META, "index_saved_at", Long.toString(clock.getAsLong()));
            return null;
        });
    }

    @Override
    public StoredCardIndex loadIndex() {
        String languageText = meta("languages");
        if (languageText == null) {
            return null;
        }
        List<String> languages = new ArrayList<>();
        for (String language : languageText.split(",")) {
            if (!language.isEmpty()) {
                languages.add(language);
            }
        }
        List<IndexRows.CardRow> cards = new ArrayList<>();
        for (List<Object> row : sql.query(CardStoreSql.SELECT_CARDS)) {
            cards.add(new IndexRows.CardRow((Long) row.get(0), (String) row.get(1), ((Long) row.get(2)).intValue()));
        }
        if (cards.isEmpty()) {
            return null;
        }
        List<IndexRows.ArtworkRow> artworks = new ArrayList<>();
        for (List<Object> row : sql.query(CardStoreSql.SELECT_ARTWORKS)) {
            artworks.add(new IndexRows.ArtworkRow((Long) row.get(0), (Long) row.get(1), ((Long) row.get(2)).intValue()));
        }
        List<IndexRows.KonamiRow> konamis = new ArrayList<>();
        for (List<Object> row : sql.query(CardStoreSql.SELECT_KONAMI)) {
            konamis.add(new IndexRows.KonamiRow(((Long) row.get(0)).intValue(), (Long) row.get(1), ((Long) row.get(2)).intValue()));
        }
        List<IndexRows.NameRow> names = new ArrayList<>();
        for (List<Object> row : sql.query(CardStoreSql.SELECT_NAMES)) {
            names.add(new IndexRows.NameRow((Long) row.get(0), (String) row.get(1), (String) row.get(2)));
        }
        List<IndexRows.SetRow> sets = new ArrayList<>();
        for (List<Object> row : sql.query(CardStoreSql.SELECT_SETS)) {
            sets.add(new IndexRows.SetRow((Long) row.get(0), (String) row.get(1)));
        }
        return new IndexRows(languages, cards, artworks, konamis, names, sets, List.of()).toIndex();
    }

    @Override
    public Map<String, String> facts(String passcode) {
        Map<String, String> result = new LinkedHashMap<>();
        for (List<Object> row : sql.query(CardStoreSql.SELECT_FACTS_OF, Long.parseLong(passcode.trim()))) {
            result.put((String) row.get(0), (String) row.get(1));
        }
        return result;
    }

    @Override
    public Map<String, Map<String, String>> factsOfAllCards() {
        Map<String, Map<String, String>> result = new LinkedHashMap<>();
        for (List<Object> row : sql.query(CardStoreSql.SELECT_ALL_FACTS)) {
            result.computeIfAbsent(Long.toString((Long) row.get(0)), key -> new LinkedHashMap<>())
                    .put((String) row.get(1), (String) row.get(2));
        }
        return result;
    }

    @Override
    public void putPrintCodes(String setCode, Map<String, Integer> suffixes) {
        sql.transaction(() -> {
            sql.execute(CardStoreSql.DELETE_PRINT_CODES, setCode);
            sql.executeBatch(CardStoreSql.INSERT_PRINT_CODE, mapRows(new ArrayList<>(suffixes.entrySet()),
                    entry -> List.of(setCode, entry.getKey(), (long) entry.getValue())));
            return null;
        });
    }

    @Override
    public void removePrintCodes(String setCode) {
        sql.execute(CardStoreSql.DELETE_PRINT_CODES, setCode);
    }

    @Override
    public void replaceManualPrintCodes(Map<String, List<Integer>> codes) {
        sql.transaction(() -> {
            sql.execute(CardStoreSql.DELETE_MANUAL_PRINT_CODES);
            for (Map.Entry<String, List<Integer>> entry : codes.entrySet()) {
                for (int position = 0; position < entry.getValue().size(); position++) {
                    sql.execute(CardStoreSql.INSERT_MANUAL_PRINT_CODE, entry.getKey(), (long) position,
                            (long) entry.getValue().get(position));
                }
            }
            return null;
        });
    }

    @Override
    public Map<String, List<Integer>> loadManualPrintCodes() {
        Map<String, List<Integer>> codes = new LinkedHashMap<>();
        for (List<Object> row : sql.query(CardStoreSql.SELECT_MANUAL_PRINT_CODES)) {
            codes.computeIfAbsent((String) row.get(0), key -> new ArrayList<>()).add(((Long) row.get(1)).intValue());
        }
        return codes;
    }

    @Override
    public Set<String> heldSetCodes() {
        return sql.query(CardStoreSql.SELECT_SET_CODES).stream()
                .map(row -> (String) row.get(0)).collect(Collectors.toSet());
    }

    @Override
    public PrintCodeTable loadPrintCodeTable() {
        Map<String, Map<String, Integer>> bySet = new HashMap<>();
        for (List<Object> row : sql.query(CardStoreSql.SELECT_PRINT_CODES)) {
            bySet.computeIfAbsent((String) row.get(0), key -> new HashMap<>())
                    .put((String) row.get(1), ((Long) row.get(2)).intValue());
        }
        PrintCodeTable table = new PrintCodeTable();
        for (Map.Entry<String, Map<String, Integer>> entry : bySet.entrySet()) {
            table.addSet(entry.getKey(), entry.getValue());
        }
        return table;
    }

    @Override
    public Map<Integer, String> konamiAnswers() {
        Map<Integer, String> result = new HashMap<>();
        for (List<Object> row : sql.query(CardStoreSql.SELECT_ANSWERS)) {
            result.put(((Long) row.get(0)).intValue(), Long.toString((Long) row.get(1)));
        }
        return result;
    }

    @Override
    public void putKonamiAnswer(int konamiId, String passcode) {
        sql.execute(CardStoreSql.REPLACE_ANSWER, (long) konamiId, Long.parseLong(passcode.trim()));
    }

    @Override
    public void removeKonamiAnswer(int konamiId) {
        sql.execute(CardStoreSql.DELETE_ANSWER, (long) konamiId);
    }

    @Override
    public Map<String, String> loadNegatives() {
        Map<String, String> result = new HashMap<>();
        for (List<Object> row : sql.query(CardStoreSql.SELECT_NEGATIVES)) {
            result.put((String) row.get(0), (String) row.get(1));
        }
        return result;
    }

    @Override
    public void saveNegatives(Map<String, String> negatives) {
        sql.transaction(() -> {
            sql.execute(CardStoreSql.DELETE_NEGATIVES);
            long now = clock.getAsLong();
            sql.executeBatch(CardStoreSql.INSERT_NEGATIVE, mapRows(new ArrayList<>(negatives.entrySet()),
                    entry -> List.of(entry.getKey(), entry.getValue(), now)));
            return null;
        });
    }
}
