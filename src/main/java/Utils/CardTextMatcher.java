package Utils;

import Model.CardsLists.Card;
import Model.Database.CardDatabaseManager;
import Model.Database.CardNameIndex;
import Model.Database.Database;
import Model.Database.PrintCodeToKonamiId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URISyntaxException;
import java.text.Normalizer;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Resolves raw recognized text (e.g. from the camera scanner's OCR step)
 * into a {@link Card} from the loaded card database.
 *
 * <p>This is the bridge between "some text was read off a card" and this
 * project's actual card model — it does not perform OCR itself. Two entry
 * points cover the two shapes a detection can arrive in:
 * <ul>
 *   <li>{@link #matchText(String)} — one known-field string (e.g. the
 *       caller already knows it's trying a pass code). Matching is exact
 *       after normalization, with no fuzzy/edit-distance fallback — the
 *       original Unit 5 tier order below.</li>
 *   <li>{@link #matchCandidates(List)} — several OCR candidate lines from
 *       one detection cycle, when the caller doesn't know which line (if
 *       any) is the name vs. the print code. Tries every candidate through
 *       {@link #matchText} first, then falls back to
 *       {@link CardNameIndex}-backed multi-language name
 *       matching with edit-distance-tolerant print-code narrowing — see
 *       {@link #matchByFuzzyNameAndPrintCode} for the full tier. The
 *       {@link #matchCandidates(List, boolean)} overload can skip that name
 *       fallback entirely, for a caller (rapid-scan mode) that already knows
 *       no candidate in the cycle can legitimately be a name.</li>
 * </ul>
 * Both share the same priority order against the fields that are cheapest
 * and least ambiguous to recognize first:
 * <ol>
 *   <li>Pass code — the printed 6-8 digit card number</li>
 *   <li>Print code — the printed set code, e.g. {@code "LOB-EN001"}</li>
 *   <li>Card name — checked against every language {@link Card} declares
 *       (English, French, Japanese, Spanish, German, Italian, Chinese,
 *       Korean, Portuguese) — see {@link #findByName} for exactly which of
 *       those the live database actually populates today.</li>
 * </ol>
 *
 * <p><b>Unit 7:</b> a pass code or a card name only ever identifies a card's
 * <em>Konami ID</em>, not one specific printing — {@link Database#getAllCardsList()}
 * holds one entry per artwork with {@link Card#getPrintCode()} never set, so handing
 * back whichever entry {@link #findByPassCode} or {@link #findByName} happened to scan
 * first was silently picking an arbitrary artwork with no print code at all. Both tiers
 * now resolve through {@link #resolveKonamiId}, which checks how many print codes
 * {@link PrintCodeToKonamiId} actually knows for that Konami ID: one means an
 * unambiguous {@link MatchResult} resolved via {@link Database#getAllPrintedCardsList()}
 * (which does set the print code correctly); more than one means a {@link CardCandidates}
 * for the caller to choose among instead of guessing. Every public entry point below
 * therefore returns an {@link Optional} of the {@link Resolution} marker interface rather
 * than {@link MatchResult} directly.
 */
public final class CardTextMatcher {

    private static final Logger logger = LoggerFactory.getLogger(CardTextMatcher.class);

    private static final Pattern PASS_CODE_PATTERN = Pattern.compile("\\d{6,8}");

    /**
     * Starting-value tolerance for {@link #matchByFuzzyNameAndPrintCode}'s print-code narrowing
     * step — how far (in {@link CardNameIndex#levenshteinDistance}, on normalized text) a
     * candidate's closest valid print code is allowed to be and still count as a confident match.
     * Not tuned against any real scan yet, same caveat as {@code card_scanner_bridge.py}'s own
     * {@code OCR_CONFIDENCE_THRESHOLD} — see {@link CardNameIndex#matchPrintCode} for why this is
     * deliberately left to the caller rather than fixed inside that method.
     */
    private static final int PRINT_CODE_MAX_EDIT_DISTANCE = 2;

    /**
     * Matches the letters immediately after a print code's last hyphen, up to (not including)
     * the first digit — see {@link #parseLanguagesFromPrintCode} for how the captured letters are
     * then interpreted (only the first two count; older/regional codes use one-letter or no-letter
     * shorthand).
     */
    private static final Pattern PRINT_CODE_LANGUAGE_PATTERN = Pattern.compile("^([A-Za-z]+)\\d");

    /**
     * Characters commonly confused for one another by OCR when reading a print code's tiny
     * corner text — visually near-identical in many of the fonts cards actually use. Grouped in
     * confusable pairs rather than a single "these look alike" set, since which direction the OCR
     * error went ('0' misread as 'O', or 'O' misread as '0') isn't knowable from the misread text
     * alone, so both directions of each pair are tried — see
     * {@link #findByPrintCodeWithConfusableCharacters}.
     */
    private static final Map<Character, Character> CONFUSABLE_PRINT_CODE_CHARACTERS =
            Map.of('0', 'O', 'O', '0', '1', 'I', 'I', '1');

    /**
     * Hard cap on how many confusable-character positions
     * {@link #findByPrintCodeWithConfusableCharacters} generates substitutions for. Substitution
     * combinations grow as 2^n for n confusable positions; a real print code (7-12 characters)
     * practically never has more than one or two, so this exists purely as a defensive bound
     * against a pathological OCR read — worst case stays 2^4 = 16 extra O(1) lookups rather than
     * letting cost balloon on unusual input.
     */
    private static final int MAX_CONFUSABLE_POSITIONS_TO_SUBSTITUTE = 4;

    private CardTextMatcher() {
    }

    /**
     * Resolves raw recognized text into a {@link Card}, trying pass code,
     * then print code, then name, in that order, stopping at the first tier
     * that produces a match.
     *
     * @param recognizedText the raw text recognized off a card (may be
     *                       {@code null} or blank)
     * @return the matched card and which field it matched on, or a
     * {@link CardCandidates} if it narrows to a Konami ID with more than one valid
     * printing, or {@link Optional#empty()} if nothing in the database matches
     */
    public static Optional<Resolution> matchText(String recognizedText) {
        if (recognizedText == null) {
            return Optional.empty();
        }
        String trimmed = recognizedText.trim();
        if (trimmed.isEmpty()) {
            return Optional.empty();
        }

        Optional<Resolution> codeMatch = matchExactCode(trimmed);
        if (codeMatch.isPresent()) {
            return codeMatch;
        }

        Optional<Card> nameMatch = findByName(trimmed);
        if (nameMatch.isPresent()) {
            Card matchedCard = nameMatch.get();
            return resolveKonamiId(parseKonamiId(matchedCard.getKonamiId()), matchedCard, MatchField.NAME, trimmed);
        }

        logger.debug("No card match found for recognized text \"{}\"", trimmed);
        return Optional.empty();
    }

    /**
     * The pass-code and print-code tiers of {@link #matchText}, split out so
     * {@link #matchCandidates} can run these two unambiguous, code-shaped tiers across every
     * candidate in a detection cycle before attempting any name-based resolution. Without this
     * split, a candidate that happens to be a readable card name would win via {@link #findByName}
     * before a *different* candidate that's a print code ever got a chance to narrow the result
     * to the correct artwork — {@link #matchText} itself doesn't need to care about that, since
     * it only ever sees one string at a time, but {@link #matchCandidates} does.
     *
     * @param trimmed already-trimmed, non-blank text
     */
    private static Optional<Resolution> matchExactCode(String trimmed) {
        String codeCandidate = trimmed.toUpperCase(Locale.ROOT).replaceAll("\\s+", "");

        if (PASS_CODE_PATTERN.matcher(codeCandidate).matches()) {
            Optional<Card> passCodeMatch = findByPassCode(codeCandidate);
            if (passCodeMatch.isPresent()) {
                Card matchedCard = passCodeMatch.get();
                return resolveKonamiId(
                        parseKonamiId(matchedCard.getKonamiId()), matchedCard, MatchField.PASS_CODE, trimmed);
            }
        }

        Optional<Card> printCodeMatch = findByPrintCode(codeCandidate);
        if (printCodeMatch.isPresent()) {
            return Optional.of(resolvePrintCodeMatch(printCodeMatch.get(), codeCandidate, trimmed));
        }
        return Optional.empty();
    }

    /**
     * Wraps an exact print-code match ({@code matchedCard}, already the correct card for
     * {@code exactPrintCode} via {@link #findByPrintCode}) as a {@link MatchResult}, unless its
     * Konami ID has more than one alias-card artwork variant
     * ({@link CardDatabaseManager#getAliasCards}) — in which case this returns a
     * {@link CardCandidates} instead, via {@link #buildCardCandidates} with
     * {@code exactPrintCode} as its only offered print code (already known exactly, unlike
     * {@link #resolveKonamiId}'s own name/pass-code callers, which don't yet know which print
     * code applies), so the caller renders the same artwork-choice UI a name match with multiple
     * artworks already gets.
     *
     * <p>An exact print code fully determines which <em>printing</em> (set, language, number) is
     * in frame, but not which <em>artwork</em> is on it: {@link Database#getAllPrintedCardsList()}
     * always resolves a print code to the same representative artwork for its Konami ID (see
     * {@code Database#createAllPrintedCardsList}), regardless of which of that Konami ID's actual
     * alias-card artworks the physical card in frame really shows. OCR has no way to read "which
     * picture is this" the way it reads text, so a Konami ID with more than one artwork genuinely
     * needs the person to pick — this was previously skipped for print-code matches entirely,
     * unlike the name/pass-code tiers, which already route through {@link #resolveKonamiId} (and
     * so already get an artwork picker whenever a name/pass-code match leaves more than one print
     * code to offer — though notably not, today, when it narrows to exactly one print code but the
     * Konami ID still has multiple artworks; this method closes that same gap for print codes,
     * which have exactly one code to offer by construction, but doesn't attempt to close it for
     * the name/pass-code tiers' own "one print code, several artworks" case, a separate,
     * pre-existing gap this fix wasn't asked to touch).
     *
     * @param matchedCard    the card {@link #findByPrintCode} returned for {@code exactPrintCode}
     * @param exactPrintCode the exact, already-normalized print code that was matched
     * @param matchedText    the original recognized text, for logging
     */
    private static Resolution resolvePrintCodeMatch(Card matchedCard, String exactPrintCode, String matchedText) {
        List<String> sharingKonamiIds = PrintCodeToKonamiId.candidatesOf(exactPrintCode);
        if (!sharingKonamiIds.isEmpty()) {
            return buildSharedPrintCodeCandidates(sharingKonamiIds, exactPrintCode, matchedCard, matchedText);
        }
        Integer konamiId = parseKonamiId(matchedCard.getKonamiId());
        if (konamiId != null) {
            try {
                Integer representativePassCode = CardDatabaseManager.getKonamiIdToPassCode().get(konamiId);
                List<Card> artworkOptions = representativePassCode != null
                        ? CardDatabaseManager.getAliasCards(representativePassCode)
                        : List.of();
                if (artworkOptions.size() > 1) {
                    logger.debug("Print code \"{}\" resolved to Konami ID {} with {} artwork variants; "
                                    + "deferring the artwork choice to the caller",
                            exactPrintCode, konamiId, artworkOptions.size());
                    return buildCardCandidates(
                            konamiId, List.of(exactPrintCode), MatchField.PRINT_CODE, matchedText);
                }
            } catch (Exception exception) {
                throw new RuntimeException(exception);
            }
        }
        return wrapAsMatch(matchedCard, MatchField.PRINT_CODE, matchedText);
    }

    /**
     * A print code that names several cards ({@code [S4-131]}): every artwork of every one of them is offered.
     */
    private static Resolution buildSharedPrintCodeCandidates(List<String> konamiIds, String exactPrintCode,
                                                             Card matchedCard, String matchedText) {
        List<Card> options = new ArrayList<>();
        try {
            for (String konamiId : konamiIds) {
                Integer passCode = CardDatabaseManager.getKonamiIdToPassCode().get(Integer.valueOf(konamiId));
                if (passCode != null) {
                    options.addAll(CardDatabaseManager.getAliasCards(passCode));
                }
            }
            if (options.isEmpty()) {
                return wrapAsMatch(matchedCard, MatchField.PRINT_CODE, matchedText);
            }
            CardCandidates single = buildCardCandidates(Integer.parseInt(konamiIds.get(0)), List.of(exactPrintCode),
                    MatchField.PRINT_CODE, matchedText);
            return new CardCandidates(
                    single.getKonamiId(), MatchField.PRINT_CODE, single.getPrintCodeOptions(), options);
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }

    /**
     * Maps a normalized name (see {@link #normalizeForNameCompare}) to every {@link Card} whose
     * name in any of the nine declared language fields normalizes to it. Built once from
     * {@link Database#getAllCardsList()} instead of re-scanning and re-normalizing that list on
     * every {@link #findByName} call — the OCR detection loop calls {@link #findByName} several
     * times per second, and a fresh scan on every call was measurably freezing the JavaFX
     * Application Thread.
     * <p>
     * Rebuilt whenever {@link Database#getAllCardsList()}'s size no longer matches
     * {@link #normalizedNameIndexSize}, the size this index was last built from. A card being
     * added to or removed from that live map (as this class's own tests do, to exercise language
     * fields no real data source populates yet) changes its size, so the next lookup rebuilds
     * against the current data instead of serving a stale index.
     * </p>
     * <p>
     * Not synchronized — every current caller (the camera-scanner detection loop, always on the
     * JavaFX Application Thread; this class's own single-threaded tests) reads and writes it from
     * one thread at a time, the same assumption {@link CardNameIndex} already
     * makes for its own cache.
     * </p>
     */
    private static Map<String, List<Card>> normalizedNameToCardsIndex;
    /**
     * The {@link Database#getAllCardsList()} size {@link #normalizedNameToCardsIndex} was last
     * built from — see that field's javadoc for how this drives cache invalidation.
     */
    private static int normalizedNameIndexSize = -1;

    static {
        // A new card file keeps the same card count most of the time, so the size check alone would keep serving
        // the old index; the indexes are dropped on the thread that owns them.
        Database.addRefreshListener(() -> javafx.application.Platform.runLater(CardTextMatcher::invalidateIndexes));
    }

    /**
     * Tries to narrow {@code konamiIds}, the Konami IDs of one card, to one specific print code by running every candidate
     * other than {@code nameCandidate} itself through {@link CardNameIndex#matchPrintCode},
     * keeping whichever produces the closest (lowest edit-distance) match across all of them.
     *
     * @return a {@link MatchResult} resolved via {@link Database#getAllPrintedCardsList()} if
     * the closest match is within {@link #PRINT_CODE_MAX_EDIT_DISTANCE}, otherwise empty
     */
    private static Optional<MatchResult> tryNarrowByPrintCode(

            Set<Integer> konamiIds, String nameCandidate, List<String> recognizedCandidates) {
        try {
            CardNameIndex.PrintCodeMatch bestMatch = null;
            for (String otherCandidate : recognizedCandidates) {
                if (otherCandidate.equals(nameCandidate)) {
                    continue;
                }
                List<CardNameIndex.PrintCodeMatch> matches =
                        CardNameIndex.matchPrintCode(otherCandidate, konamiIds);
                if (!matches.isEmpty()
                        && (bestMatch == null || matches.get(0).getEditDistance() < bestMatch.getEditDistance())) {
                    bestMatch = matches.get(0);
                }
            }
            if (bestMatch == null || bestMatch.getEditDistance() > PRINT_CODE_MAX_EDIT_DISTANCE) {
                return Optional.empty();
            }
            Card printedCard = Database.getAllPrintedCardsList().get(bestMatch.getPrintCode());
            if (printedCard == null) {
                return Optional.empty();
            }
            MatchResult result = new MatchResult(printedCard, MatchField.NAME_AND_PRINT_CODE);
            logMatch(nameCandidate + " + " + bestMatch.getPrintCode(), result);
            return Optional.of(result);
        } catch (URISyntaxException uriSyntaxException) {
            throw new RuntimeException(uriSyntaxException);
        }
    }

    /**
     * Whether the Konami IDs found for a name all belong to the same card. A card can have several Konami IDs, so
     * several IDs are not enough to call a name ambiguous ({@code card-database.md} section 11, {@code [S4-145]}).
     */
    static boolean namesOneCard(Set<Integer> konamiIds, Map<Integer, Integer> konamiIdToPassCode) {
        if (konamiIds.size() <= 1) {
            return konamiIds.size() == 1;
        }
        Set<Integer> passCodes = new HashSet<>();
        for (Integer konamiId : konamiIds) {
            Integer passCode = konamiIdToPassCode.get(konamiId);
            if (passCode == null) {
                return false;
            }
            passCodes.add(passCode);
        }
        return passCodes.size() == 1;
    }

    private static Map<Integer, Integer> konamiIdToPassCode() {
        try {
            return CardDatabaseManager.getKonamiIdToPassCode();
        } catch (Exception exception) {
            throw new RuntimeException(exception);
        }
    }

    /**
     * Resolves a Konami ID to a representative {@link Card} when no print code narrowed it to a
     * specific artwork — the same primary-artwork lookup chain
     * {@code Database#createAllPrintedCardsList} already uses internally (Konami ID to pass
     * code via {@link CardDatabaseManager#getKonamiIdToPassCode()}, then pass code to
     * {@link Card} via {@link Database#getAllCardsList()}), reused here rather than duplicated.
     */
    private static Optional<Card> findRepresentativeCard(Integer konamiId) {
        try {
            Integer representativePassCode = CardDatabaseManager.getKonamiIdToPassCode().get(konamiId);
            if (representativePassCode == null) {
                return Optional.empty();
            }
            return Optional.ofNullable(Database.getAllCardsList().get(representativePassCode));
        } catch (Exception exception) {
            throw new RuntimeException(exception);
        }
    }

    /**
     * Unit 7's fix, shared by every tier that identifies a Konami ID via an exact pass-code or
     * name match: rather than handing {@code fallbackCard} straight back (an arbitrary, printCode
     * -less artwork straight out of {@link Database#getAllCardsList()}), checks how many print
     * codes {@link PrintCodeToKonamiId} actually knows are valid for {@code konamiId} and resolves
     * accordingly:
     * <ul>
     *   <li>none known — falls back to {@code fallbackCard} unchanged, the same degraded-but-
     *       working behavior as before this unit, for names/pass codes not yet covered by the
     *       ygoresources print-code data;</li>
     *   <li>exactly one — resolved unambiguously through
     *       {@link Database#getAllPrintedCardsList()}, which does set the print code correctly;</li>
     *   <li>more than one — narrowed by {@link #narrowByDetectedName} first (a no-op for a
     *       pass-code match), then either resolved the same as the "exactly one" case above if
     *       that narrows it that far, or returns a {@link CardCandidates} of just the narrowed
     *       print codes instead of guessing, for the caller to render (Units 8/9) or, until then,
     *       simply report as ambiguous.</li>
     * </ul>
     *
     * @param konamiId     the already-identified Konami ID, or {@code null} if the matched card
     *                     has none — falls back to {@code fallbackCard} unchanged in that case too
     * @param fallbackCard the card originally matched via {@link #findByPassCode},
     *                     {@link #findByName}, or {@link #findRepresentativeCard}
     * @param matchedField which field the original match came through
     * @param matchedText  the original recognized text, for logging and (for a {@link MatchField#NAME}
     *                     match) narrowing print codes down to the ones matching this text
     */
    private static Optional<Resolution> resolveKonamiId(
            Integer konamiId, Card fallbackCard, MatchField matchedField, String matchedText) {
        if (konamiId == null) {
            return Optional.of(wrapAsMatch(fallbackCard, matchedField, matchedText));
        }
        try {
            List<String> validPrintCodes = PrintCodeToKonamiId.getKonamiIdToPrintCodes().get(String.valueOf(konamiId));
            if (validPrintCodes == null || validPrintCodes.isEmpty()) {
                return Optional.of(wrapAsMatch(fallbackCard, matchedField, matchedText));
            }
            if (validPrintCodes.size() == 1) {
                Card printedCard = Database.getAllPrintedCardsList().get(validPrintCodes.get(0));
                return Optional.of(wrapAsMatch(printedCard != null ? printedCard : fallbackCard, matchedField, matchedText));
            }

            List<String> printCodesToOffer = narrowByDetectedName(validPrintCodes, matchedField, matchedText);
            if (printCodesToOffer.size() == 1) {
                Card printedCard = Database.getAllPrintedCardsList().get(printCodesToOffer.get(0));
                return Optional.of(wrapAsMatch(printedCard != null ? printedCard : fallbackCard, matchedField, matchedText));
            }
            return Optional.of(buildCardCandidates(konamiId, printCodesToOffer, matchedField, matchedText));
        } catch (Exception exception) {
            throw new RuntimeException(exception);
        }
    }

    /**
     * Narrows {@code validPrintCodes} down to just the ones whose parsed language (see
     * {@link #parseLanguagesFromPrintCode}) matches a language {@code matchedText} was actually
     * read in — so a physical card read by its English name only ever offers print codes for
     * English reprints of it, rather than every language {@code PrintCodeToKonamiId} knows a
     * print code for.
     *
     * <p>Every print code's {@link Card} copy in {@link Database#getAllPrintedCardsList()} is
     * deep-copied from the same representative card for its Konami ID (see
     * {@code Database#createAllPrintedCardsList}), so every printCode's copy carries the
     * <em>same</em> all-language name fields regardless of which language that printCode is
     * actually printed in — checking "does this card's name match in any language" (as an
     * earlier version of this method did) therefore always matches every printCode and narrows
     * nothing. Instead, this determines which specific language field(s) {@code matchedText}
     * equals via {@link #matchingLanguages}, then keeps only the print codes whose own parsed
     * language is one of those — e.g. a French detection only offers French print codes, even
     * though every candidate's underlying {@link Card} object also has an English name that
     * happens to be populated.
     *
     * <p>A {@link MatchField#PASS_CODE} match has no recognized name text to narrow by — a pass
     * code identifies an artwork the same way regardless of which language's copy is in frame —
     * so every valid print code stays a candidate in that case, same as before this method
     * existed. Best-effort otherwise: if narrowing would leave nothing (e.g. a print code whose
     * language couldn't be parsed, or a data gap), falls back to the full, unnarrowed list rather
     * than hiding every candidate.
     *
     * @param validPrintCodes every print code {@link PrintCodeToKonamiId} knows for the Konami ID
     * @param matchedField    which field the original match came through
     * @param matchedText     the originally recognized text
     * @return {@code validPrintCodes}, narrowed to the language(s) {@code matchedText} matched
     * when {@code matchedField} is {@link MatchField#NAME} or {@link MatchField#NAME_AND_PRINT_CODE}
     * and at least one print code narrows; {@code validPrintCodes} unchanged otherwise
     */
    private static List<String> narrowByDetectedName(
            List<String> validPrintCodes, MatchField matchedField, String matchedText) throws URISyntaxException {
        if (matchedField != MatchField.NAME && matchedField != MatchField.NAME_AND_PRINT_CODE) {
            return validPrintCodes;
        }
        String normalizedTarget = normalizeForNameCompare(matchedText);
        if (normalizedTarget.isEmpty()) {
            return validPrintCodes;
        }
        Map<String, Card> printedCards = Database.getAllPrintedCardsList();
        // Every printCode's Card copy shares identical name fields (see the javadoc above), so
        // it doesn't matter which candidate's copy this is read from — grab any one of them to
        // find out which language(s) matchedText actually names.
        Card representativeCard = printedCards.get(validPrintCodes.get(0));
        Set<String> matchedLanguages = representativeCard == null
                ? Set.of()
                : matchingLanguages(representativeCard, normalizedTarget);
        if (matchedLanguages.isEmpty()) {
            return validPrintCodes;
        }

        List<String> narrowed = new ArrayList<>();
        for (String printCode : validPrintCodes) {
            Set<String> printCodeLanguages = parseLanguagesFromPrintCode(printCode);
            if (!Collections.disjoint(printCodeLanguages, matchedLanguages)) {
                narrowed.add(printCode);
            }
        }
        return narrowed.isEmpty() ? validPrintCodes : narrowed;
    }

    /**
     * @return the uppercased language suffixes (matching {@link Card}'s {@code getName_XX}
     * naming and {@link #parseLanguagesFromPrintCode}'s parsed print-code language) whose name
     * field on {@code card} normalizes to {@code normalizedTarget}; a name can legitimately match
     * more than one language field at once (e.g. an identical English/German print), so every
     * language, not just the first found, is returned
     */
    private static Set<String> matchingLanguages(Card card, String normalizedTarget) {
        Set<String> languages = new LinkedHashSet<>();
        if (normalizedTarget.equals(normalizeForNameCompare(card.getName_EN()))) {
            languages.add("EN");
        }
        if (normalizedTarget.equals(normalizeForNameCompare(card.getName_FR()))) {
            languages.add("FR");
        }
        if (normalizedTarget.equals(normalizeForNameCompare(card.getName_JA()))) {
            languages.add("JA");
        }
        if (normalizedTarget.equals(normalizeForNameCompare(card.getName_ES()))) {
            languages.add("ES");
        }
        if (normalizedTarget.equals(normalizeForNameCompare(card.getName_DE()))) {
            languages.add("DE");
        }
        if (normalizedTarget.equals(normalizeForNameCompare(card.getName_IT()))) {
            languages.add("IT");
        }
        if (normalizedTarget.equals(normalizeForNameCompare(card.getName_CN()))) {
            languages.add("CN");
        }
        if (normalizedTarget.equals(normalizeForNameCompare(card.getName_KR()))) {
            languages.add("KR");
        }
        if (normalizedTarget.equals(normalizeForNameCompare(card.getName_PT()))) {
            languages.add("PT");
        }
        return languages;
    }

    /**
     * Wraps {@code card} as a confident {@link MatchResult}, logging it the same way every other
     * confident match already does.
     */
    private static MatchResult wrapAsMatch(Card card, MatchField matchedField, String matchedText) {
        MatchResult result = new MatchResult(card, matchedField);
        logMatch(matchedText, result);
        return result;
    }

    /**
     * Builds a {@link CardCandidates} for a Konami ID with more than one valid print code left to
     * offer (already narrowed by {@link #narrowByDetectedName} for a name match): every print
     * code from {@code printCodesToOffer} (tagged with a best-effort parsed language via
     * {@link #parseLanguagesFromPrintCode}), plus every artwork variant via
     * {@link CardDatabaseManager#getAliasCards(int)} — both pieces already existed and are already
     * used elsewhere in the app (the fuzzy print-code tier and {@code View.CardEditPopup}'s
     * artwork picker, respectively), so this just wires them together for a caller to render.
     */
    private static CardCandidates buildCardCandidates(
            Integer konamiId, List<String> printCodesToOffer, MatchField matchedField, String matchedText)
            throws Exception {
        List<CardCandidates.PrintCodeOption> printCodeOptions = new ArrayList<>();
        for (String printCode : printCodesToOffer) {
            String displayLanguage = String.join("/", parseLanguagesFromPrintCode(printCode));
            printCodeOptions.add(new CardCandidates.PrintCodeOption(
                    printCode, displayLanguage.isEmpty() ? null : displayLanguage));
        }

        Integer representativePassCode = CardDatabaseManager.getKonamiIdToPassCode().get(konamiId);
        List<Card> artworkOptions = representativePassCode != null
                ? CardDatabaseManager.getAliasCards(representativePassCode)
                : List.of();

        logger.debug("Recognized text \"{}\" narrowed to Konami ID {} with {} possible printings; "
                        + "deferring the exact print/artwork choice to the caller",
                matchedText, konamiId, printCodeOptions.size());
        return new CardCandidates(konamiId, matchedField, printCodeOptions, artworkOptions);
    }

    /**
     * Parses a {@link Card#getKonamiId()} string into an {@link Integer}, or {@code null} if it's
     * absent or not a valid number — a card resolved via {@link #findByPassCode} or
     * {@link #findByName} isn't guaranteed to have one (e.g. not yet completed in
     * {@link CardDatabaseManager}), and {@link #resolveKonamiId} treats that the same as "no
     * Konami ID" rather than throwing.
     */
    private static Integer parseKonamiId(String rawKonamiId) {
        if (rawKonamiId == null) {
            return null;
        }
        try {
            return Integer.valueOf(rawKonamiId);
        } catch (NumberFormatException numberFormatException) {
            return null;
        }
    }

    /**
     * Best-effort language extraction from a print code string, resolving to the canonical
     * language suffix(es) used by {@link Card}'s {@code getName_XX} fields ({@code EN}, {@code
     * FR}, {@code JA}, {@code ES}, {@code DE}, {@code IT}, {@code CN}, {@code KR}, {@code PT}).
     * {@link CardNameIndex} merges every language into one name lookup with no language tag of
     * its own to reuse instead, so this parses it straight out of the print code's shape rather
     * than tracking which language the OCR side actually saw.
     *
     * <p>Handles several print-code eras/conventions, not just the modern two-letter shape:
     * <ul>
     *   <li>Three or more letters after the hyphen (e.g. {@code "SGX3-FRE19"}'s {@code "FRE"}) —
     *       only the first two count; the modern two-letter language code, plus one leftover
     *       letter some older/regional prints carry, not a third language letter.</li>
     *   <li>Exactly two letters — the modern code, with two known synonym pairs: {@code "AE"} or
     *       {@code "EN"} for English, {@code "ES"} or {@code "SP"} for Spanish. Every other
     *       two-letter code is already canonical ({@code "FR"}, {@code "DE"}, {@code "JA"},
     *       {@code "IT"}, {@code "CN"}, {@code "KR"}, {@code "PT"}).</li>
     *   <li>Exactly one letter — an older single-letter code: {@code "E"} or {@code "A"} for
     *       English, {@code "C"} or {@code "F"} for French, {@code "G"} for German, {@code "J"}
     *       for Japanese, {@code "K"} for Korean.</li>
     *   <li>No letter at all (an all-digit segment right after the hyphen) — the oldest print
     *       codes, which never disambiguated English from Japanese; returns both, since neither
     *       can be ruled out from the code alone.</li>
     * </ul>
     *
     * @param printCode the print code to parse, exactly as stored (e.g. from
     *                  {@link PrintCodeToKonamiId#getKonamiIdToPrintCodes()})
     * @return the parsed language(s), uppercased and canonicalized, as a set of one (almost
     * always), two ({@code EN}/{@code JA} for a letterless code), or zero entries (the print
     * code's shape didn't match at all — no hyphen, or nothing usable before the trailing digit
     * run)
     */
    private static Set<String> parseLanguagesFromPrintCode(String printCode) {
        if (printCode == null) {
            return Set.of();
        }
        int lastHyphenIndex = printCode.lastIndexOf('-');
        if (lastHyphenIndex < 0 || lastHyphenIndex == printCode.length() - 1) {
            return Set.of();
        }
        String afterHyphen = printCode.substring(lastHyphenIndex + 1);
        Matcher languageMatcher = PRINT_CODE_LANGUAGE_PATTERN.matcher(afterHyphen);
        if (!languageMatcher.find()) {
            // No letters before the digit run at all — the oldest codes never distinguished
            // English from Japanese.
            return Set.of("EN", "JA");
        }
        String letters = languageMatcher.group(1).toUpperCase(Locale.ROOT);
        // A third (or later) letter isn't a language letter at all on any known code shape —
        // only the first two ever carry the language.
        String languageLetters = letters.length() > 2 ? letters.substring(0, 2) : letters;

        return switch (languageLetters) {
            case "AE", "EN" -> Set.of("EN");
            case "ES", "SP" -> Set.of("ES");
            case "FR" -> Set.of("FR");
            case "DE" -> Set.of("DE");
            case "JA" -> Set.of("JA");
            case "IT" -> Set.of("IT");
            case "CN" -> Set.of("CN");
            case "KR" -> Set.of("KR");
            case "PT" -> Set.of("PT");
            // One-letter shorthand from older print codes.
            case "E", "A" -> Set.of("EN");
            case "C", "F" -> Set.of("FR");
            case "G" -> Set.of("DE");
            case "J" -> Set.of("JA");
            case "K" -> Set.of("KR");
            default -> Set.of();
        };
    }

    /**
     * Looks up a card by exact pass code among all loaded cards.
     * <p>
     * {@link Database#getAllCardsList()} is keyed by card-image id, not by
     * pass code, so this is a linear scan rather than a map lookup — the same
     * cost {@code Controller.CardFilterMatcher} already pays scanning the
     * same ~22,000-card list on every filter keystroke.
     * </p>
     * <p>
     * A pass code is shared across every reprint and artwork of a card, so the returned
     * {@link Card} is just whichever one this scan hits first — never hand it straight back to a
     * caller; every current caller routes it through {@link #resolveKonamiId} instead.
     * </p>
     *
     * @param normalizedPassCode the candidate pass code, digits only
     * @return the matching card, or empty if no card has this pass code
     */
    static Optional<Card> findByPassCode(String normalizedPassCode) {
        for (Card card : Database.getAllCardsList().values()) {
            if (normalizedPassCode.equals(card.getPassCode())) {
                return Optional.of(card);
            }
        }
        return Optional.empty();
    }

    /**
     * {@link Database#getAllPrintedCardsList()} is keyed by print code exactly as stored in the
     * source JSON, with no case normalization applied, so a print code read from a physical card
     * (always uppercased by {@link #matchExactCode} before it reaches {@link #findByPrintCode})
     * can miss the direct O(1) lookup on casing alone even when it's otherwise an exact match.
     * Building this index once turns every later case-insensitive lookup into another O(1)
     * hashmap access instead of a fresh linear scan over the whole database — thousands of
     * entries — on every single candidate, every single detection cycle; that scan used to run
     * (and never succeed) on any print code with a wrong character too, since
     * {@code equalsIgnoreCase} fixes casing, not a misread character — see
     * {@link #findByPrintCodeWithConfusableCharacters} for what actually handles that case now.
     *
     * <p>Rebuilt whenever {@link Database#getAllPrintedCardsList()}'s size no longer matches
     * {@link #upperCasePrintCodeIndexSize}, the same size-based invalidation
     * {@link #normalizedNameToCardsIndex} already uses and for the same reason: this class's own
     * tests insert (and later remove) synthetic printed-card entries directly into that live map
     * to exercise this fallback against controlled fixtures, which changes its size.
     */
    private static Map<String, Card> upperCasePrintCodeIndex;
    /**
     * The {@link Database#getAllPrintedCardsList()} size {@link #upperCasePrintCodeIndex} was
     * last built from — see that field's javadoc for how this drives cache invalidation.
     */
    private static int upperCasePrintCodeIndexSize = -1;

    /**
     * Drops the print-code and name indexes so the next lookup rebuilds them. Size-based
     * invalidation cannot see a test that removes one synthetic entry and adds another, which
     * leaves the size unchanged; tests call this before inserting their fixtures.
     */
    static void invalidateIndexes() {
        upperCasePrintCodeIndex = null;
        upperCasePrintCodeIndexSize = -1;
        normalizedNameToCardsIndex = null;
        normalizedNameIndexSize = -1;
    }

    private static Map<String, Card> getUpperCasePrintCodeIndex() throws URISyntaxException {
        Map<String, Card> printedCards = Database.getAllPrintedCardsList();
        if (upperCasePrintCodeIndex == null || printedCards.size() != upperCasePrintCodeIndexSize) {
            Map<String, Card> index = new HashMap<>();
            for (Map.Entry<String, Card> entry : printedCards.entrySet()) {
                index.put(entry.getKey().toUpperCase(Locale.ROOT), entry.getValue());
            }
            upperCasePrintCodeIndex = index;
            upperCasePrintCodeIndexSize = printedCards.size();
        }
        return upperCasePrintCodeIndex;
    }

    /**
     * Looks up a card by print code via {@link Database#getAllPrintedCardsList()}, which is
     * already keyed by print code — an O(1) lookup in the common case. Falls back, in order, to
     * a cached case-insensitive index ({@link #getUpperCasePrintCodeIndex}) for a print code
     * stored in different casing, then to {@link #findByPrintCodeWithConfusableCharacters} for a
     * print code containing a character OCR commonly confuses with another (a '0'/'O' or '1'/'I'
     * misread) — both still O(1)-per-attempt lookups against the same index, never a scan.
     *
     * @param normalizedPrintCode the candidate print code, uppercased and
     *                            whitespace-stripped
     * @return the matching card, or empty if no card has this print code under any of the above
     */
    static Optional<Card> findByPrintCode(String normalizedPrintCode) {
        try {
            Map<String, Card> printedCards = Database.getAllPrintedCardsList();
            Card directMatch = printedCards.get(normalizedPrintCode);
            if (directMatch != null) {
                return Optional.of(directMatch);
            }

            Map<String, Card> upperCaseIndex = getUpperCasePrintCodeIndex();
            Card caseInsensitiveMatch = upperCaseIndex.get(normalizedPrintCode);
            if (caseInsensitiveMatch != null) {
                return Optional.of(caseInsensitiveMatch);
            }

            return findByPrintCodeWithConfusableCharacters(normalizedPrintCode, upperCaseIndex);
        } catch (URISyntaxException uriSyntaxException) {
            throw new RuntimeException(uriSyntaxException);
        }
    }

    /**
     * Fallback for {@link #findByPrintCode} once both the direct and case-insensitive lookups
     * have missed: a print code containing a character OCR commonly confuses with another
     * ({@link #CONFUSABLE_PRINT_CODE_CHARACTERS}) won't match its correct database entry at all
     * otherwise, since neither of those lookups fixes a wrong character, only a wrong case.
     *
     * <p>Rather than a general fuzzy/edit-distance search (the right tool once a name match has
     * already narrowed things to a handful of valid codes — see
     * {@link CardNameIndex#matchPrintCode} — but far too broad here, where nothing has narrowed
     * the candidate set yet, and would mean scoring every print code in the database against this
     * one candidate), this generates only the small, bounded set of print codes that swapping
     * confusable characters could plausibly produce, and checks each with the same O(1) lookup as
     * everything else in this class — cost stays flat regardless of database size.
     *
     * <p>Each confusable position is classified by {@link #isLikelyDigitPosition} so the single
     * most plausible correction (real print codes are almost always
     * {@code [set code]-[language letters][number]}) is tried first — combination 0 in the loop
     * below, by construction. Only if that single best guess misses does this move on to every
     * other combination, so the common case (one confusable character, in an unambiguous
     * position) costs exactly one extra lookup beyond the direct and case-insensitive ones
     * {@link #findByPrintCode} already tried. Order beyond that first guess doesn't matter — the
     * whole search space is at most 2^{@link #MAX_CONFUSABLE_POSITIONS_TO_SUBSTITUTE} lookups —
     * so a tie (more than one combination matching a real print code) would be broken by nothing
     * more principled than "combination 0 counted upward"; two officially distinct print codes
     * differing only by a 0/O or 1/I swap in the same position would be a genuinely unlikely
     * design collision on Konami's part, not something this needs to guard against carefully.
     *
     * @param upperCaseCode the candidate print code, already uppercased and whitespace-stripped
     * @param upperCasePrintCodeIndex the index {@link #findByPrintCode} already fetched, passed
     *                                in rather than re-fetched here
     * @return the matching card, or empty if no combination of confusable-character substitutions
     * produces a print code the database actually has
     */
    private static Optional<Card> findByPrintCodeWithConfusableCharacters(
            String upperCaseCode, Map<String, Card> upperCasePrintCodeIndex) {
        List<Integer> confusablePositions = new ArrayList<>();
        for (int index = 0; index < upperCaseCode.length(); index++) {
            if (CONFUSABLE_PRINT_CODE_CHARACTERS.containsKey(upperCaseCode.charAt(index))) {
                confusablePositions.add(index);
            }
        }
        if (confusablePositions.isEmpty()
                || confusablePositions.size() > MAX_CONFUSABLE_POSITIONS_TO_SUBSTITUTE) {
            return Optional.empty();
        }

        int lastHyphenIndex = upperCaseCode.lastIndexOf('-');
        int positionCount = confusablePositions.size();
        char[] digitForms = new char[positionCount];
        char[] letterForms = new char[positionCount];
        boolean[] digitIsLikely = new boolean[positionCount];
        for (int i = 0; i < positionCount; i++) {
            int position = confusablePositions.get(i);
            char confusableCharacter = upperCaseCode.charAt(position);
            char pairedCharacter = CONFUSABLE_PRINT_CODE_CHARACTERS.get(confusableCharacter);
            digitForms[i] = Character.isDigit(confusableCharacter) ? confusableCharacter : pairedCharacter;
            letterForms[i] = Character.isDigit(confusableCharacter) ? pairedCharacter : confusableCharacter;
            digitIsLikely[i] = isLikelyDigitPosition(position, upperCaseCode.length(), lastHyphenIndex);
        }

        int combinationCount = 1 << positionCount;
        for (int combination = 0; combination < combinationCount; combination++) {
            char[] variantCharacters = upperCaseCode.toCharArray();
            for (int i = 0; i < positionCount; i++) {
                boolean flipped = (combination & (1 << i)) != 0;
                boolean useDigitForm = flipped != digitIsLikely[i];
                variantCharacters[confusablePositions.get(i)] = useDigitForm ? digitForms[i] : letterForms[i];
            }
            Card variantMatch = upperCasePrintCodeIndex.get(new String(variantCharacters));
            if (variantMatch != null) {
                return Optional.of(variantMatch);
            }
        }
        return Optional.empty();
    }

    /**
     * Classifies a confusable-character position as "almost always meant to be a digit" (true)
     * or "almost always meant to be a letter" (false), per real print codes' own
     * {@code [set code]-[language letters][number]} shape:
     * <ul>
     *   <li>no hyphen at all — the whole code is treated as the trailing number-shaped segment,
     *       since a hyphen-less print code (older/regional formats) is typically all digits</li>
     *   <li>the last 3 characters of the segment after the final hyphen — almost always the card
     *       number, so digit</li>
     *   <li>the character immediately before the final hyphen — the one place the set-code
     *       segment itself often ends in a digit (e.g. {@code "RA01-EN001"}) — genuinely
     *       ambiguous either way; this method still has to return one answer, and picks digit as
     *       the slightly more likely of the two per that same observation</li>
     *   <li>everywhere else — the set-code prefix and the language-letters part of the suffix are
     *       both almost always letters, so letter</li>
     * </ul>
     * A heuristic tie-break for which single guess to try first, not a hard rule — see
     * {@link #findByPrintCodeWithConfusableCharacters}'s own fallback for what covers a position
     * this guesses wrong on.
     */
    private static boolean isLikelyDigitPosition(int position, int codeLength, int lastHyphenIndex) {
        if (lastHyphenIndex < 0) {
            return true;
        }
        if (position == lastHyphenIndex - 1) {
            return true;
        }
        if (position > lastHyphenIndex) {
            return (codeLength - 1 - position) < 3;
        }
        return false;
    }

    /**
     * Resolves a whole detection cycle's worth of OCR candidate lines into a {@link Card} —
     * Unit 6's entry point, used instead of {@link #matchText(String)} when the caller has
     * several recognized lines from one frame (name, print code, pass code may each land as a
     * separate line) rather than a single known-field string.
     *
     * <p>Priority order, across *all* candidates at each tier before moving to the next — not
     * per-candidate in isolation, which matters: a name candidate that already resolves to some
     * card must not win before a print-code candidate elsewhere in the same cycle gets a chance
     * to narrow that name down to the specific artwork actually in frame.
     * <ol>
     *   <li>{@link #matchExactCode} on every candidate — a real, exact pass code or print code
     *       needs no narrowing, so this wins outright wherever it's found.</li>
     *   <li>{@link #matchByFuzzyNameAndPrintCode} — an exact name match (via
     *       {@link CardNameIndex}, covering languages {@link #findByName} still can't) narrowed
     *       by an edit-distance-tolerant print-code read from another candidate in the same
     *       cycle, falling back to a representative card (or {@link #findByName}'s own indexed
     *       lookup) only once no candidate narrows it.</li>
     * </ol>
     *
     * @param recognizedCandidates OCR candidate lines for one detection cycle, ideally ordered
     *                             highest-confidence first (though this method doesn't require
     *                             that ordering — every candidate is tried at each tier); may be
     *                             {@code null} or empty
     * @return the matched card and how it was resolved, a {@link CardCandidates} if it narrows
     * to a Konami ID with more than one valid printing, or {@link Optional#empty()} if nothing
     * in the database matches any candidate
     */
    public static Optional<Resolution> matchCandidates(List<String> recognizedCandidates) {
        return matchCandidates(recognizedCandidates, false);
    }

    /**
     * Same as {@link #matchCandidates(List)}, with the option to skip
     * {@link #matchByFuzzyNameAndPrintCode} — the name-based fallback tier — entirely once every
     * candidate has missed {@link #matchExactCode}, rather than trying each of them as a name.
     *
     * <p>For rapid-scan mode (see {@code Controller.CardScannerCoordinator}'s own rapid-scan
     * handling): that mode narrows the OCR crop to just the print-code corner of the card, so no
     * candidate in the cycle can ever legitimately be a name — trying the name tier there is pure
     * wasted work on every single cycle that doesn't resolve via {@link #matchExactCode}, not a
     * safety net for something that could actually happen. {@link CardNameIndex}'s
     * name lookup is already O(1) per candidate rather than a scan, so this isn't fixing a slow
     * path the way {@link #findByPrintCodeWithConfusableCharacters} fixed one — it's just not
     * paying even a cheap cost for a tier that can never win in this mode.
     *
     * @param skipNameMatching {@code true} to return {@link Optional#empty()} immediately once
     *                          every candidate has missed {@link #matchExactCode}, rather than
     *                          falling back to {@link #matchByFuzzyNameAndPrintCode}
     */
    public static Optional<Resolution> matchCandidates(
            List<String> recognizedCandidates, boolean skipNameMatching) {
        if (recognizedCandidates == null || recognizedCandidates.isEmpty()) {
            return Optional.empty();
        }

        for (String candidate : recognizedCandidates) {
            if (candidate == null) {
                continue;
            }
            String trimmed = candidate.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            Optional<Resolution> codeMatch = matchExactCode(trimmed);
            if (codeMatch.isPresent()) {
                return codeMatch;
            }
        }

        if (skipNameMatching) {
            return Optional.empty();
        }
        return matchByFuzzyNameAndPrintCode(recognizedCandidates);
    }

    /**
     * The name-based fallback tier for {@link #matchCandidates}, reached only once no candidate
     * in the cycle resolved via {@link #matchExactCode}. Tries each candidate as a name via
     * {@link CardNameIndex#getKonamiIdsForName(String)}, skipping any candidate that resolves to
     * zero or more-than-one Konami ID — an empty result means it just isn't a name, and more
     * than one means a genuine cross-language collision that {@link CardNameIndex}'s own javadoc
     * says needs manual confirmation rather than a silent guess, which this method has no way to
     * ask for, so it moves on to the next candidate instead of picking one.
     *
     * <p>Once exactly one Konami ID is found, tries to narrow it to a specific print/artwork via
     * {@link #tryNarrowByPrintCode} using every other candidate from the same cycle, before
     * falling back to a representative card for that Konami ID via
     * {@link #findRepresentativeCard} — the same "pick the card the primary artwork's pass code
     * points to" resolution {@link Database} itself already uses when building
     * {@link Database#getAllPrintedCardsList()}. Only once no candidate resolves a Konami ID at
     * all does this fall further back to {@link #findByName}'s own indexed lookup, as a last
     * resort for a name that exists as a live {@link Card} object but isn't reachable via
     * {@link CardNameIndex} (e.g. a gap between its data source and {@link Database}'s).
     */
    private static Optional<Resolution> matchByFuzzyNameAndPrintCode(List<String> recognizedCandidates) {
        for (String nameCandidate : recognizedCandidates) {
            Set<Integer> konamiIds = CardNameIndex.getKonamiIdsForName(nameCandidate);
            // The pass codes are read only when there are several IDs to compare: most candidates match no name at all.
            if (konamiIds.isEmpty() || (konamiIds.size() > 1 && !namesOneCard(konamiIds, konamiIdToPassCode()))) {
                continue;
            }
            Integer konamiId = konamiIds.iterator().next();

            Optional<MatchResult> printCodeNarrowed =
                    tryNarrowByPrintCode(konamiIds, nameCandidate, recognizedCandidates);
            if (printCodeNarrowed.isPresent()) {
                Resolution resolution = printCodeNarrowed.get();
                return Optional.of(resolution);
            }

            Optional<Card> representativeCard = findRepresentativeCard(konamiId);
            if (representativeCard.isPresent()) {
                return resolveKonamiId(konamiId, representativeCard.get(), MatchField.NAME, nameCandidate);
            }
        }

        for (String nameCandidate : recognizedCandidates) {
            Optional<Card> nameMatch = findByName(nameCandidate);
            if (nameMatch.isPresent()) {
                Card matchedCard = nameMatch.get();
                return resolveKonamiId(
                        parseKonamiId(matchedCard.getKonamiId()), matchedCard, MatchField.NAME, nameCandidate);
            }
        }
        return Optional.empty();
    }

    /**
     * Looks up a card by exact name (case-insensitive, diacritic-insensitive)
     * against every language name field {@link Card} declares, via
     * {@link #getNormalizedNameToCardsIndex()}.
     * <p>
     * {@code name_CN} has no data source in this project yet (nothing populates
     * it in {@link Database#createAllCardsList}) so that branch stays inert;
     * the other eight are all populated today. This method intentionally indexes live
     * {@link Card} objects out of {@link Database#getAllCardsList()} rather than switching to
     * {@link CardNameIndex}'s Konami-ID-keyed lookup, so it keeps resolving cards
     * that only exist as live objects in {@link Database#getAllCardsList()} (as opposed to a
     * Konami ID in {@link Model.Database.KonamiIdToNames}) — {@link #matchCandidates}'s fuzzy
     * fallback tier is where {@link CardNameIndex} actually gets used, precisely
     * because it doesn't need that.
     * </p>
     * <p>
     * {@link Database#getAllCardsList()} holds one entry per artwork sharing the same name, so
     * the returned {@link Card} is just whichever artwork happened to be indexed first for that
     * name — never hand it straight back to a caller; every current caller routes it through
     * {@link #resolveKonamiId} instead.
     * </p>
     *
     * @param rawName the candidate name, not yet normalized
     * @return the matching card, or empty if no card has this name
     */
    static Optional<Card> findByName(String rawName) {
        String normalizedTarget = normalizeForNameCompare(rawName);
        if (normalizedTarget.isEmpty()) {
            return Optional.empty();
        }
        List<Card> matchingCards = getNormalizedNameToCardsIndex().get(normalizedTarget);
        if (matchingCards == null || matchingCards.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(matchingCards.get(0));
    }

    /**
     * Returns {@link #normalizedNameToCardsIndex}, rebuilding it first if
     * {@link Database#getAllCardsList()}'s size has changed since the index was last built.
     */
    private static Map<String, List<Card>> getNormalizedNameToCardsIndex() {
        Map<Integer, Card> allCards = Database.getAllCardsList();
        if (normalizedNameToCardsIndex == null || normalizedNameIndexSize != allCards.size()) {
            normalizedNameToCardsIndex = buildNormalizedNameToCardsIndex(allCards);
            normalizedNameIndexSize = allCards.size();
        }
        return normalizedNameToCardsIndex;
    }

    /**
     * Builds the normalized-name-to-cards index from every language name field on every card in
     * {@code allCards}, normalizing each field once here rather than on every {@link #findByName}
     * call.
     *
     * @param allCards the live card map to index, as returned by {@link Database#getAllCardsList()}
     */
    private static Map<String, List<Card>> buildNormalizedNameToCardsIndex(Map<Integer, Card> allCards) {
        Map<String, List<Card>> index = new HashMap<>();
        for (Card card : allCards.values()) {
            indexCardName(index, card, card.getName_EN());
            indexCardName(index, card, card.getName_FR());
            indexCardName(index, card, card.getName_JA());
            indexCardName(index, card, card.getName_ES());
            indexCardName(index, card, card.getName_DE());
            indexCardName(index, card, card.getName_IT());
            indexCardName(index, card, card.getName_CN());
            indexCardName(index, card, card.getName_KR());
            indexCardName(index, card, card.getName_PT());
        }
        return index;
    }

    /**
     * Adds {@code card} under {@code rawName}'s normalized form in {@code index}, skipping blank
     * names and a duplicate entry for the same card under the same normalized name (a card whose
     * name is identical across two of its language fields would otherwise be indexed twice under
     * that one key).
     *
     * @param index   the index being built, mutated in place
     * @param card    the card {@code rawName} belongs to
     * @param rawName one of {@code card}'s language name fields, not yet normalized
     */
    private static void indexCardName(Map<String, List<Card>> index, Card card, String rawName) {
        String normalizedName = normalizeForNameCompare(rawName);
        if (normalizedName.isEmpty()) {
            return;
        }
        List<Card> cardsForName = index.computeIfAbsent(normalizedName, unusedKey -> new ArrayList<>());
        if (!cardsForName.contains(card)) {
            cardsForName.add(card);
        }
    }

    /**
     * Normalizes a name for comparison: trims, lowercases, and strips
     * diacritics, so e.g. OCR dropping an accent still matches the accented
     * stored name.
     *
     * @param name the name to normalize (may be {@code null})
     * @return the normalized name, never {@code null}
     */
    static String normalizeForNameCompare(String name) {
        if (name == null) {
            return "";
        }
        String decomposed = Normalizer.normalize(name.trim(), Normalizer.Form.NFD);
        return decomposed.replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
    }

    private static void logMatch(String recognizedText, MatchResult result) {
        logger.debug("Matched recognized text \"{}\" to card {} via {}",
                recognizedText, result.getCard().getNameOrNumber(), result.getMatchedField());
    }

    /**
     * Which field a {@link Resolution} — either a {@link MatchResult} or a
     * {@link CardCandidates} — was resolved through. {@link #PRINT_CODE} and
     * {@link #NAME_AND_PRINT_CODE} are always unambiguous and so never appear on a
     * {@link CardCandidates}; {@link #PASS_CODE} and {@link #NAME} can go either way, depending
     * on how many print codes {@link #resolveKonamiId} finds for the underlying Konami ID.
     */
    public enum MatchField {
        PASS_CODE,
        PRINT_CODE,
        NAME,
        /**
         * Resolved via {@link #matchByFuzzyNameAndPrintCode}: an exact name match narrowed to a
         * specific print/artwork by an edit-distance-tolerant print-code match on a separate
         * candidate line, rather than either exact tier in {@link #matchText}.
         */
        NAME_AND_PRINT_CODE
    }

    /**
     * A resolved detection: either a confident {@link MatchResult}, or — when an exact pass-code
     * or name match narrows a card down to a Konami ID with more than one valid printing — a
     * {@link CardCandidates} for the caller to choose among instead of guessing. See the class
     * javadoc's "Unit 7" note and {@link #resolveKonamiId} for why this split exists.
     */
    public sealed interface Resolution {
        /**
         * @return which recognized field (pass code, print code, or name) produced this
         * resolution
         */
        MatchField getMatchedField();
    }

    /**
     * A successful, unambiguous text-to-card resolution.
     */
    public static final class MatchResult implements Resolution {
        private final Card card;
        private final MatchField matchedField;

        MatchResult(Card card, MatchField matchedField) {
            this.card = card;
            this.matchedField = matchedField;
        }

        /**
         * @return the card the recognized text was resolved to
         */
        public Card getCard() {
            return card;
        }

        @Override
        public MatchField getMatchedField() {
            return matchedField;
        }
    }

    /**
     * Every print code and artwork variant valid for a Konami ID that an exact pass-code or name
     * match narrowed down to, when more than one exists and neither {@link #matchText} nor
     * {@link #matchCandidates} can narrow it any further on their own. A future unit's UI can
     * render {@link #getPrintCodeOptions()} and {@link #getArtworkOptions()} as buttons for the
     * user to pick between; until then, a caller can treat receiving one of these as "ambiguous,
     * needs a person" and report accordingly rather than inserting anything.
     */
    public static final class CardCandidates implements Resolution {
        private final int konamiId;
        private final MatchField matchedField;
        private final List<PrintCodeOption> printCodeOptions;
        private final List<Card> artworkOptions;

        CardCandidates(int konamiId, MatchField matchedField,
                       List<PrintCodeOption> printCodeOptions, List<Card> artworkOptions) {
            this.konamiId = konamiId;
            this.matchedField = matchedField;
            this.printCodeOptions = List.copyOf(printCodeOptions);
            this.artworkOptions = List.copyOf(artworkOptions);
        }

        /**
         * @return the Konami ID every candidate below belongs to
         */
        public int getKonamiId() {
            return konamiId;
        }

        @Override
        public MatchField getMatchedField() {
            return matchedField;
        }

        /**
         * @return every print code valid for {@link #getKonamiId()}, each tagged with a
         * best-effort parsed language (see {@link #parseLanguagesFromPrintCode}); never empty,
         * since {@link #resolveKonamiId} only builds a {@link CardCandidates} when there are at
         * least two
         */
        public List<PrintCodeOption> getPrintCodeOptions() {
            return printCodeOptions;
        }

        /**
         * @return every artwork variant for {@link #getKonamiId()}, via
         * {@link CardDatabaseManager#getAliasCards(int)}; possibly empty if the Konami ID
         * couldn't be resolved back to a pass code
         */
        public List<Card> getArtworkOptions() {
            return artworkOptions;
        }

        /**
         * A display name for feedback or logging, taken from the first artwork option — {@code
         * null} only if {@link #getArtworkOptions()} came back empty, which would itself point to
         * a deeper database inconsistency worth investigating separately.
         *
         * @return a display name for these candidates, or {@code null}
         */
        public String getDisplayName() {
            return artworkOptions.isEmpty() ? null : artworkOptions.get(0).getNameOrNumber();
        }

        /**
         * One print code valid for a {@link CardCandidates}' Konami ID, tagged with a
         * best-effort parsed language.
         */
        public static final class PrintCodeOption {
            private final String printCode;
            private final String language;

            PrintCodeOption(String printCode, String language) {
                this.printCode = printCode;
                this.language = language;
            }

            /**
             * @return the print code, exactly as stored — usable directly as a key into
             * {@link Database#getAllPrintedCardsList()}
             */
            public String getPrintCode() {
                return printCode;
            }

            /**
             * @return the best-effort parsed language (e.g. {@code "EN"}, or {@code "EN/JA"} for
             * an older print code with no language letter at all — see
             * {@link #parseLanguagesFromPrintCode}), or {@code null} if no language could be
             * parsed from this print code's shape at all
             */
            public String getLanguage() {
                return language;
            }
        }
    }
}