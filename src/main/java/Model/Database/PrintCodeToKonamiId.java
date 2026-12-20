package Model.Database;

import Model.Database.Store.CardStore;
import Model.Database.Store.PrintCodeTable;

import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.TreeSet;

/**
 * The print codes ({@code LOB-EN005}) and the Konami ID of each, read from the {@code print_code} table of the card store
 * ({@code card-database.md} section 5) instead of the 4,000 set files. The table is filled from the set files that the
 * store does not hold yet (see {@link PrintCodeImporter}) and by every set file that is downloaded.
 */
public class PrintCodeToKonamiId {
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
        createKonamiIdPrintCodeMaps(store.loadPrintCodeTable());
    }

    /**
     * Builds the two maps from a print code table. When two sets give the same print code, the set code that sorts first
     * wins.
     */
    static void createKonamiIdPrintCodeMaps(PrintCodeTable table) {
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
        printCodeToKonamiId = byPrintCode;
        konamiIdToPrintCodes = byKonamiId;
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
