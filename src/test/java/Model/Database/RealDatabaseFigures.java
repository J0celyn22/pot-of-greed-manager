package Model.Database;

import Model.Database.Source.*;
import Model.Database.Store.PrintCodeTable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The figures of {@code card-database.md} section 6 (acceptance numbers of the owner's data), computed from the card file,
 * the English name index and the print code table by running the real join ({@link CardIndexBuilder}) without any network
 * access. Used by the opt-in {@link RealDatabaseAcceptanceTest} and tested on small files by {@link RealDatabaseFiguresTest}.
 */
final class RealDatabaseFigures {

    /**
     * The figures of section 6, measured on the owner's files of 12/12/2026.
     */
    static final Figures SNAPSHOT_2026_12_12 = new Figures(14734, 14448, 77, 0, 0, 209, 31, 91, 1, 1, 4391, 255961);

    private RealDatabaseFigures() {
    }

    /**
     * Runs the join and reads the print code table; the table may be {@code null} (no print code join, no set count).
     */
    static Computed compute(CardInfoResult cardInfo, Map<String, List<Integer>> englishNames, PrintCodeTable table) {
        BuildResult built = CardIndexBuilder.build(cardInfo, englishNames, table);
        BuildReport report = built.report();
        Figures figures = new Figures(report.cardCount(), report.fieldJoins(), report.exactJoins(), report.normalizedJoins(),
                report.printCodeJoins(), report.unjoinedPasscodes().size(), report.unreachedKonamiIds().size(),
                report.placeholderKonamiIds(), report.konamiIdConflicts(), report.fieldNameDisagreements().size(),
                table == null ? 0 : table.setCount(), table == null ? 0 : table.printCodeCount());
        return new Computed(built, figures);
    }

    /**
     * The invariants that hold whatever the data: every card is counted in exactly one kind of join or as unjoined, a Konami
     * ID belongs to one card only, and the Konami ID map agrees with the cards.
     *
     * @return one line for each violated invariant; empty when all hold
     */
    static List<String> invariantProblems(BuildResult built) {
        List<String> problems = new ArrayList<>();
        BuildReport report = built.report();
        int counted = report.fieldJoins() + report.exactJoins() + report.normalizedJoins() + report.printCodeJoins()
                + report.unjoinedPasscodes().size();
        if (counted != report.cardCount()) {
            problems.add("joined (" + (counted - report.unjoinedPasscodes().size()) + ") + unjoined ("
                    + report.unjoinedPasscodes().size() + ") is " + counted + ", not the " + report.cardCount() + " cards");
        }
        if (built.cards().size() != report.cardCount()) {
            problems.add("the report counts " + report.cardCount() + " cards but the build lists " + built.cards().size());
        }
        Map<Integer, String> owner = new HashMap<>();
        int unjoinedWithIds = 0;
        int joinedWithoutIds = 0;
        for (BuiltCard card : built.cards()) {
            boolean unjoined = report.unjoinedPasscodes().contains(card.passcode());
            if (unjoined && !card.konamiIds().isEmpty()) {
                unjoinedWithIds++;
            }
            if (!unjoined && card.konamiIds().isEmpty()) {
                joinedWithoutIds++;
            }
            for (Integer konamiId : card.konamiIds()) {
                String previous = owner.put(konamiId, card.passcode());
                if (previous != null && !previous.equals(card.passcode())) {
                    problems.add("Konami ID " + konamiId + " is held by cards " + previous + " and " + card.passcode());
                }
            }
        }
        if (unjoinedWithIds > 0) {
            problems.add(unjoinedWithIds + " unjoined card(s) hold a Konami ID");
        }
        if (joinedWithoutIds > 0) {
            problems.add(joinedWithoutIds + " joined card(s) hold no Konami ID");
        }
        for (Map.Entry<Integer, String> entry : built.passcodeByKonamiId().entrySet()) {
            String holder = owner.get(entry.getKey());
            if (!entry.getValue().equals(holder)) {
                problems.add("Konami ID " + entry.getKey() + " maps to " + entry.getValue() + " but its card is " + holder);
            }
        }
        return problems;
    }

    /**
     * A table of expected, obtained and difference, one line per figure, for the log of a run.
     */
    static List<String> table(Figures expected, Figures actual) {
        List<String> lines = new ArrayList<>();
        List<String> names = expected.names();
        List<Integer> expectedValues = expected.values();
        List<Integer> actualValues = actual.values();
        lines.add(String.format("%-34s %10s %10s %8s", "figure", "expected", "obtained", "delta"));
        for (int i = 0; i < names.size(); i++) {
            lines.add(String.format("%-34s %10d %10d %+8d", names.get(i), expectedValues.get(i), actualValues.get(i),
                    actualValues.get(i) - expectedValues.get(i)));
        }
        return lines;
    }

    /**
     * The names of the figures that differ.
     */
    static List<String> differences(Figures expected, Figures actual) {
        List<String> differing = new ArrayList<>();
        for (int i = 0; i < expected.names().size(); i++) {
            if (!expected.values().get(i).equals(actual.values().get(i))) {
                differing.add(expected.names().get(i));
            }
        }
        return differing;
    }

    /**
     * What the join and the print code table give.
     *
     * @param cards                  distinct cards of the card file
     * @param fieldJoins             cards joined by {@code misc_info.konami_id}
     * @param exactJoins             cards joined by their exact English name
     * @param normalizedJoins        cards joined by their normalised English name
     * @param printCodeJoins         cards joined through a print code
     * @param unjoined               cards that stayed unjoined
     * @param unreachedKonamiIds     Konami IDs of the English index that no card reaches
     * @param placeholderKonamiIds   zero or negative Konami IDs ignored
     * @param konamiIdConflicts      Konami IDs claimed by two cards
     * @param fieldNameDisagreements cards whose {@code konami_id} is not among the IDs of their name
     * @param sets                   sets of the print code table
     * @param printCodes             print codes of the print code table
     */
    record Figures(int cards, int fieldJoins, int exactJoins, int normalizedJoins, int printCodeJoins, int unjoined,
                   int unreachedKonamiIds, int placeholderKonamiIds, int konamiIdConflicts, int fieldNameDisagreements,
                   int sets, int printCodes) {

        List<String> names() {
            return List.of("cards", "joined by konami_id", "joined by exact name", "joined by normalised name",
                    "joined by print code", "unjoined", "Konami IDs reached by no card", "placeholder IDs ignored",
                    "Konami ID conflicts", "field/name disagreements", "sets", "print codes");
        }

        List<Integer> values() {
            return List.of(cards, fieldJoins, exactJoins, normalizedJoins, printCodeJoins, unjoined, unreachedKonamiIds,
                    placeholderKonamiIds, konamiIdConflicts, fieldNameDisagreements, sets, printCodes);
        }
    }

    record Computed(BuildResult built, Figures figures) {
    }
}
