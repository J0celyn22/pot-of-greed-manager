package Model.CardsLists;

/**
 * Reads the card part of a line of the compact OuicheList ({@code ouichelist.md}, "Saved files: grammar"):
 * {@code code[,*N][|condition|rarity[|printcode]]}, without the {@code Nx} copies prefix. The fourth field is the
 * edition ({@code [S4-91]}); in the other files read by {@link CardElement} that position holds the tags, which is
 * why this reader is used only for a file that starts with the compact format line.
 */
final class CompactLineReader {

    /**
     * The first line of every compact file is this text followed by the format number.
     */
    static final String FORMAT_LINE_PREFIX = "#OuicheList compact format";

    private CompactLineReader() {
    }

    /**
     * Returns {@code true} when {@code firstLine} is the format line of a compact file.
     */
    static boolean isFormatLine(String firstLine) {
        return firstLine != null && firstLine.trim().startsWith(FORMAT_LINE_PREFIX);
    }

    /**
     * Builds the element of one compact card line. Fields after the fourth are ignored, so that a later
     * format may add some without breaking this reader.
     *
     * @param text the line without its copies prefix
     * @return the element, with the print code set on its card when the fourth field is not empty
     * @throws Exception if the card cannot be created
     */
    static CardElement readCard(String text) throws Exception {
        String[] fields = text.split("\\|", -1);
        if (fields.length < 4) {
            return new CardElement(text);
        }
        CardElement element = new CardElement(String.join("|", fields[0], fields[1], fields[2]));
        String printCode = fields[3].trim();
        if (!printCode.isEmpty()) {
            element.getCard().setPrintCode(printCode);
        }
        return element;
    }
}
