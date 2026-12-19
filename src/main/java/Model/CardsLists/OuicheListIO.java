package Model.CardsLists;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static Model.CardsLists.ListDifferenceIntersection.ListDifIntersectKonamiId;
import static Model.CardsLists.ListDifferenceIntersection.ListDifIntersectPrintcode;

/**
 * File I/O operations for the OuicheList: importing and saving the detailed
 * OuicheList, the unused-cards list, and the third-party cards list.
 *
 * <p>All methods read from and write to {@link OuicheList}'s static state via
 * its public getters and setters.  No computation logic lives here — that
 * belongs to {@link OuicheList} itself.
 */
public final class OuicheListIO {

    private static final Logger logger = LoggerFactory.getLogger(OuicheListIO.class);

    /**
     * Header decorations of OuicheListDetailed.txt: written by {@link #ouicheListSave}, removed by {@link #importOuicheList}.
     */
    private static final String COLLECTION_HEADER_SUFFIX = "========";
    private static final String LINKED_DECK_HEADER_SUFFIX = "------------";
    private static final String STANDALONE_DECK_HEADER_SUFFIX = "-------";
    private static final String OWN_CARDS_MARKER = "---Collection----------";
    private static final String DECKS_SECTION_MARKER = "===Decks===============";

    /**
     * First line of a file written in format 3; the number is the version of the format.
     */
    private static final String FORMAT_MARKER_PREFIX = "#OuicheList format ";
    private static final int SAVED_FORMAT_VERSION = 3;
    private static final String FORMAT_MARKER = FORMAT_MARKER_PREFIX + SAVED_FORMAT_VERSION;
    private static final String MAIN_SECTION_MARKER = "#main";
    private static final String EXTRA_SECTION_MARKER = "#extra";
    private static final String SIDE_SECTION_MARKER = "!side";
    private static final String LINKED_GROUP_SEPARATOR = "##";
    private static final String AVAILABLE_SECTION_MARKER = "#Available";

    /**
     * The number of copies written before a card in the compact file: {@code 3x12345678,*2|NM|R}.
     */
    private static final Pattern COPIES_PREFIX = Pattern.compile("^([0-9]+)x(.+)$");
    private static final String COMPACT_FORMAT_MARKER = "#OuicheList compact format 3";
    private static final String CARD_DATA_PREFIX = "#card data ";
    private static final String MISSING_SECTION_MARKER = "#Missing";
    private static final String UPGRADE_SECTION_MARKER = "#Upgrade";

    private OuicheListIO() { /* static utility */ }

    // ── Import ────────────────────────────────────────────────────────────────

    /**
     * Imports the detailed OuicheList from a file.
     *
     * <p>The file is expected to be a text file with the following structure:
     * <ul>
     *     <li>Lines starting with {@code "==="} mark a new collection; the text
     *         after {@code "==="} is used as the collection name.</li>
     *     <li>Lines starting with {@code "---"} mark a new deck or the
     *         collection's card list ({@code "---Collection"}); the text after
     *         {@code "---"} is used as the deck name.</li>
     *     <li>All other non-empty lines are card lines parsed as
     *         {@link CardElement}s. Only {@link OwnershipStatus#MISSING} cards
     *         are added to the compact map.</li>
     * </ul>
     *
     * @param filePath the path to the file to import
     * @throws Exception if the file cannot be read or parsed
     */
    /**
     * Name written in a header line: the line without its three-character prefix and without the
     * decoration {@code suffix} that the save appends. A line decorated with another length (an
     * older or hand-edited file) loses its whole trailing run of the same character.
     */
    private static String headerName(String line, String suffix) {
        String body = line.substring(3);
        if (body.endsWith(suffix)) {
            return body.substring(0, body.length() - suffix.length());
        }
        char decorator = line.charAt(0);
        int end = body.length();
        while (end > 0 && body.charAt(end - 1) == decorator) {
            end--;
        }
        return body.substring(0, end).trim();
    }

    public static void importOuicheList(String filePath) throws Exception {
        List<String> lines = CardsListFile.readFile(filePath);

        List<CardElement> keptCards = new ArrayList<>();
        DecksAndCollectionsList detailedOuicheList = parseDetailedLines(lines, true, keptCards).detailedList();

        LinkedHashMap<String, CardElement> maOuicheList = new LinkedHashMap<>();
        LinkedHashMap<String, Integer> maOuicheListCounts = new LinkedHashMap<>();
        for (CardElement card : keptCards) {
            String key = OuicheList.cardKey(card);
            if (key != null) {
                maOuicheList.putIfAbsent(key, card);
                maOuicheListCounts.merge(key, 1, Integer::sum);
            }
        }

        OuicheList.setDetailedOuicheList(detailedOuicheList);
        OuicheList.setMaOuicheList(maOuicheList);
        OuicheList.setMaOuicheListCounts(maOuicheListCounts);
        OuicheList.setMaOuicheListSubstandard(new LinkedHashMap<>());
        OuicheList.setMaOuicheListSubstandardCounts(new LinkedHashMap<>());
    }

    /**
     * Loads a detailed OuicheList saved by {@link #ouicheListSave} in the current format, with
     * everything it holds: statuses (including substandard and the owned copy's condition and
     * rarity), wanted condition, rarity and tags, deck sections, groups of linked decks, Global
     * Collections and standalone Decks. The compact lists are rebuilt from the detailed list.
     *
     * <p>Nothing is replaced when the file is absent, unreadable, of another format version or
     * malformed: the caller then regenerates the list.</p>
     *
     * @param filePath the saved file
     * @return {@code true} when the file was read and the in-memory OuicheList replaced
     */
    public static boolean loadSavedOuicheList(String filePath) {
        Path file = Paths.get(filePath);
        if (!Files.isRegularFile(file)) {
            return false;
        }
        List<String> lines;
        try {
            lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        } catch (IOException exception) {
            logger.warn("loadSavedOuicheList: {} cannot be read", filePath, exception);
            return false;
        }
        if (!hasCurrentFormatMarker(lines, filePath)) {
            return false;
        }
        ParsedOuicheList parsed;
        try {
            parsed = parseDetailedLines(lines, false, new ArrayList<>());
        } catch (Exception exception) {
            logger.warn("loadSavedOuicheList: {} is malformed", filePath, exception);
            return false;
        }
        if (!parsed.hasUnusedSection()) {
            logger.info("loadSavedOuicheList: {} has no {} section, it is not complete", filePath,
                    AVAILABLE_SECTION_MARKER);
            return false;
        }

        OuicheList.setDetailedOuicheList(parsed.detailedList());
        OuicheList.setUnusedCards(parsed.unusedCards());
        OuicheList.setListsIntersection(new ArrayList<>());
        LinkedHashMap<String, CardElement> missingMap = new LinkedHashMap<>();
        LinkedHashMap<String, Integer> missingCounts = new LinkedHashMap<>();
        LinkedHashMap<String, CardElement> substandardMap = new LinkedHashMap<>();
        LinkedHashMap<String, Integer> substandardCounts = new LinkedHashMap<>();
        OuicheList.buildCompactMapForStatus(OwnershipStatus.MISSING, missingMap, missingCounts);
        OuicheList.buildCompactMapForStatus(OwnershipStatus.OWNED_SUBSTANDARD, substandardMap, substandardCounts);
        OuicheList.setMaOuicheList(missingMap);
        OuicheList.setMaOuicheListCounts(missingCounts);
        OuicheList.setMaOuicheListSubstandard(substandardMap);
        OuicheList.setMaOuicheListSubstandardCounts(substandardCounts);
        return true;
    }

    private static boolean hasCurrentFormatMarker(List<String> lines, String filePath) {
        for (String line : lines) {
            if (line.trim().isEmpty()) {
                continue;
            }
            if (line.equals(FORMAT_MARKER)) {
                return true;
            }
            logger.info("loadSavedOuicheList: {} is not in format {} (first line: {})",
                    filePath, SAVED_FORMAT_VERSION, line);
            return false;
        }
        return false;
    }

    /**
     * Reads the lines of a saved OuicheList into a detailed list. Marker lines of format 3
     * ({@code #...}, {@code !side}, {@code ##}) are understood, and a file of the older format is
     * read the same way (no marker: every card of a deck is a main deck card).
     *
     * @param lines      the lines of the file
     * @param wantedOnly {@code true} to keep only the cards still to get: owned cards are skipped and
     *                   a substandard slot is read as a missing one (the Friend's Collection import)
     * @param keptCards  receives the cards added to the list, in file order
     */
    private static ParsedOuicheList parseDetailedLines(
            List<String> lines, boolean wantedOnly, List<CardElement> keptCards) throws Exception {
        DecksAndCollectionsList detailedOuicheList = new DecksAndCollectionsList();
        List<CardElement> unusedCards = new ArrayList<>();
        boolean inUnusedSection = false;
        boolean hasUnusedSection = false;
        ThemeCollection currentCollection = null;
        List<List<Deck>> currentGroups = new ArrayList<>();
        List<Deck> currentGroup = new ArrayList<>();
        Deck currentDeck = null;
        DeckSection currentSection = DeckSection.MAIN;
        boolean isDecksSection = false;

        for (String line : lines) {
            if (line.trim().isEmpty()) {
                // A blank line is not a card: it would be read as a card without any code
                continue;
            }
            if (line.startsWith("#") || line.startsWith("!")) {
                if (line.equals(MAIN_SECTION_MARKER)) {
                    currentSection = DeckSection.MAIN;
                } else if (line.equals(EXTRA_SECTION_MARKER)) {
                    currentSection = DeckSection.EXTRA;
                } else if (line.equals(SIDE_SECTION_MARKER)) {
                    currentSection = DeckSection.SIDE;
                } else if (line.equals(LINKED_GROUP_SEPARATOR)) {
                    if (!currentGroup.isEmpty()) {
                        currentGroups.add(currentGroup);
                    }
                    currentGroup = new ArrayList<>();
                    currentDeck = null;
                } else if ((line.equals(ThemeCollection.GLOBAL_MARKER) || line.equals(ThemeCollection.LEGACY_LOOSE_MARKER))
                        && currentCollection != null) {
                    currentCollection.setGlobal(true);
                } else if (line.equals(AVAILABLE_SECTION_MARKER)) {
                    finishCollection(detailedOuicheList, currentCollection, currentGroups, currentGroup);
                    currentCollection = null;
                    currentGroups = new ArrayList<>();
                    currentGroup = new ArrayList<>();
                    currentDeck = null;
                    inUnusedSection = true;
                    hasUnusedSection = true;
                }
                continue;
            }
            if (inUnusedSection) {
                if (!wantedOnly) {
                    unusedCards.add(new CardElement(line.trim()));
                }
                continue;
            }
            if (line.equals(DECKS_SECTION_MARKER)) {
                // Standalone Decks follow: they are decks, not cards of a Collection named Decks
                finishCollection(detailedOuicheList, currentCollection, currentGroups, currentGroup);
                currentCollection = null;
                currentGroups = new ArrayList<>();
                currentGroup = new ArrayList<>();
                currentDeck = null;
                isDecksSection = true;
            } else if (line.startsWith("===")) {
                finishCollection(detailedOuicheList, currentCollection, currentGroups, currentGroup);
                currentCollection = new ThemeCollection();
                currentCollection.setName(headerName(line, COLLECTION_HEADER_SUFFIX));
                currentGroups = new ArrayList<>();
                currentGroup = new ArrayList<>();
                currentDeck = null;
                isDecksSection = false;
            } else if (line.equals(OWN_CARDS_MARKER)) {
                // The cards that follow belong to the Collection itself, not to a deck
                currentDeck = null;
            } else if (line.startsWith("---")) {
                currentDeck = new Deck();
                currentSection = DeckSection.MAIN;
                currentDeck.setName(headerName(line,
                        isDecksSection ? STANDALONE_DECK_HEADER_SUFFIX : LINKED_DECK_HEADER_SUFFIX));
                if (isDecksSection || currentCollection == null) {
                    detailedOuicheList.addDeck(currentDeck);
                } else {
                    currentGroup.add(currentDeck);
                }
            } else {
                CardElement card = new CardElement(line.trim());
                if (wantedOnly) {
                    if (card.getOwnershipStatus() == OwnershipStatus.OWNED) {
                        continue;
                    }
                    card.setOwnershipStatus(OwnershipStatus.MISSING);
                }
                if (currentDeck != null) {
                    addToDeckSection(currentDeck, currentSection, card);
                } else if (currentCollection != null) {
                    currentCollection.getCardsList().add(card);
                } else {
                    continue;
                }
                keptCards.add(card);
            }
        }
        finishCollection(detailedOuicheList, currentCollection, currentGroups, currentGroup);
        return new ParsedOuicheList(detailedOuicheList, unusedCards, hasUnusedSection);
    }

    private static void addToDeckSection(Deck deck, DeckSection section, CardElement card) {
        if (section == DeckSection.EXTRA) {
            deck.getExtraDeck().add(card);
        } else if (section == DeckSection.SIDE) {
            deck.getSideDeck().add(card);
        } else {
            deck.AddCardMain(card);
        }
    }

    private static void finishCollection(DecksAndCollectionsList detailedOuicheList, ThemeCollection collection,
                                         List<List<Deck>> groups, List<Deck> lastGroup) {
        if (collection == null) {
            return;
        }
        List<List<Deck>> allGroups = new ArrayList<>(groups);
        if (!lastGroup.isEmpty()) {
            allGroups.add(lastGroup);
        }
        collection.setLinkedDecks(allGroups);
        detailedOuicheList.addCollection(collection);
    }

    /**
     * Imports a third-party available cards list from the given file.
     *
     * <p>Lines starting with {@code "="}, {@code "-"}, or {@code "#"}, and
     * empty lines, are ignored.  All other lines are parsed as
     * {@link CardElement}s and stored in {@link OuicheList#getThirdPartyList()}.
     * A line starting with a number and a lowercase {@code x} ({@code 3x12345678,*2|NM|R}, as written by
     * {@link #ouicheListCompactSave}) stands for that many copies. In a file that starts with the compact format
     * line, the fourth field of a card line is the print code ({@code [S4-91]}); in any other file that position
     * holds the tags.
     *
     * @param filePath the path to the file to import
     * @throws Exception if the file cannot be read
     */
    public static void importThirdPartyList(String filePath) throws Exception {
        List<String> lines = CardsListFile.readFile(filePath);

        List<CardElement> thirdPartyList = new ArrayList<>();
        boolean compactFile = false;
        for (String line : lines) {
            if (!line.trim().isEmpty()) {
                compactFile = CompactLineReader.isFormatLine(line);
                break;
            }
        }
        for (String line : lines) {
            if (!line.startsWith("=")
                    && !line.startsWith("-")
                    && !line.startsWith("#")
                    && !line.trim().isEmpty()) {
                String card = line.trim();
                int copies = 1;
                Matcher multiplier = COPIES_PREFIX.matcher(card);
                if (multiplier.matches()) {
                    copies = Integer.parseInt(multiplier.group(1));
                    card = multiplier.group(2);
                }
                for (int i = 0; i < copies; i++) {
                    thirdPartyList.add(compactFile ? CompactLineReader.readCard(card) : new CardElement(card));
                }
            }
        }
        OuicheList.setThirdPartyList(thirdPartyList);
    }

    /**
     * Saves the detailed OuicheList to a file in format 3, so that {@link #loadSavedOuicheList} can use
     * it instead of a regeneration.
     *
     * <p>File format: the first line is {@code #OuicheList format 3}; collections are separated by
     * {@code "===Name========"} headers (a Global Collection is followed by {@code #Global}; the old {@code #Loose} is still read);
     * linked decks by {@code "---DeckName------------"} headers, with {@code ##} between two groups of linked decks;
     * the collection's own card list by a {@code "---Collection----------"} header; standalone decks by a
     * {@code "===Decks==============="} header followed by per-deck {@code "---DeckName-------"} headers.
     * A deck lists its cards under {@code #main}, {@code #extra} and {@code !side} (a part with no card is
     * not written). The last section, {@code #Available}, lists the "Available cards" (owned copies that no slot uses), which the
     * incremental updates need; a file without it is not complete. A card line is written by
     * {@link CardElement#toOuicheListLine()}.</p>
     *
     * <p>The file is written next to its target and then moved over it: an interrupted save leaves the
     * previous file untouched.</p>
     *
     * @param filePath the path of the file to write
     * @throws IOException if the file cannot be written
     */
    public static void ouicheListSave(String filePath) throws IOException {
        Path target = Paths.get(filePath);
        Path temporary = target.resolveSibling(target.getFileName() + ".tmp");
        DecksAndCollectionsList detailedOuicheList = OuicheList.getDetailedOuicheList();
        try {
            try (BufferedWriter writer = Files.newBufferedWriter(temporary, StandardCharsets.UTF_8)) {
                writer.write(FORMAT_MARKER);
                writer.newLine();
                for (ThemeCollection collection : detailedOuicheList.getCollections()) {
                    writeCollection(writer, collection);
                }
                writer.write(DECKS_SECTION_MARKER);
                writer.newLine();
                for (Deck deck : detailedOuicheList.getDecks()) {
                    writeDeck(writer, deck, STANDALONE_DECK_HEADER_SUFFIX);
                }
                writer.write(AVAILABLE_SECTION_MARKER);
                writer.newLine();
                List<CardElement> unusedCards = OuicheList.getUnusedCards();
                if (unusedCards != null) {
                    for (CardElement card : unusedCards) {
                        writeCardLine(writer, card);
                    }
                }
            }
            Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    /**
     * Saves the compact OuicheList to a file: the cards that are needed and nothing more, to know what to buy.
     * It is separate from the detailed file written by {@link #ouicheListSave}, whose purpose is to avoid a
     * recomputation.
     *
     * <p>The first line is {@code #OuicheList compact format 3}, then the section {@code #Missing} (one line per
     * distinct card still to get) and the section {@code #Upgrade} (one line per distinct card owned but below
     * the requirement). A card needed more than once is prefixed by its number of copies, {@code 3x}; the prefix
     * cannot be confused with the artwork {@code ,*N}, which stays after the code. The line itself is written by
     * {@link CardElement#toShoppingLine()}. The lists are derived from the detailed
     * OuicheList at the time of the save, not read from the compact lists in memory: the OuicheList tab computes
     * only the detailed list, so those may be empty. The file is written next to its target and then moved over
     * it. The in-memory lists are not changed.</p>
     *
     * @param filePath the path of the file to write
     * @throws IOException           if the file cannot be written
     * @throws IllegalStateException if there is no detailed OuicheList
     */
    public static void ouicheListCompactSave(String filePath) throws IOException {
        ouicheListCompactSave(filePath, Model.Database.YgoprodeckVersions.cardDataDate());
    }

    /**
     * Same as {@link #ouicheListCompactSave(String)} with the card data date given: when it is not {@code null} the line
     * {@code #card data <date>} (the ygoprodeck {@code last_update} of the card file in use) follows the format line, so
     * the phone can warn when its artwork numbers may differ. Readers ignore unknown {@code #} lines.
     */
    static void ouicheListCompactSave(String filePath, String cardDataDate) throws IOException {
        if (OuicheList.getDetailedOuicheList() == null) {
            throw new IllegalStateException("The OuicheList must be generated or loaded before it is saved.");
        }
        LinkedHashMap<String, CardElement> missingMap = new LinkedHashMap<>();
        LinkedHashMap<String, Integer> missingCounts = new LinkedHashMap<>();
        LinkedHashMap<String, CardElement> upgradeMap = new LinkedHashMap<>();
        LinkedHashMap<String, Integer> upgradeCounts = new LinkedHashMap<>();
        OuicheList.buildCompactMapForStatus(OwnershipStatus.MISSING, missingMap, missingCounts);
        OuicheList.buildCompactMapForStatus(OwnershipStatus.OWNED_SUBSTANDARD, upgradeMap, upgradeCounts);
        Path target = Paths.get(filePath);
        Path temporary = target.resolveSibling(target.getFileName() + ".tmp");
        try {
            try (BufferedWriter writer = Files.newBufferedWriter(temporary, StandardCharsets.UTF_8)) {
                writer.write(COMPACT_FORMAT_MARKER);
                writer.newLine();
                if (cardDataDate != null) {
                    writer.write(CARD_DATA_PREFIX + cardDataDate);
                    writer.newLine();
                }
                writer.write(MISSING_SECTION_MARKER);
                writer.newLine();
                writeCompactSection(writer, missingMap, missingCounts);
                writer.write(UPGRADE_SECTION_MARKER);
                writer.newLine();
                writeCompactSection(writer, upgradeMap, upgradeCounts);
            }
            Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    // ── Derived lists ─────────────────────────────────────────────────────────

    /**
     * Builds the list of third-party cards that the user still needs, by
     * computing the intersection of the third-party available list with the
     * compact OuicheList (first by print code, then by Konami ID).
     *
     * <p>The result is stored in {@link OuicheList#getThirdPartyCardsINeedList()}.
     */
    public static void generateThirdPartyCardsINeedList() {
        List<CardElement> flatOuicheList = OuicheList.getMaOuicheListAsFlatList();
        List<List<CardElement>> byPrintCode =
                ListDifIntersectPrintcode(OuicheList.getThirdPartyList(), flatOuicheList);

        List<CardElement> thirdPartyRemainder = byPrintCode.get(0);
        List<CardElement> ouicheListRemainder = byPrintCode.get(1);
        List<CardElement> needed = new ArrayList<>(byPrintCode.get(2));

        List<List<CardElement>> byKonamiId =
                ListDifIntersectKonamiId(thirdPartyRemainder, ouicheListRemainder);
        needed.addAll(byKonamiId.get(2));

        OuicheList.setThirdPartyCardsINeedList(needed);
    }

    // ── Save ──────────────────────────────────────────────────────────────────

    private static void writeCompactSection(BufferedWriter writer, Map<String, CardElement> cards,
                                            Map<String, Integer> counts) throws IOException {
        if (cards == null) {
            return;
        }
        for (Map.Entry<String, CardElement> entry : cards.entrySet()) {
            String line = entry.getValue().toShoppingLine();
            if (line.isEmpty()) {
                logger.warn("ouicheListCompactSave: card has no code at all - not written");
                continue;
            }
            int copies = counts != null ? counts.getOrDefault(entry.getKey(), 1) : 1;
            if (copies > 1) {
                writer.write(copies + "x");
            }
            writer.write(line);
            writer.newLine();
        }
    }

    private static void writeCollection(BufferedWriter writer, ThemeCollection collection) throws IOException {
        writer.write("===" + collection.getName() + COLLECTION_HEADER_SUFFIX);
        writer.newLine();
        if (collection.isGlobal()) {
            writer.write(ThemeCollection.GLOBAL_MARKER);
            writer.newLine();
        }
        boolean firstGroup = true;
        for (List<Deck> group : collection.getLinkedDecks()) {
            if (!firstGroup) {
                writer.write(LINKED_GROUP_SEPARATOR);
                writer.newLine();
            }
            firstGroup = false;
            for (Deck deck : group) {
                writeDeck(writer, deck, LINKED_DECK_HEADER_SUFFIX);
            }
        }
        if (!collection.getCardsList().isEmpty()) {
            writer.write(OWN_CARDS_MARKER);
            writer.newLine();
            for (CardElement card : collection.getCardsList()) {
                writeCardLine(writer, card);
            }
        }
    }

    private static void writeDeck(BufferedWriter writer, Deck deck, String headerSuffix) throws IOException {
        writer.write("---" + deck.getName() + headerSuffix);
        writer.newLine();
        writeDeckSection(writer, MAIN_SECTION_MARKER, deck.getMainDeck());
        writeDeckSection(writer, EXTRA_SECTION_MARKER, deck.getExtraDeck());
        writeDeckSection(writer, SIDE_SECTION_MARKER, deck.getSideDeck());
    }

    private static void writeDeckSection(BufferedWriter writer, String marker, List<CardElement> cards)
            throws IOException {
        if (cards.isEmpty()) {
            return;
        }
        writer.write(marker);
        writer.newLine();
        for (CardElement card : cards) {
            writeCardLine(writer, card);
        }
    }

    /**
     * Writes one card line of OuicheListDetailed.txt. A card that has no code at all would be an empty
     * line, which the readers would take for a card without code, so it is skipped with a
     * warning instead.
     */
    private static void writeCardLine(BufferedWriter writer, CardElement card) throws IOException {
        String line = card.toOuicheListLine();
        if (line.isEmpty()) {
            logger.warn("ouicheListSave: card has no code at all - not written");
            return;
        }
        writer.write(line);
        writer.newLine();
    }

    /**
     * The part of a deck that the following card lines belong to.
     */
    private enum DeckSection {
        MAIN,
        EXTRA,
        SIDE
    }

    /**
     * What a saved file holds: the detailed list, the "Available cards" (owned copies that no slot uses) and
     * whether the {@code #Available} section was present at all.
     */
    private record ParsedOuicheList(DecksAndCollectionsList detailedList, List<CardElement> unusedCards,
                                    boolean hasUnusedSection) {
    }

    /**
     * Saves the unused-cards list to a file.
     *
     * <p>The file is created if it does not exist and overwritten if it does.
     *
     * @param filePath the path of the file to write
     * @throws IOException if the file cannot be created or written
     */
    public static void unusedCardsSave(String filePath) throws IOException {
        File file = new File(filePath);
        if (!file.exists()) {
            boolean created = file.createNewFile();
            if (!created) {
                throw new IOException("File was not created: " + filePath);
            }
        }

        try (BufferedWriter writer = new BufferedWriter(
                new OutputStreamWriter(new FileOutputStream(filePath), StandardCharsets.UTF_8))) {
            for (CardElement card : OuicheList.getUnusedCards()) {
                writer.write(card.toString());
                writer.newLine();
            }
        }
    }

    /**
     * Saves the third-party cards-I-need list to a file.
     *
     * <p>The target directory is created if it does not exist.
     * The file is created if it does not exist and overwritten if it does.
     *
     * @param directoryPath the directory to write into (with or without trailing separator)
     * @param fileName      the name of the file to write
     * @throws IOException if the file cannot be created or written
     */
    public static void thirdPartyCardsINeedListSave(String directoryPath, String fileName)
            throws IOException {
        Files.createDirectories(Paths.get(directoryPath));
        String fullPath = directoryPath + fileName;
        File file = new File(fullPath);
        if (!file.exists()) {
            boolean created = file.createNewFile();
            if (!created) {
                throw new IOException("File was not created: " + fullPath);
            }
        }

        try (BufferedWriter writer = new BufferedWriter(
                new OutputStreamWriter(new FileOutputStream(fullPath), StandardCharsets.UTF_8))) {
            for (CardElement card : OuicheList.getThirdPartyCardsINeedList()) {
                writer.write(card.toString());
                writer.newLine();
            }
        }
    }
}