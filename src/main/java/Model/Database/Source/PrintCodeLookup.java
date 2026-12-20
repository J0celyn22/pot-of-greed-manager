package Model.Database.Source;

/**
 * The print code table: a print code ({@code LOB-EN005}) gives a Konami ID. It is asked only for a card that no other join
 * reached, so a table that is slow to read is not read at all when every card is joined.
 */
@FunctionalInterface
public interface PrintCodeLookup {

    /**
     * @return the Konami ID of the print code, or {@code null} when the table does not know it
     */
    Integer konamiIdFor(String printCode);
}
