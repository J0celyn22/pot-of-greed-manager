package Model.Database;

import Model.Database.Store.CardStore;
import Model.Database.Store.PrintCodeTable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URISyntaxException;
import java.util.*;

import static Model.FilePaths.databaseDir;

/**
 * The print codes ({@code LOB-EN005}) and the Konami ID of each, read from the {@code print_code} table of the card store
 * ({@code card-database.md} section 5) instead of the 4,000 set files. The table is filled from the set files that the
 * store does not hold yet (see {@link PrintCodeImporter}) and by every set file that is downloaded.
 */
public class PrintCodeToKonamiId {
    private static final Logger logger = LoggerFactory.getLogger(PrintCodeToKonamiId.class);
    private static Map<String, List<String>> sharedPrintCodes = Map.of();
    private static HashMap<String, String> printCodeToKonamiId;
    private static HashMap<String, List<String>> konamiIdToPrintCodes;

    /**
     * Retrieves the map of print codes to their corresponding Konami IDs, building it first when needed.
     *
     * @return a map of print codes to Konami IDs
     */
    public static HashMap<String, String> getPrintCodeToKonamiId() throws URISyntaxException {
        if (printCodeToKonamiId == null) {
            createKonamiIdPrintCodeMaps();
        }
        return printCodeToKonamiId;
    }

    /**
     * Sets the map of print codes to their corresponding Konami IDs.
     *
     * @param printCodeToKonamiId the map of print codes to Konami IDs
     */
    public void setPrintCodeToKonamiId(HashMap<String, String> printCodeToKonamiId) {
        PrintCodeToKonamiId.printCodeToKonamiId = printCodeToKonamiId;
    }

    /**
     * Retrieves the map of Konami IDs to the lists of their print codes, building it first when needed. Each list is
     * sorted, so that the order does not depend on the order in which the rows were read.
     *
     * @return a map of Konami IDs to lists of print codes
     */
    public static HashMap<String, List<String>> getKonamiIdToPrintCodes() throws URISyntaxException {
        if (konamiIdToPrintCodes == null) {
            createKonamiIdPrintCodeMaps();
        }
        return konamiIdToPrintCodes;
    }

    /**
     * Sets the map of Konami IDs to their corresponding print codes.
     *
     * @param konamiIdToPrintCodes the map of Konami IDs to lists of print codes
     */
    public void setKonamiIdToPrintCodes(HashMap<String, List<String>> konamiIdToPrintCodes) {
        PrintCodeToKonamiId.konamiIdToPrintCodes = konamiIdToPrintCodes;
    }

    /**
     * Builds the two maps from the print code table of the card store. The set files the store does not hold are read
     * (and downloaded when absent) first; with every set stored, this is one query and no file is read.
     */
    public static void createKonamiIdPrintCodeMaps() throws URISyntaxException {
        CardStore store = CardStores.shared();
        PrintCodeImporter.importMissing(store, Database.openSets("_sets.txt"));
        store.replaceManualPrintCodes(ManualPrintCodes.read(databaseDir.resolve(ManualPrintCodes.DIRECTORY_NAME)));
        createKonamiIdPrintCodeMaps(store.loadPrintCodeTable(), store.loadManualPrintCodes());
    }

    /**
     * The Konami IDs of a print code that names several cards ({@code [S4-131]}).
     *
     * @return the Konami IDs, or an empty list for a print code that names one card or none
     */
    public static List<String> candidatesOf(String printCode) {
        if (printCode == null) {
            return List.of();
        }
        return sharedPrintCodes.getOrDefault(printCode.trim().toUpperCase(), List.of());
    }

    /**
     * Builds the two maps from a print code table. When two sets give the same print code, the set code that sorts first
     * wins.
     */
    static void createKonamiIdPrintCodeMaps(PrintCodeTable table) {
        createKonamiIdPrintCodeMaps(table, Map.of());
    }

    /**
     * Same, completed by the manual print codes. A manual entry replaces the value of the set files; a different value
     * is logged. The first Konami ID of an entry is the one the print code gives where a single card is expected.
     */
    static void createKonamiIdPrintCodeMaps(PrintCodeTable table, Map<String, List<Integer>> manual) {
        HashMap<String, String> byPrintCode = new HashMap<>();
        HashMap<String, List<String>> byKonamiId = new HashMap<>();
        for (String setCode : new TreeSet<>(table.setCodes())) {
            for (String suffix : new TreeSet<>(table.suffixesOf(setCode).keySet())) {
                String printCode = setCode + suffix;
                String konamiId = Integer.toString(table.suffixesOf(setCode).get(suffix));
                byPrintCode.putIfAbsent(printCode, konamiId);
                byKonamiId.computeIfAbsent(konamiId, key -> new ArrayList<>()).add(printCode);
            }
        }
        Map<String, List<String>> shared = new HashMap<>();
        for (Map.Entry<String, List<Integer>> entry : manual.entrySet()) {
            addManualPrintCode(entry.getKey(), entry.getValue(), byPrintCode, byKonamiId, shared);
        }
        printCodeToKonamiId = byPrintCode;
        konamiIdToPrintCodes = byKonamiId;
        sharedPrintCodes = shared;
    }

    private static void addManualPrintCode(String printCode, List<Integer> manualIds,
                                           Map<String, String> byPrintCode, Map<String, List<String>> byKonamiId,
                                           Map<String, List<String>> shared) {
        List<String> konamiIds = manualIds.stream().map(String::valueOf).toList();
        String siteId = byPrintCode.put(printCode, konamiIds.get(0));
        if (siteId != null && (konamiIds.size() > 1 || !siteId.equals(konamiIds.get(0)))) {
            logger.warn("Manual print code {} gives {} where the set files give {}", printCode, konamiIds, siteId);
        }
        if (siteId != null && byKonamiId.containsKey(siteId)) {
            byKonamiId.get(siteId).remove(printCode);
        }
        for (String konamiId : konamiIds) {
            List<String> printCodes = byKonamiId.computeIfAbsent(konamiId, key -> new ArrayList<>());
            if (!printCodes.contains(printCode)) {
                printCodes.add(printCode);
                printCodes.sort(null);
            }
        }
        if (konamiIds.size() > 1) {
            shared.put(printCode, konamiIds);
        }
    }

    /**
     * Returns a sorted, deduplicated list of set-name prefixes derived from all known set codes: each set code
     * (e.g. {@code "LOB-EN"}) is cut at its first {@code '-'} ({@code "LOB"}). The result is suitable for autocomplete
     * suggestions.
     *
     * @return sorted list of unique set-name prefixes
     */
    public static List<String> getSetNames() throws URISyntaxException {
        if (printCodeToKonamiId == null) {
            createKonamiIdPrintCodeMaps();
        }
        TreeSet<String> names = new TreeSet<>();
        for (String code : CardStores.shared().heldSetCodes()) {
            int dash = code.indexOf('-');
            names.add(dash > 0 ? code.substring(0, dash) : code);
        }
        return new ArrayList<>(names);
    }

    /**
     * Returns a string representation of the mapping of print codes to Konami IDs, one "(printCode, konamiId)" per line.
     */
    public String toString() {
        StringBuilder result = new StringBuilder();
        for (String key : printCodeToKonamiId.keySet()) {
            result.append("(").append(key).append(", ").append(printCodeToKonamiId.get(key)).append(")\n");
        }
        return result.toString();
    }
}
