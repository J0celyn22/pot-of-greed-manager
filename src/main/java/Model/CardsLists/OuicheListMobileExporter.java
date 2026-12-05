package Model.CardsLists;

import Model.Database.CardDatabaseManager;
import org.json.JSONObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.UnaryOperator;

/**
 * Writes the OuicheList mobile file: what the Android app imports to tell, for a scanned
 * card, whether it is still wanted (contract: {@code docs/spec/mobile-export.md}).
 *
 * <p>The file is built from the compact OuicheList ({@link OuicheList#getMaOuicheList()}
 * for the {@code missing} lines, {@link OuicheList#getMaOuicheListSubstandard()} for the
 * {@code substandard} lines), which gives the authoritative counts. The origins and the
 * owned copies of each line come from the detailed OuicheList. The caller recomputes the
 * OuicheList first; this class only reads it.
 */
public final class OuicheListMobileExporter {

    /**
     * Value of the {@code format} field.
     */
    public static final String FORMAT = "pot-of-greed-ouichelist-mobile";
    /**
     * Value of the {@code format_version} field.
     */
    public static final int FORMAT_VERSION = 1;
    /**
     * Largest {@code count} the contract allows for one entry.
     */
    static final int MAX_COUNT = 999;
    private static final Logger logger = LoggerFactory.getLogger(OuicheListMobileExporter.class);
    private static final String STATUS_MISSING = "missing";
    private static final String STATUS_SUBSTANDARD = "substandard";

    private OuicheListMobileExporter() {
        /* static utility */
    }

    /**
     * Returns the suggested file name, {@code OuicheListMobile_<yyyy-MM-dd>.txt}. The
     * extension is {@code .txt} because the Android file picker hides {@code .json} files;
     * the reader checks the {@code format} field, not the extension.
     */
    public static String defaultFileName(LocalDate date) {
        return "OuicheListMobile_" + date.format(DateTimeFormatter.ISO_LOCAL_DATE) + ".txt";
    }

    /**
     * Builds the file content from the current OuicheList and writes it completely or not
     * at all (temporary file in the same folder, then rename).
     *
     * @param target     the file to write
     * @param exportedAt the export time, written as {@code exported_at}
     * @return what was written
     * @throws IOException           when the file cannot be written
     * @throws IllegalStateException when the OuicheList has not been computed
     */
    public static MobileExport write(Path target, Instant exportedAt) throws IOException {
        return write(target, exportedAt, OuicheListMobileExporter::databaseBasePassCode);
    }

    /**
     * Same as {@link #write(Path, Instant)} with the passcode normalisation given by the
     * caller.
     *
     * @param basePassCode gives, for a passcode, the passcode written in the file
     */
    static MobileExport write(Path target, Instant exportedAt, UnaryOperator<String> basePassCode)
            throws IOException {
        MobileExport export = build(exportedAt, basePassCode);
        Path folder = target.toAbsolutePath().getParent();
        if (folder != null) {
            Files.createDirectories(folder);
        }
        Path temporaryFile = target.resolveSibling(target.getFileName() + ".tmp");
        try {
            Files.writeString(temporaryFile, export.content(), StandardCharsets.UTF_8);
            moveIntoPlace(temporaryFile, target);
        } finally {
            Files.deleteIfExists(temporaryFile);
        }
        logger.info("OuicheList mobile file written: {} ({} entries, {} skipped without passcode)",
                target, export.entryCount(), export.skippedWithoutPasscode());
        return export;
    }

    private static void moveIntoPlace(Path temporaryFile, Path target) throws IOException {
        try {
            Files.move(temporaryFile, target,
                    StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException exception) {
            Files.move(temporaryFile, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    /**
     * Builds the file content from the current OuicheList without writing anything.
     *
     * @throws IllegalStateException when the compact or the detailed OuicheList is missing
     */
    public static MobileExport build(Instant exportedAt) {
        return build(exportedAt, OuicheListMobileExporter::databaseBasePassCode);
    }

    /**
     * Returns the passcode of the first artwork of the card that {@code passCode} belongs
     * to (the database lists the artwork variants of a card in artwork order), or
     * {@code passCode} itself when the database does not know it. The phone identifies a card
     * by one passcode and cannot tell the artworks apart, so every variant is written under
     * the same passcode and the artwork goes in {@code artwork}.
     */
    static String databaseBasePassCode(String passCode) {
        try {
            List<Integer> variants = CardDatabaseManager.getPassCodeToOtherPassCodes().get(Integer.valueOf(passCode));
            if (variants != null && !variants.isEmpty()) {
                return String.valueOf(variants.get(0));
            }
        } catch (Exception exception) {
            logger.warn("Base passcode of {} not found in the database: {}", passCode, exception.getMessage());
        }
        return passCode;
    }

    /**
     * Builds the file content with the passcode normalisation given by the caller.
     *
     * @param basePassCode gives, for a normalised passcode, the passcode written in the file
     */
    static MobileExport build(Instant exportedAt, UnaryOperator<String> basePassCode) {
        if (OuicheList.getMaOuicheList() == null
                || OuicheList.getMaOuicheListCounts() == null
                || OuicheList.getDetailedOuicheList() == null) {
            throw new IllegalStateException("The OuicheList must be computed before it is exported.");
        }

        Map<String, ExportEntry> entries = new LinkedHashMap<>();
        Map<String, SkippedCard> skippedCards = new LinkedHashMap<>();
        collectEntries(OwnershipStatus.MISSING,
                OuicheList.getMaOuicheList(), OuicheList.getMaOuicheListCounts(),
                basePassCode, entries, skippedCards);
        collectEntries(OwnershipStatus.OWNED_SUBSTANDARD,
                OuicheList.getMaOuicheListSubstandard(), OuicheList.getMaOuicheListSubstandardCounts(),
                basePassCode, entries, skippedCards);

        int skipped = 0;
        for (SkippedCard skippedCard : skippedCards.values()) {
            skipped += skippedCard.count();
            logger.warn("Not exported, no usable passcode: {}", skippedCard.describe());
        }
        String content = toJson(exportedAt, skipped, new ArrayList<>(entries.values()));
        return new MobileExport(content, entries.size(), skipped, new ArrayList<>(skippedCards.values()));
    }

    /**
     * Adds the lines of {@code compactMap} to {@code entries}: one entry per distinct
     * (passcode, artwork, condition, rarity, print code), whatever the status and the place
     * where the card is wanted. Compact keys that give the same tuple (they differ by their
     * image path or by their status) are merged: counts added, origins and owned copies
     * concatenated. Cards without a usable passcode go to {@code skippedCards}.
     */
    private static void collectEntries(
            OwnershipStatus status,
            Map<String, CardElement> compactMap,
            Map<String, Integer> compactCounts,
            UnaryOperator<String> basePassCode,
            Map<String, ExportEntry> entries,
            Map<String, SkippedCard> skippedCards) {

        if (compactMap == null || compactCounts == null) {
            return;
        }

        Map<String, List<SlotOrigin>> slotsByKey = collectSlotsByKey(status);

        for (Map.Entry<String, CardElement> compactEntry : compactMap.entrySet()) {
            String compactKey = compactEntry.getKey();
            CardElement representative = compactEntry.getValue();
            int count = compactCounts.getOrDefault(compactKey, 1);

            List<SlotOrigin> slotOrigins = slotsByKey.getOrDefault(compactKey, List.of());
            String passcode = normalisePasscode(representative.getCard());
            if (passcode == null) {
                addSkippedCard(representative.getCard(), count, slotOrigins, skippedCards);
                continue;
            }

            ExportEntry candidate = new ExportEntry(
                    basePassCode.apply(passcode),
                    printCodeOf(representative),
                    artworkOf(representative),
                    conditionCodeOf(representative.getCondition()),
                    rarityCodeOf(representative.getRarity()));
            ExportEntry entry = entries.computeIfAbsent(candidate.tupleKey(), tupleKey -> candidate);
            if (status == OwnershipStatus.OWNED_SUBSTANDARD) {
                entry.substandardCount += count;
            } else {
                entry.missingCount += count;
            }

            for (SlotOrigin slotOrigin : slotOrigins) {
                entry.origins.add(slotOrigin.origin);
                if (status == OwnershipStatus.OWNED_SUBSTANDARD) {
                    entry.addOwnedCopy(slotOrigin.slot.getMatchedOwnedCopy());
                }
            }
        }
    }

    private static void addSkippedCard(
            Card card, int count, List<SlotOrigin> slotOrigins, Map<String, SkippedCard> skippedCards) {

        String key = card.getPassCode() + "|" + card.getPrintCode() + "|" + card.getKonamiId()
                + "|" + card.getImagePath();
        List<String> origins = new ArrayList<>();
        for (SlotOrigin slotOrigin : slotOrigins) {
            String origin = slotOrigin.origin.describe();
            if (!origins.contains(origin)) {
                origins.add(origin);
            }
        }
        SkippedCard previous = skippedCards.get(key);
        if (previous != null) {
            count += previous.count();
            for (String origin : previous.origins()) {
                if (!origins.contains(origin)) {
                    origins.add(origin);
                }
            }
        }
        skippedCards.put(key, new SkippedCard(
                passcodeProblemOf(card), card.getNameOrNumber(), card.getPassCode(), card.getPrintCode(),
                card.getKonamiId(), card.getImagePath(), count, origins));
    }

    // =========================================================================
    // Entries
    // =========================================================================

    /**
     * Says in words why the passcode of {@code card} cannot be exported.
     */
    private static String passcodeProblemOf(Card card) {
        String passCode = card.getPassCode();
        if (passCode != null && !passCode.trim().isEmpty()) {
            return "passcode is not a positive number";
        }
        boolean hasPrintCode = card.getPrintCode() != null && !card.getPrintCode().trim().isEmpty();
        if (card.getKonamiId() != null && !card.getKonamiId().trim().isEmpty()) {
            return "Konami ID has no passcode in the database";
        }
        if (hasPrintCode) {
            return "print code not found in the database";
        }
        return "no identifier at all";
    }

    /**
     * Walks the detailed OuicheList in display order (normal Collections, standalone Decks,
     * Loose Collections) and groups the slots having {@code status} by compact key.
     */
    private static Map<String, List<SlotOrigin>> collectSlotsByKey(OwnershipStatus status) {
        Map<String, List<SlotOrigin>> slotsByKey = new LinkedHashMap<>();
        DecksAndCollectionsList detailed = OuicheList.getDetailedOuicheList();

        if (detailed.getCollections() != null) {
            for (ThemeCollection collection : detailed.getCollections()) {
                if (!Boolean.TRUE.equals(collection.getConnectToWholeCollection())) {
                    collectCollectionSlots(collection, status, slotsByKey);
                }
            }
        }
        if (detailed.getDecks() != null) {
            for (Deck deck : detailed.getDecks()) {
                collectDeckSlots(deck, null, status, slotsByKey);
            }
        }
        if (detailed.getCollections() != null) {
            for (ThemeCollection collection : detailed.getCollections()) {
                if (Boolean.TRUE.equals(collection.getConnectToWholeCollection())) {
                    collectCollectionSlots(collection, status, slotsByKey);
                }
            }
        }
        return slotsByKey;
    }

    private static void collectCollectionSlots(
            ThemeCollection collection, OwnershipStatus status, Map<String, List<SlotOrigin>> slotsByKey) {

        if (collection.getLinkedDecks() != null) {
            for (List<Deck> deckGroup : collection.getLinkedDecks()) {
                for (Deck deck : deckGroup) {
                    collectDeckSlots(deck, collection.getName(), status, slotsByKey);
                }
            }
        }
        Origin collectionOrigin = new Origin(collection.getName(), null);
        collectSectionSlots(collection.getCardsList(), collectionOrigin, status, slotsByKey);
    }

    private static void collectDeckSlots(
            Deck deck, String collectionName, OwnershipStatus status, Map<String, List<SlotOrigin>> slotsByKey) {

        Origin deckOrigin = new Origin(collectionName, deck.getName());
        collectSectionSlots(deck.getMainDeck(), deckOrigin, status, slotsByKey);
        collectSectionSlots(deck.getExtraDeck(), deckOrigin, status, slotsByKey);
        collectSectionSlots(deck.getSideDeck(), deckOrigin, status, slotsByKey);
    }

    private static void collectSectionSlots(
            List<CardElement> section, Origin origin, OwnershipStatus status,
            Map<String, List<SlotOrigin>> slotsByKey) {

        if (section == null) {
            return;
        }
        for (CardElement slot : section) {
            if (slot == null || slot.getCard() == null || slot.getOwnershipStatus() != status) {
                continue;
            }
            String key = OuicheList.cardKey(slot);
            if (key == null) {
                continue;
            }
            slotsByKey.computeIfAbsent(key, newKey -> new ArrayList<>()).add(new SlotOrigin(slot, origin));
        }
    }

    /**
     * Returns the passcode as decimal digits without leading zeros, or {@code null} when
     * the card has no usable passcode.
     */
    static String normalisePasscode(Card card) {
        if (card == null || card.getPassCode() == null) {
            return null;
        }
        String trimmed = card.getPassCode().trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        for (int i = 0; i < trimmed.length(); i++) {
            char character = trimmed.charAt(i);
            if (character < '0' || character > '9') {
                return null;
            }
        }
        int firstSignificant = 0;
        while (firstSignificant < trimmed.length() && trimmed.charAt(firstSignificant) == '0') {
            firstSignificant++;
        }
        if (firstSignificant == trimmed.length()) {
            return null;
        }
        return trimmed.substring(firstSignificant);
    }

    private static String printCodeOf(CardElement slot) {
        String printCode = slot.getCard().getPrintCode();
        if (printCode == null || printCode.trim().isEmpty()) {
            return null;
        }
        return printCode.trim();
    }

    // =========================================================================
    // Field conversions
    // =========================================================================

    private static Integer artworkOf(CardElement slot) {
        if (Boolean.TRUE.equals(slot.getSpecificArtwork()) && slot.getArtwork() >= 1) {
            return slot.getArtwork();
        }
        return null;
    }

    private static String conditionCodeOf(CardCondition condition) {
        return condition != null ? condition.getCode() : null;
    }

    private static String rarityCodeOf(CardRarity rarity) {
        return rarity != null ? rarity.getCode() : null;
    }

    private static String toJson(Instant exportedAt, int skipped, List<ExportEntry> entries) {
        StringBuilder json = new StringBuilder();
        json.append("{\n");
        json.append("  \"format\": ").append(JSONObject.quote(FORMAT)).append(",\n");
        json.append("  \"format_version\": ").append(FORMAT_VERSION).append(",\n");
        String exportedAtText = DateTimeFormatter.ISO_INSTANT.format(exportedAt.truncatedTo(ChronoUnit.SECONDS));
        json.append("  \"exported_at\": ").append(JSONObject.quote(exportedAtText)).append(",\n");
        json.append("  \"skipped_without_passcode\": ").append(skipped).append(",\n");
        json.append("  \"entries\": [");
        for (int i = 0; i < entries.size(); i++) {
            json.append(i == 0 ? "\n" : ",\n");
            appendEntry(json, entries.get(i));
        }
        json.append(entries.isEmpty() ? "]\n" : "\n  ]\n");
        json.append("}\n");
        return json.toString();
    }

    private static void appendEntry(StringBuilder json, ExportEntry entry) {
        json.append("    {\n");
        json.append("      \"passcode\": ").append(JSONObject.quote(entry.passcode)).append(",\n");
        json.append("      \"print_code\": ").append(quoteOrNull(entry.printCode)).append(",\n");
        json.append("      \"artwork\": ").append(entry.artwork != null ? entry.artwork.toString() : "null").append(",\n");
        json.append("      \"count\": ").append(entry.count()).append(",\n");
        json.append("      \"condition\": ").append(quoteOrNull(entry.condition)).append(",\n");
        json.append("      \"rarity\": ").append(quoteOrNull(entry.rarity)).append(",\n");
        json.append("      \"status\": ").append(JSONObject.quote(entry.status())).append(",\n");
        List<OwnedValues> ownedCopies = entry.ownedCopies();
        if (STATUS_SUBSTANDARD.equals(entry.status()) || !ownedCopies.isEmpty()) {
            json.append("      \"owned\": [");
            for (int i = 0; i < ownedCopies.size(); i++) {
                json.append(i == 0 ? "" : ", ");
                json.append("{ \"condition\": ").append(quoteOrNull(ownedCopies.get(i).condition));
                json.append(", \"rarity\": ").append(quoteOrNull(ownedCopies.get(i).rarity)).append(" }");
            }
            json.append("],\n");
        }
        json.append("      \"origins\": [");
        int originIndex = 0;
        for (Origin origin : entry.origins) {
            json.append(originIndex == 0 ? "" : ", ");
            json.append("{ \"collection\": ").append(quoteOrNull(origin.collection));
            json.append(", \"deck\": ").append(quoteOrNull(origin.deck)).append(" }");
            originIndex++;
        }
        json.append("]\n");
        json.append("    }");
    }

    // =========================================================================
    // JSON writing
    // =========================================================================

    private static String quoteOrNull(String value) {
        return value != null ? JSONObject.quote(value) : "null";
    }

    /**
     * The file content together with what the user must be told about it.
     *
     * @param content                the JSON text of the file
     * @param entryCount             the number of entries written
     * @param skippedWithoutPasscode the number of wanted copies left out because the card
     *                               has no passcode
     * @param skippedCards           what was left out, one item per distinct card, so that
     *                               the user can find out why it has no passcode
     */
    public record MobileExport(
            String content, int entryCount, int skippedWithoutPasscode, List<SkippedCard> skippedCards) {
    }

    /**
     * A wanted card that could not be exported because it has no usable passcode.
     *
     * @param reason    why the passcode is unusable, in words
     * @param name      the card name, or the print code or passcode when it has no name
     * @param passCode  the raw passcode of the card (may be null)
     * @param printCode the print code of the card (may be null)
     * @param konamiId  the Konami ID of the card (may be null)
     * @param imagePath the image path of the card (may be null)
     * @param count     the number of wanted copies left out
     * @param origins   where the card is wanted, as "Collection / Deck" texts
     */
    public record SkippedCard(
            String reason, String name, String passCode, String printCode, String konamiId,
            String imagePath, int count, List<String> origins) {

        /**
         * One line describing this card, for the log and the result dialog.
         */
        public String describe() {
            return count + " x " + name + " | " + reason
                    + " | passCode=" + passCode + " | printCode=" + printCode
                    + " | konamiId=" + konamiId + " | imagePath=" + imagePath
                    + " | wanted in: " + String.join("; ", origins);
        }
    }

    // =========================================================================
    // Value holders
    // =========================================================================

    /**
     * A deck or a collection that wants a card ({@code null} parts are absent).
     */
    private record Origin(String collection, String deck) {

        private String describe() {
            if (collection != null && deck != null) {
                return collection + " / " + deck;
            }
            return collection != null ? collection : String.valueOf(deck);
        }
    }

    private record SlotOrigin(CardElement slot, Origin origin) {
    }

    private record OwnedValues(String condition, String rarity) {
    }

    /**
     * One entry of the file while it is being assembled.
     */
    private static final class ExportEntry {
        private final String passcode;
        private final String printCode;
        private final Integer artwork;
        private final String condition;
        private final String rarity;
        private final Set<Origin> origins = new LinkedHashSet<>();
        private final List<OwnedValues> ownedCopies = new ArrayList<>();
        private int missingCount;
        private int substandardCount;

        private ExportEntry(String passcode, String printCode, Integer artwork,
                            String condition, String rarity) {
            this.passcode = passcode;
            this.printCode = printCode;
            this.artwork = artwork;
            this.condition = condition;
            this.rarity = rarity;
        }

        private String tupleKey() {
            return passcode + "|" + artwork + "|" + printCode + "|" + condition + "|" + rarity;
        }

        /**
         * The number of copies still wanted, whatever their status.
         */
        private int count() {
            return Math.min(MAX_COUNT, missingCount + substandardCount);
        }

        /**
         * {@code substandard} when every wanted copy is covered by an owned copy of lower
         * quality, {@code missing} otherwise (the owned copies of a mixed entry are still
         * listed in {@code owned}).
         */
        private String status() {
            return missingCount == 0 && substandardCount > 0 ? STATUS_SUBSTANDARD : STATUS_MISSING;
        }

        private void addOwnedCopy(CardElement ownedCopy) {
            if (ownedCopy == null) {
                return;
            }
            ownedCopies.add(new OwnedValues(
                    conditionCodeOf(ownedCopy.getCondition()), rarityCodeOf(ownedCopy.getRarity())));
        }

        /**
         * The remembered owned copies, never more than the number of copies still wanted.
         */
        private List<OwnedValues> ownedCopies() {
            return ownedCopies.subList(0, Math.min(ownedCopies.size(), count()));
        }
    }
}
