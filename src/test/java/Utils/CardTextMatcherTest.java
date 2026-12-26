package Utils;

import Model.CardsLists.Card;
import Model.Database.CardDatabaseManager;
import Model.Database.Database;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests for {@link CardTextMatcher}.
 * <p>
 * Split into two groups: pure normalization/routing behavior that needs no
 * card data (fast, deterministic), and integration checks against whatever
 * the live {@link Database} currently has loaded, mirroring the style
 * {@code Model.Database.DatabaseTest} already uses elsewhere in this suite.
 * The integration checks derive their expected values from the live data at
 * test time rather than hardcoding a specific card, so they stay valid as
 * the underlying database is updated.
 */
class CardTextMatcherTest {

    // --- normalizeForNameCompare -------------------------------------------------

    private static Card buildSyntheticCardWithAllLanguageNames() {
        Card card = new Card();
        card.setPassCode("99999999");
        card.setName_EN("Test Card English Name Zzyx");
        card.setName_FR("Nom Français de Test Zzyx");
        card.setName_JA("テストカード日本語名Zzyx");
        card.setName_ES("Nombre Español de Prueba Zzyx");
        card.setName_DE("Deutscher Testkartenname Zzyx");
        card.setName_IT("Nome Carta di Prova Italiano Zzyx");
        card.setName_CN("测试卡片中文名Zzyx");
        card.setName_KR("테스트카드한국어이름Zzyx");
        card.setName_PT("Nome de Carta de Teste Português Zzyx");
        return card;
    }

    private static Card findAnyCardWithPassCode() {
        return Database.getAllCardsList().values().stream()
                .filter(card -> card.getPassCode() != null && !card.getPassCode().isEmpty())
                .findFirst()
                .orElseThrow(() -> new IllegalStateException(
                        "Expected at least one loaded card with a pass code"));
    }

    private static Card findAnyCardWithEnglishName() {
        return Database.getAllCardsList().values().stream()
                .filter(card -> card.getName_EN() != null && !card.getName_EN().isEmpty())
                .findFirst()
                .orElseThrow(() -> new IllegalStateException(
                        "Expected at least one loaded card with an English name"));
    }

    // --- matchText input handling --------------------------------------------

    private static Map.Entry<String, Card> findAnyPrintedCard() throws Exception {
        return Database.getAllPrintedCardsList().entrySet().stream()
                .findFirst()
                .orElseThrow(() -> new IllegalStateException(
                        "Expected at least one loaded printed card"));
    }

    @Test
    void normalizeForNameCompare_null_returnsEmptyString() {
        assertEquals("", CardTextMatcher.normalizeForNameCompare(null));
    }

    @Test
    void normalizeForNameCompare_stripsDiacriticsAndLowercases() {
        assertEquals("resonance", CardTextMatcher.normalizeForNameCompare("Résonance"));
    }

    // --- integration: pass code tier, against live data -----------------------

    @Test
    void normalizeForNameCompare_trimsWhitespace() {
        assertEquals("blue-eyes white dragon",
                CardTextMatcher.normalizeForNameCompare("  Blue-Eyes White Dragon  "));
    }

    @Test
    void matchText_null_returnsEmpty() {
        assertFalse(CardTextMatcher.matchText(null).isPresent());
    }

    // --- integration: print code tier, against live data -----------------------

    @Test
    void matchText_blank_returnsEmpty() {
        assertFalse(CardTextMatcher.matchText("   ").isPresent());
    }

    @Test
    void matchText_garbageText_returnsEmpty() {
        assertFalse(CardTextMatcher.matchText("zzqxv nonsense not a card 12345678901").isPresent());
    }

    // --- integration: name tier, against live data -----------------------------

    @Test
    void matchText_realPassCode_resolvesViaPassCodeTier() {
        Card sampleCard = findAnyCardWithPassCode();

        Optional<CardTextMatcher.Resolution> result = CardTextMatcher.matchText(sampleCard.getPassCode());

        assertTrue(result.isPresent(), "a real pass code should resolve to a card");
        assertEquals(CardTextMatcher.MatchField.PASS_CODE, result.get().getMatchedField());
        // A confident single-print card matches by pass code directly; a card whose Konami ID
        // has more than one valid print code correctly defers to CardCandidates instead (Unit 7)
        // rather than silently picking one, so only assert the passCode equality in that case.
        if (result.get() instanceof CardTextMatcher.MatchResult matchResult) {
            assertEquals(sampleCard.getPassCode(), matchResult.getCard().getPassCode());
        }
    }

    @Test
    void matchText_realPassCode_withSurroundingWhitespace_stillResolves() {
        Card sampleCard = findAnyCardWithPassCode();

        Optional<CardTextMatcher.Resolution> result =
                CardTextMatcher.matchText("  " + sampleCard.getPassCode() + "  ");

        assertTrue(result.isPresent(), "whitespace around a real pass code should still resolve");
        assertEquals(CardTextMatcher.MatchField.PASS_CODE, result.get().getMatchedField());
    }

    // --- name tier: all nine declared languages, via a synthetic card -----------

    @Test
    void matchText_realPrintCode_resolvesViaPrintCodeTier() throws Exception {
        Map.Entry<String, Card> samplePrintedCard = findAnyPrintedCard();

        Optional<CardTextMatcher.Resolution> result =
                CardTextMatcher.matchText(samplePrintedCard.getKey());

        assertTrue(result.isPresent(), "a real print code should resolve to a card");
        assertEquals(CardTextMatcher.MatchField.PRINT_CODE, result.get().getMatchedField());
    }

    @Test
    void matchText_realPrintCode_lowercased_stillResolvesCaseInsensitively() throws Exception {
        Map.Entry<String, Card> samplePrintedCard = findAnyPrintedCard();

        Optional<CardTextMatcher.Resolution> result =
                CardTextMatcher.matchText(samplePrintedCard.getKey().toLowerCase());

        assertTrue(result.isPresent(), "print code matching should be case-insensitive");
        assertEquals(CardTextMatcher.MatchField.PRINT_CODE, result.get().getMatchedField());
    }

    // --- print code tier: artwork disambiguation, against live data -----------

    /**
     * Scans {@link Database#getAllPrintedCardsList()} for a print code whose Konami ID has more
     * than one alias-card artwork variant ({@link CardDatabaseManager#getAliasCards})
     * — the same fixture-hunting approach {@link #findAnyPrintedCard} and
     * {@link #findAnyCardWithEnglishName} already use elsewhere in this file, since a real
     * multi-artwork card (e.g. one with several alternate arts) is common enough in the loaded
     * data not to need a synthetic fixture, but isn't guaranteed to be any *specific* card.
     *
     * @return a print code for a multi-artwork Konami ID, or empty if the currently loaded data
     * happens to have none — callers should skip (not fail) the test in that case
     */
    private static Optional<String> findPrintCodeForMultiArtworkKonamiId() throws Exception {
        for (Map.Entry<String, Card> printedEntry : Database.getAllPrintedCardsList().entrySet()) {
            String konamiIdField = printedEntry.getValue().getKonamiId();
            if (konamiIdField == null || konamiIdField.isBlank()) {
                continue;
            }
            Integer konamiId;
            try {
                konamiId = Integer.valueOf(konamiIdField);
            } catch (NumberFormatException notANumber) {
                continue;
            }
            Integer representativePassCode = CardDatabaseManager.getKonamiIdToPassCode().get(konamiId);
            if (representativePassCode == null) {
                continue;
            }
            if (CardDatabaseManager.getAliasCards(representativePassCode).size() > 1) {
                return Optional.of(printedEntry.getKey());
            }
        }
        return Optional.empty();
    }

    @Test
    void matchText_printCodeForMultiArtworkKonamiId_returnsCardCandidatesInsteadOfAddingDirectly()
            throws Exception {
        Optional<String> multiArtworkPrintCode = findPrintCodeForMultiArtworkKonamiId();
        if (multiArtworkPrintCode.isEmpty()) {
            return; // the currently loaded data has no multi-artwork card; nothing to exercise
        }
        String printCode = multiArtworkPrintCode.get();

        Optional<CardTextMatcher.Resolution> result = CardTextMatcher.matchText(printCode);

        assertTrue(result.isPresent());
        CardTextMatcher.CardCandidates candidates = assertInstanceOf(
                CardTextMatcher.CardCandidates.class, result.get(),
                "a print code whose Konami ID has multiple artworks should defer to the artwork "
                        + "picker rather than adding one of them directly");
        assertEquals(CardTextMatcher.MatchField.PRINT_CODE, candidates.getMatchedField());
        assertTrue(candidates.getArtworkOptions().size() > 1);
        // The exact print code that was scanned is already fully known — unlike a name match,
        // which may leave several print codes to choose from — so exactly one should be offered.
        assertEquals(1, candidates.getPrintCodeOptions().size());
        assertEquals(printCode, candidates.getPrintCodeOptions().get(0).getPrintCode());
    }

    @Test
    void matchText_printCodeForSingleArtworkKonamiId_stillResolvesDirectlyAsBefore() throws Exception {
        // Regression check: a print code whose Konami ID has zero or one artwork option (the
        // overwhelmingly common case) must still resolve as a direct MatchResult, unchanged from
        // before the artwork-disambiguation fix above.
        Map.Entry<String, Card> samplePrintedCard = findAnyPrintedCard();
        String konamiIdField = samplePrintedCard.getValue().getKonamiId();
        Integer konamiId = konamiIdField != null && !konamiIdField.isBlank()
                ? Integer.valueOf(konamiIdField) : null;
        if (konamiId != null) {
            Integer representativePassCode = CardDatabaseManager.getKonamiIdToPassCode().get(konamiId);
            if (representativePassCode != null
                    && CardDatabaseManager.getAliasCards(representativePassCode).size() > 1) {
                return; // this particular sampled card happens to be multi-artwork; skip rather
                // than assert something this test isn't meant to cover
            }
        }

        Optional<CardTextMatcher.Resolution> result = CardTextMatcher.matchText(samplePrintedCard.getKey());

        assertTrue(result.isPresent());
        assertInstanceOf(CardTextMatcher.MatchResult.class, result.get());
    }

    // --- print code tier: confusable-character (0/O, 1/I) OCR misreads, via synthetic fixtures -

    @BeforeEach
    void invalidateMatcherIndexes() {
        CardTextMatcher.invalidateIndexes();
    }

    private static Card buildSyntheticPrintedCard(String printCode) {
        Card card = new Card();
        card.setPrintCode(printCode);
        return card;
    }

    @Test
    void matchText_printCodeWithDigitTailConfusion_stillResolves() throws Exception {
        String realPrintCode = "ZZTEST-EN001";
        Database.getAllPrintedCardsList().put(realPrintCode, buildSyntheticPrintedCard(realPrintCode));
        try {
            // '0' misread as 'O' in the trailing number — the zone the heuristic treats as
            // almost always digits — should resolve on the very first combination tried.
            Optional<CardTextMatcher.Resolution> result = CardTextMatcher.matchText("ZZTEST-EN0O1");

            assertTrue(result.isPresent(), "a print code with a digit-tail 0/O misread should still resolve");
            assertEquals(CardTextMatcher.MatchField.PRINT_CODE, result.get().getMatchedField());
        } finally {
            Database.getAllPrintedCardsList().remove(realPrintCode);
        }
    }

    @Test
    void matchText_printCodeWithLetterZoneConfusion_stillResolves() throws Exception {
        String realPrintCode = "ZZTEST-IN001";
        Database.getAllPrintedCardsList().put(realPrintCode, buildSyntheticPrintedCard(realPrintCode));
        try {
            // 'I' (a language-code letter) misread as '1' — the zone the heuristic treats as
            // almost always letters — should resolve on the very first combination tried.
            Optional<CardTextMatcher.Resolution> result = CardTextMatcher.matchText("ZZTEST-1N001");

            assertTrue(result.isPresent(), "a print code with a letter-zone 1/I misread should still resolve");
            assertEquals(CardTextMatcher.MatchField.PRINT_CODE, result.get().getMatchedField());
        } finally {
            Database.getAllPrintedCardsList().remove(realPrintCode);
        }
    }

    @Test
    void matchText_printCodeWithAmbiguousPreHyphenConfusion_resolvesViaHeuristicBestGuess() throws Exception {
        String realPrintCode = "ZZA1-EN001";
        Database.getAllPrintedCardsList().put(realPrintCode, buildSyntheticPrintedCard(realPrintCode));
        try {
            // '1' (the set code's own last character, right before the hyphen) misread as 'I' —
            // the heuristic's "often a digit" guess happens to be right here.
            Optional<CardTextMatcher.Resolution> result = CardTextMatcher.matchText("ZZAI-EN001");

            assertTrue(result.isPresent(),
                    "a print code with an ambiguous pre-hyphen 1/I misread should still resolve");
            assertEquals(CardTextMatcher.MatchField.PRINT_CODE, result.get().getMatchedField());
        } finally {
            Database.getAllPrintedCardsList().remove(realPrintCode);
        }
    }

    @Test
    void matchText_printCodeWhereHeuristicGuessesWrong_stillResolvesViaFallback() throws Exception {
        String realPrintCode = "ZZO-EN001";
        Database.getAllPrintedCardsList().put(realPrintCode, buildSyntheticPrintedCard(realPrintCode));
        try {
            // 'O' (the set code's own last character, right before the hyphen) misread as '0' —
            // the heuristic's "often a digit" guess is wrong here, since the real character is a
            // letter, so this only resolves via the fallback beyond the first combination tried.
            Optional<CardTextMatcher.Resolution> result = CardTextMatcher.matchText("ZZ0-EN001");

            assertTrue(result.isPresent(),
                    "a print code should still resolve even when the heuristic's first guess is wrong");
            assertEquals(CardTextMatcher.MatchField.PRINT_CODE, result.get().getMatchedField());
        } finally {
            Database.getAllPrintedCardsList().remove(realPrintCode);
        }
    }

    @Test
    void matchText_printCodeWithNoPlausibleConfusableVariant_returnsEmpty() {
        // A confusable character that genuinely doesn't correspond to anything in the database
        // should not produce a false positive match.
        Optional<CardTextMatcher.Resolution> result = CardTextMatcher.matchText("ZZNOTREAL-EN0O1");

        assertFalse(result.isPresent(), "a nonsense print code should not resolve to anything");
    }

    @Test
    void findByPrintCode_tooManyConfusableCharacters_returnsEmptyRatherThanExploding() throws Exception {
        // Five confusable characters exceeds MAX_CONFUSABLE_POSITIONS_TO_SUBSTITUTE (4); this
        // should return empty quickly rather than trying 2^5 combinations.
        Optional<Card> result = CardTextMatcher.findByPrintCode("00100");

        assertFalse(result.isPresent());
    }

    @Test
    void matchText_realEnglishName_resolvesViaNameTier() {
        Card sampleCard = findAnyCardWithEnglishName();

        Optional<CardTextMatcher.Resolution> result =
                CardTextMatcher.matchText(sampleCard.getName_EN());

        assertTrue(result.isPresent(), "a real English card name should resolve to a card");
        assertEquals(CardTextMatcher.MatchField.NAME, result.get().getMatchedField());
    }

    // --- tier priority: a digit-only string must not fall through to name tier ---

    @Test
    void matchText_realEnglishName_differentCase_stillResolves() {
        Card sampleCard = findAnyCardWithEnglishName();

        Optional<CardTextMatcher.Resolution> result =
                CardTextMatcher.matchText(sampleCard.getName_EN().toUpperCase());

        assertTrue(result.isPresent(), "name matching should be case-insensitive");
        assertEquals(CardTextMatcher.MatchField.NAME, result.get().getMatchedField());
    }

    // --- test fixtures, derived from live data ---------------------------------

    private static String corruptOneCharacter(String text) {
        char[] characters = text.toCharArray();
        char replacement = characters[0] == 'X' ? 'Y' : 'X';
        characters[0] = replacement;
        return new String(characters);
    }

    @Test
    void matchText_syntheticCardWithAccentedSpanishName_matchesWithoutAccent() {
        Card syntheticCard = buildSyntheticCardWithAllLanguageNames();
        Integer syntheticKey = -999002;
        Database.getAllCardsList().put(syntheticKey, syntheticCard);
        try {
            String nameWithoutAccent = "Nombre Espanol de Prueba Zzyx";

            Optional<CardTextMatcher.Resolution> result = CardTextMatcher.matchText(nameWithoutAccent);

            assertTrue(result.isPresent(), "a de-accented Spanish name should still resolve");
            assertEquals(CardTextMatcher.MatchField.NAME, result.get().getMatchedField());
        } finally {
            Database.getAllCardsList().remove(syntheticKey);
        }
    }

    /**
     * Registers one synthetic card with a distinct name in all nine
     * languages directly into {@link Database}'s live card map (there's no
     * real card in the loaded data guaranteed to have a distinct,
     * predictable name in all nine at once), confirms every one of the nine
     * resolves back to it via {@link CardTextMatcher#matchText}'s exact
     * linear-scan tier, then removes the synthetic entry so it doesn't leak
     * into other tests.
     */
    @Test
    void matchText_syntheticCardWithAllNineLanguageNames_resolvesViaEachOne() {
        Card syntheticCard = buildSyntheticCardWithAllLanguageNames();
        Integer syntheticKey = -999001;
        Database.getAllCardsList().put(syntheticKey, syntheticCard);
        try {
            String[] namesToTry = {
                    syntheticCard.getName_EN(), syntheticCard.getName_FR(), syntheticCard.getName_JA(),
                    syntheticCard.getName_ES(), syntheticCard.getName_DE(), syntheticCard.getName_IT(),
                    syntheticCard.getName_CN(), syntheticCard.getName_KR(), syntheticCard.getName_PT()
            };
            for (String name : namesToTry) {
                Optional<CardTextMatcher.Resolution> result = CardTextMatcher.matchText(name);
                assertTrue(result.isPresent(), "expected a match for name \"" + name + "\"");
                assertEquals(CardTextMatcher.MatchField.NAME, result.get().getMatchedField());
                // The synthetic fixture has no Konami ID, so resolveKonamiId always falls back to
                // wrapping the same card unchanged rather than ever returning CardCandidates.
                CardTextMatcher.MatchResult matchResult =
                        assertInstanceOf(CardTextMatcher.MatchResult.class, result.get());
                assertEquals(syntheticCard.getPassCode(), matchResult.getCard().getPassCode());
            }
        } finally {
            Database.getAllCardsList().remove(syntheticKey);
        }
    }

    // --- matchCandidates: Unit 6's multi-candidate entry point ------------------

    @Test
    void matchText_digitOnlyStringWithNoPassCodeMatch_doesNotAlsoTryNameTier() {
        // "0000000" is very unlikely to be any card's pass code or name; this
        // just confirms the digit-shaped routing doesn't throw or misbehave
        // when the pass-code tier finds nothing.
        Optional<CardTextMatcher.Resolution> result = CardTextMatcher.matchText("0000000");

        assertFalse(result.isPresent());
    }

    @Test
    void matchCandidates_null_returnsEmpty() {
        assertFalse(CardTextMatcher.matchCandidates(null).isPresent());
    }

    @Test
    void matchCandidates_emptyList_returnsEmpty() {
        assertFalse(CardTextMatcher.matchCandidates(List.of()).isPresent());
    }

    @Test
    void matchCandidates_allGarbageCandidates_returnsEmpty() {
        Optional<CardTextMatcher.Resolution> result = CardTextMatcher.matchCandidates(
                List.of("zzqxv nonsense", "not a card either", "0000000"));

        assertFalse(result.isPresent());
    }

    @Test
    void matchCandidates_realPassCodeAmongGarbage_resolvesRegardlessOfPosition() {
        Card sampleCard = findAnyCardWithPassCode();

        Optional<CardTextMatcher.Resolution> result = CardTextMatcher.matchCandidates(
                List.of("some flavor text noise", sampleCard.getPassCode(), "ATK/2500 DEF/2100"));

        assertTrue(result.isPresent(), "a real pass code among other candidates should still resolve");
        assertEquals(CardTextMatcher.MatchField.PASS_CODE, result.get().getMatchedField());
        if (result.get() instanceof CardTextMatcher.MatchResult matchResult) {
            assertEquals(sampleCard.getPassCode(), matchResult.getCard().getPassCode());
        }
    }

    @Test
    void matchCandidates_realPrintCodeAsFirstCandidate_resolvesViaPrintCodeTier() throws Exception {
        Map.Entry<String, Card> samplePrintedCard = findAnyPrintedCard();

        Optional<CardTextMatcher.Resolution> result = CardTextMatcher.matchCandidates(
                List.of(samplePrintedCard.getKey(), "some other noisy line"));

        assertTrue(result.isPresent(), "a real print code should resolve via the exact-code tier");
        assertEquals(CardTextMatcher.MatchField.PRINT_CODE, result.get().getMatchedField());
    }

    @Test
    void matchCandidates_printCodeCandidateWinsOverUnrelatedNameCandidate() throws Exception {
        // Regression check for the ordering bug caught during review: an exact print-code
        // candidate must win outright, even when a different candidate in the same cycle is a
        // real card name for some *other* card entirely (i.e. matchCandidates must not just
        // grab the first candidate that resolves to *anything*).
        Map.Entry<String, Card> samplePrintedCard = findAnyPrintedCard();
        Card unrelatedNamedCard = findAnyCardWithEnglishName();

        Optional<CardTextMatcher.Resolution> result = CardTextMatcher.matchCandidates(
                List.of(unrelatedNamedCard.getName_EN(), samplePrintedCard.getKey()));

        assertTrue(result.isPresent());
        assertEquals(CardTextMatcher.MatchField.PRINT_CODE, result.get().getMatchedField(),
                "an exact print code elsewhere in the cycle should win over a plain name match");
    }

    @Test
    void matchCandidates_nameCandidateAlone_resolvesViaNameFallback() {
        Card sampleCard = findAnyCardWithEnglishName();

        Optional<CardTextMatcher.Resolution> result =
                CardTextMatcher.matchCandidates(List.of("unrelated noise line", sampleCard.getName_EN()));

        assertTrue(result.isPresent(), "a real name with no accompanying print code should still resolve");
        if (result.get() instanceof CardTextMatcher.MatchResult matchResult) {
            assertEquals(sampleCard.getPassCode(), matchResult.getCard().getPassCode());
        } else if (result.get() instanceof CardTextMatcher.CardCandidates candidates
                && sampleCard.getKonamiId() != null) {
            assertEquals(Integer.parseInt(sampleCard.getKonamiId()), candidates.getKonamiId());
        }
    }

    @Test
    void matchCandidates_skipNameMatchingTrue_doesNotResolveViaNameFallback() {
        // Same fixture as matchCandidates_nameCandidateAlone_resolvesViaNameFallback above, which
        // confirms a bare name candidate normally *does* resolve via the name tier — this test
        // confirms skipNameMatching=true (rapid-scan mode's case) suppresses exactly that tier,
        // rather than skipNameMatching having no real effect.
        Card sampleCard = findAnyCardWithEnglishName();

        Optional<CardTextMatcher.Resolution> result = CardTextMatcher.matchCandidates(
                List.of("unrelated noise line", sampleCard.getName_EN()), true);

        assertFalse(result.isPresent(),
                "a bare name candidate should not resolve when the name-matching tier is skipped");
    }

    @Test
    void matchCandidates_skipNameMatchingTrue_stillResolvesViaExactCodeTier() throws Exception {
        // skipNameMatching only suppresses the name fallback — an exact print/pass code match
        // should resolve exactly as it would with the tier enabled.
        Map.Entry<String, Card> samplePrintedCard = findAnyPrintedCard();

        Optional<CardTextMatcher.Resolution> result = CardTextMatcher.matchCandidates(
                List.of(samplePrintedCard.getKey()), true);

        assertTrue(result.isPresent(), "an exact print code should still resolve with skipNameMatching=true");
        assertEquals(CardTextMatcher.MatchField.PRINT_CODE, result.get().getMatchedField());
    }

    @Test
    void matchCandidates_nameWithSlightlyNoisyPrintCode_narrowsToPrintCodeMatch() throws Exception {
        Map.Entry<String, Card> samplePrintedCard = findAnyPrintedCard();
        String realName = samplePrintedCard.getValue().getName_EN();
        // Skip this run if the sampled printed card has no English name or its print code is too
        // short to safely corrupt one character out of — rather than assert on data we can't
        // control, since this test's whole point is exercising the fuzzy tier against whatever
        // real data happens to be loaded.
        if (realName == null || realName.isBlank() || samplePrintedCard.getKey().length() < 2) {
            return;
        }
        String noisyPrintCode = corruptOneCharacter(samplePrintedCard.getKey());

        Optional<CardTextMatcher.Resolution> result =
                CardTextMatcher.matchCandidates(List.of(realName, noisyPrintCode));

        assertTrue(result.isPresent(), "a real name plus a one-character-off print code should still resolve");
        assertEquals(CardTextMatcher.MatchField.NAME_AND_PRINT_CODE, result.get().getMatchedField(),
                "name \"" + realName + "\", print code " + samplePrintedCard.getKey() + ", Konami IDs of the name "
                        + Model.Database.CardNameIndex.getKonamiIdsForName(realName));
    }

    @Test
    void namesOneCard_severalKonamiIdsOfOneCard_isNotAmbiguous() {
        Map<Integer, Integer> passCodes = Map.of(1, 100, 2, 100, 3, 200);

        assertTrue(CardTextMatcher.namesOneCard(Set.of(1), passCodes));
        assertTrue(CardTextMatcher.namesOneCard(Set.of(1, 2), passCodes));
        assertFalse(CardTextMatcher.namesOneCard(Set.of(1, 3), passCodes));
        assertFalse(CardTextMatcher.namesOneCard(Set.of(1, 9), passCodes));
        assertFalse(CardTextMatcher.namesOneCard(Set.of(), passCodes));
    }
}