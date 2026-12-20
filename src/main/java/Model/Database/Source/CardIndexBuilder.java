package Model.Database.Source;

import java.util.*;

/**
 * Joins the cards of the card file to Konami IDs ({@code desktop_database_changes.md} B1 to B6,
 * {@code card-database.md} section 4), in phases:
 *
 * <ol>
 *   <li>the {@code konami_id} of the card file itself ({@code misc=yes}), claimed first so that it always wins;</li>
 *   <li>the exact English name, then the normalised name accepted only when exactly one English name has that form;
 *   <b>every</b> Konami ID of the name belongs to the card;</li>
 *   <li>for a card still alone, its print codes ({@code card_sets[].set_code}) through the print code table.</li>
 * </ol>
 *
 * <p>A Konami ID claimed by two cards stays with the first claimant, and IDs {@code <= 0} are placeholders that are never
 * claimed. What stays unjoined, the IDs that no card reaches and the problems are in the {@link BuildReport}. The build
 * never touches the network: it is a pure function of its arguments.</p>
 */
public final class CardIndexBuilder {

    private CardIndexBuilder() {
    }

    /**
     * @param source       the cards of the card file
     * @param englishNames the English name index: name to Konami IDs
     * @param printCodes   the print code table, or {@code null} when it is not available
     */
    public static BuildResult build(CardInfoResult source, Map<String, List<Integer>> englishNames,
                                    PrintCodeLookup printCodes) {
        Map<String, String> normalisedEnglish = normalisedEnglishNames(englishNames);
        Map<String, SourceCard> uniqueCards = new LinkedHashMap<>();
        for (SourceCard card : source.cards()) {
            uniqueCards.putIfAbsent(card.passcode(), card);
        }
        Claims claims = new Claims();

        for (SourceCard card : uniqueCards.values()) {
            Integer fieldId = card.konamiId();
            if (fieldId != null && fieldId > 0 && claims.claim(card.passcode(), fieldId)) {
                claims.kinds.put(card.passcode(), JoinKind.KONAMI_FIELD);
            }
        }
        for (SourceCard card : uniqueCards.values()) {
            joinByName(card, englishNames, normalisedEnglish, claims);
        }
        if (printCodes != null) {
            joinByPrintCode(uniqueCards, printCodes, claims);
        }
        return result(source, englishNames, uniqueCards, claims);
    }

    private static Map<String, String> normalisedEnglishNames(Map<String, List<Integer>> englishNames) {
        Map<String, String> normalised = new HashMap<>();
        for (String name : englishNames.keySet()) {
            String key = CardNameNormaliser.normalise(name);
            normalised.put(key, normalised.containsKey(key) ? null : name);
        }
        return normalised;
    }

    private static void joinByName(SourceCard card, Map<String, List<Integer>> englishNames,
                                   Map<String, String> normalisedEnglish, Claims claims) {
        List<Integer> candidateIds = englishNames.get(card.name());
        JoinKind kind = JoinKind.EXACT_NAME;
        if (candidateIds == null || candidateIds.isEmpty()) {
            String matchedName = normalisedEnglish.get(CardNameNormaliser.normalise(card.name()));
            candidateIds = matchedName != null ? englishNames.get(matchedName) : null;
            kind = JoinKind.NORMALIZED_NAME;
        }
        if (candidateIds == null) {
            candidateIds = List.of();
        }
        Integer fieldId = card.konamiId();
        if (fieldId != null && fieldId > 0 && !candidateIds.isEmpty() && !candidateIds.contains(fieldId)) {
            claims.disagreements.add(card.passcode() + " " + card.name() + ": konami_id " + fieldId
                    + ", name index " + candidateIds);
        }
        boolean claimedAny = false;
        for (Integer konamiId : candidateIds) {
            if (konamiId != null && konamiId > 0 && claims.claim(card.passcode(), konamiId)) {
                claimedAny = true;
            }
        }
        if (claims.kinds.get(card.passcode()) != JoinKind.KONAMI_FIELD) {
            claims.kinds.put(card.passcode(), claimedAny ? kind : JoinKind.NONE);
        }
    }

    private static void joinByPrintCode(Map<String, SourceCard> uniqueCards, PrintCodeLookup printCodes, Claims claims) {
        for (SourceCard card : uniqueCards.values()) {
            if (claims.kinds.get(card.passcode()) != JoinKind.NONE) {
                continue;
            }
            for (String setCode : card.setCodes()) {
                Integer konamiId = printCodes.konamiIdFor(setCode);
                if (konamiId != null && konamiId > 0 && claims.claim(card.passcode(), konamiId)) {
                    claims.kinds.put(card.passcode(), JoinKind.PRINT_CODE);
                }
            }
        }
    }

    private static BuildResult result(CardInfoResult source, Map<String, List<Integer>> englishNames,
                                      Map<String, SourceCard> uniqueCards, Claims claims) {
        List<BuiltCard> cards = new ArrayList<>();
        List<String> unjoined = new ArrayList<>();
        Map<JoinKind, Integer> counts = new HashMap<>();
        for (SourceCard card : uniqueCards.values()) {
            JoinKind kind = claims.kinds.getOrDefault(card.passcode(), JoinKind.NONE);
            List<Integer> claimed = claims.claimsByPasscode.getOrDefault(card.passcode(), List.of());
            counts.merge(kind, 1, Integer::sum);
            if (kind == JoinKind.NONE) {
                unjoined.add(card.passcode());
            }
            cards.add(new BuiltCard(card.passcode(), new ArrayList<>(claimed), kind));
        }
        Set<Integer> allEnglishIds = new HashSet<>();
        for (List<Integer> ids : englishNames.values()) {
            allEnglishIds.addAll(ids);
        }
        int placeholders = 0;
        Set<Integer> unreached = new TreeSet<>();
        for (Integer konamiId : allEnglishIds) {
            if (konamiId == null || konamiId <= 0) {
                placeholders++;
            } else if (!claims.passcodeByKonamiId.containsKey(konamiId)) {
                unreached.add(konamiId);
            }
        }
        BuildReport report = new BuildReport(cards.size(), counts.getOrDefault(JoinKind.KONAMI_FIELD, 0),
                counts.getOrDefault(JoinKind.EXACT_NAME, 0), counts.getOrDefault(JoinKind.NORMALIZED_NAME, 0),
                counts.getOrDefault(JoinKind.PRINT_CODE, 0), unjoined, new ArrayList<>(unreached), claims.conflicts,
                claims.conflictDetails, claims.disagreements, placeholders, source.skipped());
        return new BuildResult(cards, claims.passcodeByKonamiId, report);
    }

    /**
     * The state of the joins while they are made.
     */
    private static final class Claims {
        private final Map<Integer, String> passcodeByKonamiId = new HashMap<>();
        private final Map<String, List<Integer>> claimsByPasscode = new HashMap<>();
        private final Map<String, JoinKind> kinds = new HashMap<>();
        private final List<String> conflictDetails = new ArrayList<>();
        private final List<String> disagreements = new ArrayList<>();
        private int conflicts;

        /**
         * @return {@code true} when the Konami ID was free and now belongs to the card
         */
        private boolean claim(String passcode, int konamiId) {
            String owner = passcodeByKonamiId.get(konamiId);
            if (owner == null) {
                passcodeByKonamiId.put(konamiId, passcode);
                claimsByPasscode.computeIfAbsent(passcode, key -> new ArrayList<>()).add(konamiId);
                return true;
            }
            if (!owner.equals(passcode) && kinds.get(passcode) != JoinKind.KONAMI_FIELD) {
                conflicts++;
                conflictDetails.add("Konami ID " + konamiId + ": card " + owner + " keeps it, card " + passcode + " refused");
            }
            return false;
        }
    }
}
