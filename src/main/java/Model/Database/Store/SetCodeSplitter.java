package Model.Database.Store;

import java.util.*;

/**
 * Splits a print code ({@code LOB-EN005}) into its set code ({@code LOB-EN}) and its suffix ({@code 005}), trying the
 * longest known set code first.
 */
final class SetCodeSplitter {

    private final List<String> codesLongestFirst;

    SetCodeSplitter(Collection<String> setCodes) {
        codesLongestFirst = new ArrayList<>(setCodes);
        codesLongestFirst.sort(Comparator.comparingInt(String::length).reversed());
    }

    /**
     * @return the set code and the upper-case suffix, or {@code null} when no known set code starts the print code
     */
    String[] split(String printCode) {
        String upper = printCode.trim().toUpperCase(Locale.ROOT);
        for (String code : codesLongestFirst) {
            if (upper.length() > code.length() && upper.startsWith(code.toUpperCase(Locale.ROOT))) {
                return new String[]{code, upper.substring(code.length())};
            }
        }
        return null;
    }
}
