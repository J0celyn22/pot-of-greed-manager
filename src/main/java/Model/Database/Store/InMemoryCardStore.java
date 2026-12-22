package Model.Database.Store;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Keeps everything in memory: for tests, and as the reference of the {@link CardStore} contract. A failed transaction is
 * rolled back.
 */
public final class InMemoryCardStore implements CardStore {
    private final Map<String, java.util.List<Integer>> manualPrintCodes = new LinkedHashMap<>();

    private Map<String, String> metaValues = new HashMap<>();
    private IndexRows rows;
    private Map<String, Map<String, Integer>> printCodes = new HashMap<>();
    private Map<Integer, String> answers = new HashMap<>();
    private Map<String, String> negatives = new HashMap<>();

    @Override
    public synchronized <T> T inTransaction(Supplier<T> block) {
        Map<String, String> savedMeta = new HashMap<>(metaValues);
        IndexRows savedRows = rows;
        Map<String, Map<String, Integer>> savedPrintCodes = new HashMap<>(printCodes);
        Map<Integer, String> savedAnswers = new HashMap<>(answers);
        Map<String, String> savedNegatives = new HashMap<>(negatives);
        try {
            return block.get();
        } catch (RuntimeException | Error failure) {
            metaValues = savedMeta;
            rows = savedRows;
            printCodes = savedPrintCodes;
            answers = savedAnswers;
            negatives = savedNegatives;
            throw failure;
        }
    }

    @Override
    public synchronized String meta(String key) {
        return metaValues.get(key);
    }

    @Override
    public synchronized void setMeta(String key, String value) {
        metaValues.put(key, value);
    }

    @Override
    public synchronized void saveIndex(IndexInput input) {
        rows = IndexRows.from(input);
        metaValues.put("languages", String.join(",", rows.languages()));
    }

    @Override
    public synchronized StoredCardIndex loadIndex() {
        return rows == null ? null : rows.toIndex();
    }

    @Override
    public synchronized Map<String, String> facts(String passcode) {
        Map<String, String> result = new LinkedHashMap<>();
        if (rows != null) {
            long wanted = Long.parseLong(passcode.trim());
            for (IndexRows.FactRow row : rows.facts()) {
                if (row.passcode() == wanted) {
                    result.put(row.key(), row.value());
                }
            }
        }
        return result;
    }

    @Override
    public synchronized Map<String, Map<String, String>> factsOfAllCards() {
        Map<String, Map<String, String>> result = new LinkedHashMap<>();
        if (rows != null) {
            for (IndexRows.FactRow row : rows.facts()) {
                result.computeIfAbsent(Long.toString(row.passcode()), key -> new LinkedHashMap<>())
                        .put(row.key(), row.value());
            }
        }
        return result;
    }

    @Override
    public synchronized void putPrintCodes(String setCode, Map<String, Integer> suffixes) {
        printCodes.put(setCode, new HashMap<>(suffixes));
    }

    @Override
    public synchronized void removePrintCodes(String setCode) {
        printCodes.remove(setCode);
    }

    @Override
    public synchronized Set<String> heldSetCodes() {
        return Set.copyOf(printCodes.keySet());
    }

    @Override
    public synchronized PrintCodeTable loadPrintCodeTable() {
        PrintCodeTable table = new PrintCodeTable();
        for (Map.Entry<String, Map<String, Integer>> entry : printCodes.entrySet()) {
            table.addSet(entry.getKey(), new HashMap<>(entry.getValue()));
        }
        return table;
    }

    @Override
    public synchronized Map<Integer, String> konamiAnswers() {
        return new HashMap<>(answers);
    }

    @Override
    public synchronized void putKonamiAnswer(int konamiId, String passcode) {
        answers.put(konamiId, passcode);
    }

    @Override
    public synchronized void removeKonamiAnswer(int konamiId) {
        answers.remove(konamiId);
    }

    @Override
    public synchronized Map<String, String> loadNegatives() {
        return new HashMap<>(negatives);
    }

    @Override
    public synchronized void saveNegatives(Map<String, String> negatives) {
        this.negatives = new HashMap<>(negatives);
    }

    @Override
    public void replaceManualPrintCodes(Map<String, java.util.List<Integer>> codes) {
        manualPrintCodes.clear();
        manualPrintCodes.putAll(codes);
    }

    @Override
    public Map<String, java.util.List<Integer>> loadManualPrintCodes() {
        return new LinkedHashMap<>(manualPrintCodes);
    }
}
