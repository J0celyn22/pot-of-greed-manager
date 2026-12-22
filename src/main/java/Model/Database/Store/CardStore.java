package Model.Database.Store;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

/**
 * The persistent card store ({@code card-database.md} section 5): one SQLite file, the same schema as the phone. The
 * application uses {@link SqlCardStore}; tests can use {@link InMemoryCardStore}, which is also the reference of the
 * contract. Every method may block on the disk: call them off the JavaFX thread.
 */
public interface CardStore {

    /**
     * All changes of the block are saved together or not at all.
     */
    <T> T inTransaction(Supplier<T> block);

    String meta(String key);

    void setMeta(String key, String value);

    /**
     * Replaces the whole derived index (cards, artworks, Konami IDs, names, set codes, facts) in one transaction.
     */
    void saveIndex(IndexInput input);

    /**
     * The stored index, or {@code null} when none was saved. Does not read the card file again.
     */
    StoredCardIndex loadIndex();

    Map<String, String> facts(String passcode);

    /**
     * The facts of every card (pass code to key to value): one query for the whole table.
     */
    Map<String, Map<String, String>> factsOfAllCards();

    /**
     * Replaces the rows of one set file (a set file that changed).
     */
    void putPrintCodes(String setCode, Map<String, Integer> suffixes);

    void removePrintCodes(String setCode);

    Set<String> heldSetCodes();

    PrintCodeTable loadPrintCodeTable();

    /**
     * Replaces the whole content of the manual print code table (print code to Konami IDs, in order).
     */
    void replaceManualPrintCodes(Map<String, List<Integer>> codes);

    Map<String, List<Integer>> loadManualPrintCodes();

    /**
     * Pass codes answered by {@code cardinfo.php?konami_id=}, kept until a manifest names the Konami ID.
     */
    Map<Integer, String> konamiAnswers();

    void putKonamiAnswer(int konamiId, String passcode);

    void removeKonamiAnswer(int konamiId);

    /**
     * The "not found" answers: key to the ygoprodeck {@code database_version} it was recorded under.
     */
    Map<String, String> loadNegatives();

    void saveNegatives(Map<String, String> negatives);
}
