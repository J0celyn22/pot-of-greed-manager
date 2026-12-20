package Model.Database.Store;

import Model.Database.Source.PrintCodeLookup;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * The print code table: every set file of ygoresources ({@code LOB-EN} to suffix to Konami ID), read from the store in
 * one query.
 */
public final class PrintCodeTable implements PrintCodeLookup {

    private final Map<String, Map<String, Integer>> suffixesBySet = new HashMap<>();
    private SetCodeSplitter splitter;

    public int setCount() {
        return suffixesBySet.size();
    }

    public int printCodeCount() {
        int count = 0;
        for (Map<String, Integer> suffixes : suffixesBySet.values()) {
            count += suffixes.size();
        }
        return count;
    }

    public Set<String> setCodes() {
        return suffixesBySet.keySet();
    }

    public void addSet(String setCode, Map<String, Integer> suffixes) {
        suffixesBySet.put(setCode, suffixes);
        splitter = null;
    }

    /**
     * The suffixes of one set with the Konami ID of each, or {@code null} for a set that is not held.
     */
    public Map<String, Integer> suffixesOf(String setCode) {
        return suffixesBySet.get(setCode);
    }

    @Override
    public Integer konamiIdFor(String printCode) {
        if (splitter == null) {
            splitter = new SetCodeSplitter(suffixesBySet.keySet());
        }
        String[] parts = splitter.split(printCode);
        if (parts == null) {
            return null;
        }
        Map<String, Integer> suffixes = suffixesBySet.get(parts[0]);
        return suffixes == null ? null : suffixes.get(parts[1]);
    }
}
