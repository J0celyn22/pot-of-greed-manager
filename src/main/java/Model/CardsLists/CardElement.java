package Model.CardsLists;

import Model.Database.PrintCodeToKonamiId;

import java.util.ArrayList;
import java.util.List;

public class CardElement {
    Card card;
    Boolean specificArtwork;
    int artwork;
    Boolean dontRemove;
    Boolean isInDeck;

    private String rawCode;

    /**
     * Computed/transient ownership status set during OuicheList generation.
     * <ul>
     *   <li>{@link OwnershipStatus#MISSING} — no owned copy fills this slot.</li>
     *   <li>{@link OwnershipStatus#OWNED_SUBSTANDARD} — an owned copy exists but
     *       does not meet the condition or rarity requirement of this slot.</li>
     *   <li>{@link OwnershipStatus#OWNED} — an owned copy fully satisfies this slot.</li>
     * </ul>
     * Never persisted to file.
     */
    private OwnershipStatus ownershipStatus;

    /**
     * Computed/transient: the owned copy matched to this wanted slot while its status is
     * {@link OwnershipStatus#OWNED_SUBSTANDARD}. Its condition and rarity are the ones the
     * user owns, whereas this slot's own condition and rarity stay the wanted ones.
     * Never persisted to file and never copied by the copy constructor.
     */
    private CardElement matchedOwnedCopy;

    // ── New per-copy fields (collection / owned-cards context only) ─────────

    /**
     * Physical condition of this specific copy (Mint, Near Mint, …).
     * {@code null} means the user has not set a condition yet.
     */
    private CardCondition condition;

    /**
     * Rarity of this specific copy (Common, Super Rare, Starlight Rare, …).
     * {@code null} means the user has not set a rarity yet.
     * The user may choose any {@link CardRarity}, even one not present in
     * {@link Card#getAvailableRarities()} — that list is only a suggestion
     * source.
     */
    private CardRarity rarity;

    /**
     * Free-form tags attached to this specific copy by the user
     * (e.g. "trade", "signed", "misprint").
     * Never {@code null}; may be empty.
     */
    private List<String> customTags;

    public CardElement(Card card, Boolean specificArtwork, Boolean isOwned, Boolean dontRemove, Boolean isInDeck) {
        this.card = card;
        this.specificArtwork = specificArtwork;
        this.ownershipStatus = Boolean.TRUE.equals(isOwned)
                ? OwnershipStatus.OWNED
                : OwnershipStatus.MISSING;
        this.dontRemove = dontRemove;
        this.isInDeck = isInDeck;
        this.condition = null;
        this.rarity = null;
        this.customTags = new ArrayList<>();
    }

    public CardElement(Card card) {
        this(card, hasNonDefaultArtwork(card), false, false, false);
        if (Boolean.TRUE.equals(this.specificArtwork)) {
            this.artwork = parseArtNumber(card);
        }
    }

    /**
     * Returns {@code true} when {@code card} carries an artwork number other than the
     * default/primary artwork ({@code "1"}), so a plain {@link #CardElement(Card)} built
     * directly from it correctly requests that specific artwork rather than "any artwork
     * of this KonamiId".
     *
     * <p>Without this, a card picked from an alternate-artwork listing and dropped/added
     * as a new wanted slot would silently accept an owned copy of a <em>different</em>
     * artwork as satisfying it — the artwork-matching logic elsewhere (e.g.
     * {@code toString()}'s {@code "*"} marker, consumed by
     * {@code OuicheListUpdater#findUnusedMatch}) only enforces artwork exactness when
     * {@link #specificArtwork} is already {@code true}.
     */
    private static boolean hasNonDefaultArtwork(Card card) {
        return parseArtNumber(card) > 1;
    }

    /**
     * Parses {@link Card#getArtNumber()} to an {@code int}, returning {@code 0} (the
     * "unset/unknown" convention used throughout this class) if {@code card} is
     * {@code null}, its artNumber is {@code null}, or it isn't a plain integer.
     */
    private static int parseArtNumber(Card card) {
        if (card == null || card.getArtNumber() == null) {
            return 0;
        }
        try {
            return Integer.parseInt(card.getArtNumber().trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    public CardElement(Card card, String string) {
        setValues(string);
        this.card = card;
    }

    /**
     * Copy constructor. Creates a new {@code CardElement} from {@code source},
     * sharing the same {@link Card} reference and copying all artwork flags,
     * the {@code dontRemove} / {@code isInDeck} flags, the raw code, and the
     * quality requirements ({@code condition}, {@code rarity}, {@code customTags}).
     * <p>
     * {@code isOwned} and {@code isOwnedSubstandard} are always reset to
     * {@code false}: copied wanted-card slots must start unmatched so that the
     * OuicheList generation can mark them fresh.
     * </p>
     */
    public CardElement(CardElement source) {
        this.card = source.card;
        this.specificArtwork = source.specificArtwork;
        this.artwork = source.artwork;
        this.rawCode = source.rawCode;
        this.ownershipStatus = OwnershipStatus.MISSING;
        this.dontRemove = source.dontRemove;
        this.isInDeck = source.isInDeck;
        this.condition = source.condition;
        this.rarity = source.rarity;
        this.customTags = source.customTags != null
                ? new ArrayList<>(source.customTags) : new ArrayList<>();
    }

    public CardElement(String string) throws Exception {
        // ── Step 1 : extract the new pipe-delimited fields (condition|rarity|tags)
        // Format: <existing>,<flags>|<conditionCode>|<rarityCode>|<tag1>;<tag2>...
        // The pipe section is entirely optional – old files without it are
        // parsed identically to before.
        this.customTags = new ArrayList<>();
        String[] pipeParts = string.split("\\|", -1);
        string = pipeParts[0];   // restore original string without new fields

        if (pipeParts.length > 1 && !pipeParts[1].isEmpty()) {
            this.condition = CardCondition.fromCode(pipeParts[1]);
        }
        if (pipeParts.length > 2 && !pipeParts[2].isEmpty()) {
            this.rarity = CardRarity.fromCode(pipeParts[2]);
        }
        if (pipeParts.length > 3 && !pipeParts[3].isEmpty()) {
            for (String tag : pipeParts[3].split(";")) {
                String t = tag.trim();
                if (!t.isEmpty()) this.customTags.add(t);
            }
        }
        String ownedConditionCode = pipeParts.length > 4 ? pipeParts[4] : "";
        String ownedRarityCode = pipeParts.length > 5 ? pipeParts[5] : "";

        // ── Step 2 : original parsing logic (unchanged) ────────────────────
        if (string.contains(",")) {
            String[] parts = string.split(",", 2);
            String part1 = parts[0];
            String part2 = parts[1];
            this.rawCode = part1;   // ← preserve original ID
            if (part2.contains("O")) {
                this.ownershipStatus = OwnershipStatus.OWNED;
                part2 = part2.replace("O", "");
            } else if (part2.contains("S")) {
                this.ownershipStatus = OwnershipStatus.OWNED_SUBSTANDARD;
                part2 = part2.replace("S", "");
            } else {
                this.ownershipStatus = OwnershipStatus.MISSING;
            }
            if (part2.contains("D")) {
                this.isInDeck = true;
                part2 = part2.replace("D", "");
            } else {
                this.isInDeck = false;
            }
            if (part2.contains("+")) {
                this.dontRemove = true;
                part2 = part2.replace("+", "");
            } else {
                this.dontRemove = false;
            }
            if (part2.contains("*")) {
                this.specificArtwork = true;
                part2 = part2.replace("*", "");
                this.artwork = Integer.parseInt(part2.trim());
                this.card = new Card(part1, part2.trim());
            } else {
                this.specificArtwork = false;
                this.artwork = 0;
                this.card = new Card(part1);
            }
        } else {
            this.rawCode = string;  // ← preserve original ID
            this.ownershipStatus = OwnershipStatus.MISSING;
            this.isInDeck = false;
            this.dontRemove = false;
            this.specificArtwork = false;
            this.artwork = 0;
            this.card = new Card(string);
        }
        rememberOwnedCopyOfSubstandardSlot(ownedConditionCode, ownedRarityCode);
    }

    /**
     * A substandard slot read from a saved OuicheList remembers the condition and rarity of the owned
     * copy that was matched to it, when the file gives them.
     */
    private void rememberOwnedCopyOfSubstandardSlot(String ownedConditionCode, String ownedRarityCode) {
        if (this.ownershipStatus != OwnershipStatus.OWNED_SUBSTANDARD
                || (ownedConditionCode.isEmpty() && ownedRarityCode.isEmpty())) {
            return;
        }
        CardElement ownedCopy = new CardElement(this.card, this.specificArtwork, true, false, false);
        if (!ownedConditionCode.isEmpty()) {
            ownedCopy.setCondition(CardCondition.fromCode(ownedConditionCode));
        }
        if (!ownedRarityCode.isEmpty()) {
            ownedCopy.setRarity(CardRarity.fromCode(ownedRarityCode));
        }
        this.matchedOwnedCopy = ownedCopy;
    }

    /**
     * Gets the card associated with this element.
     *
     * @return the associated card
     */
    public Card getCard() {
        return card;
    }

    /**
     * @return {@code true} when the card is known only by a print code that names several cards ({@code [S4-131]})
     */
    public boolean isAwaitingCardChoice() {
        return card != null && card.getPassCode() == null
                && !PrintCodeToKonamiId.candidatesOf(card.getPrintCode()).isEmpty();
    }

    /**
     * Sets the card associated with this element.
     *
     * @param card the associated card
     */
    public void setCard(Card card) {
        this.card = card;
    }

    /**
     * Checks if this element is associated with a specific artwork number.
     * <p>
     * If this element was created with a specific artwork number, this method
     * returns true. Otherwise, this method returns false.
     * </p>
     *
     * @return true if this element is associated with a specific artwork number, false otherwise
     */
    public Boolean getSpecificArtwork() {
        return specificArtwork;
    }

    /**
     * Sets whether this card element is associated with a specific artwork.
     *
     * @param specificArtwork a Boolean indicating if this element should be linked to a specific artwork
     */
    public void setSpecificArtwork(Boolean specificArtwork) {
        this.specificArtwork = specificArtwork;
    }

    /**
     * Returns the ownership status of this card element slot.
     *
     * @return the {@link OwnershipStatus}; never {@code null}
     */
    public OwnershipStatus getOwnershipStatus() {
        return ownershipStatus != null ? ownershipStatus : OwnershipStatus.MISSING;
    }

    /**
     * Sets the ownership status of this card element slot.
     *
     * @param ownershipStatus the new {@link OwnershipStatus}; must not be {@code null}
     */
    public void setOwnershipStatus(OwnershipStatus ownershipStatus) {
        this.ownershipStatus = ownershipStatus != null ? ownershipStatus : OwnershipStatus.MISSING;
        if (this.ownershipStatus != OwnershipStatus.OWNED_SUBSTANDARD) {
            this.matchedOwnedCopy = null;
        }
    }

    /**
     * Returns the owned copy that was matched to this wanted slot when its status became
     * {@link OwnershipStatus#OWNED_SUBSTANDARD}, so that the condition and rarity of the
     * copy the user actually owns are still available next to the condition and rarity
     * this slot wants.
     *
     * @return the matched owned copy, or {@code null} when the slot is not substandard or
     * the copy is unknown
     */
    public CardElement getMatchedOwnedCopy() {
        return matchedOwnedCopy;
    }

    /**
     * Remembers the owned copy matched to this slot. Call it after
     * {@link #setOwnershipStatus(OwnershipStatus)} with
     * {@link OwnershipStatus#OWNED_SUBSTANDARD}; any other status clears it.
     *
     * @param matchedOwnedCopy the owned copy, or {@code null} to forget it
     */
    public void setMatchedOwnedCopy(CardElement matchedOwnedCopy) {
        this.matchedOwnedCopy = matchedOwnedCopy;
    }

    /**
     * Returns {@code true} when this slot is fully satisfied by an owned copy.
     *
     * @return {@code true} if {@link #getOwnershipStatus()} is {@link OwnershipStatus#OWNED}
     * @deprecated Use {@link #getOwnershipStatus()} instead.
     */
    @Deprecated
    public Boolean getOwned() {
        return ownershipStatus == OwnershipStatus.OWNED;
    }

    /**
     * Retrieves the status of whether this card element should not be removed.
     * It is used in a ThemeCollection to mark elements that should not be removed
     * even if they are present in a Deck from the ThemeCollection.
     *
     * @return true if this element is marked not to be removed, false otherwise
     */
    public Boolean getDontRemove() {
        return dontRemove;
    }

    /**
     * Sets whether this card element should not be removed from a ThemeCollection.
     * <p>
     * This flag is used in a ThemeCollection to mark elements that should not be removed
     * even if they are present in a Deck from the ThemeCollection.
     * </p>
     *
     * @param dontRemove a Boolean indicating if this element should be marked not to be removed.
     */
    public void setDontRemove(Boolean dontRemove) {
        this.dontRemove = dontRemove;
    }

    /**
     * Gets the artwork number of this card element.
     * <p>
     * If this element was created with a specific artwork number, this method
     * returns the artwork number. Otherwise, this method returns 0.
     * </p>
     *
     * @return the artwork number associated with this card element
     */
    public int getArtwork() {
        return artwork;
    }

    /**
     * Sets the artwork number associated with this card element.
     * <p>
     * If artwork is greater than 0, this element is associated with a specific artwork number.
     * Otherwise, this element is not associated with a specific artwork number.
     * </p>
     *
     * @param artwork the artwork number to associate with this card element
     */
    public void setArtwork(int artwork) {
        this.artwork = artwork;
    }

    /**
     * Checks if this element is in a deck.
     * <p>
     * If this element was created with the flag 'D' in the string, this method
     * returns true. Otherwise, this method returns false.
     * </p>
     *
     * @return true if this element is in a deck, false otherwise
     */
    public Boolean getIsInDeck() {
        return isInDeck;
    }

    /**
     * Sets the flag indicating whether this element is in a deck.
     * <p>
     * If inDeck is true, this element is in a deck. Otherwise, this element is
     * not in a deck.
     * </p>
     *
     * @param inDeck true if this element is in a deck, false otherwise
     */
    public void setIsInDeck(Boolean inDeck) {
        isInDeck = inDeck;
    }

    /**
     * Sets the values of the card element based on a given string.
     * <p>
     * The string should be in the format of "O" or "D" or "+" or "*integer"
     * where "O" stands for owned, "D" stands for in a deck, "+" stands for do not remove,
     * and "*integer" stands for specific artwork.
     * </p>
     *
     * @param string the string containing the values to set
     */
    public void setValues(String string) {
        if (string.contains("O")) {
            this.ownershipStatus = OwnershipStatus.OWNED;
            string = string.replace("O", "");
        } else {
            this.ownershipStatus = OwnershipStatus.MISSING;
        }

        if (string.contains("D")) {
            this.isInDeck = true;
            string = string.replace("D", "");
        } else {
            this.isInDeck = false;
        }

        if (string.contains("+")) {
            this.dontRemove = true;
            string = string.replace("+", "");
        } else {
            this.dontRemove = false;
        }

        //TODO retirer "*" et utiliser "," ?
        if (string.contains("*")) {
            this.specificArtwork = true;
            string = string.replace("*", "");
            String[] splitString = string.split(",");
            this.artwork = Integer.parseInt(splitString[1]);
        } else {
            this.specificArtwork = false;
            this.artwork = 0;
        }
    }

    /**
     * Returns the physical condition of this copy, or {@code null} if not set.
     *
     * @return the {@link CardCondition}, or {@code null}
     */
    public CardCondition getCondition() {
        return condition;
    }

    /**
     * Returns the effective condition, defaulting to {@link CardCondition#GOOD}
     * when none has been explicitly set.  Used by quality-matching logic so that
     * ungraded owned copies and slots without an explicit requirement both
     * default to the GOOD baseline.
     */
    public CardCondition getEffectiveCondition() {
        return condition != null ? condition : CardCondition.GOOD;
    }

    /**
     * Sets the physical condition of this copy.
     *
     * @param condition the {@link CardCondition} to set, or {@code null} to clear
     */
    public void setCondition(CardCondition condition) {
        this.condition = condition;
    }

    /**
     * Returns the rarity of this copy, or {@code null} if not set.
     * <p>
     * The rarity may differ from the rarities listed in
     * {@link Card#getAvailableRarities()} — that list is only a suggestion source.
     * </p>
     *
     * @return the {@link CardRarity}, or {@code null}
     */
    public CardRarity getRarity() {
        return rarity;
    }

    /**
     * Sets the rarity of this copy.
     *
     * @param rarity the {@link CardRarity} to set, or {@code null} to clear
     */
    public void setRarity(CardRarity rarity) {
        this.rarity = rarity;
    }

    /**
     * Returns the mutable list of custom tags attached to this copy by the user
     * (e.g. {@code "trade"}, {@code "signed"}, {@code "misprint"}).
     * Never {@code null}; may be empty.
     *
     * @return the list of custom tags
     */
    public List<String> getCustomTags() {
        return customTags;
    }

    /**
     * Replaces the list of custom tags.
     *
     * @param customTags the new tag list; passing {@code null} is treated as an
     *                   empty list
     */
    public void setCustomTags(List<String> customTags) {
        this.customTags = customTags != null ? customTags : new ArrayList<>();
    }

    /**
     * Adds a single custom tag if it is not already present.
     *
     * @param tag the tag to add; ignored if {@code null} or blank
     */
    public void addCustomTag(String tag) {
        if (tag != null && !tag.isBlank() && !customTags.contains(tag)) {
            customTags.add(tag);
        }
    }

    /**
     * Removes a single custom tag (no-op if absent).
     *
     * @param tag the tag to remove
     */
    public void removeCustomTag(String tag) {
        customTags.remove(tag);
    }

    // ── End of new fields ───────────────────────────────────────────────────

    public String getRawCode() {
        return rawCode;
    }

    public void setRawCode(String rawCode) {
        this.rawCode = rawCode;
    }

    /**
     * Returns the code the element was created from when its {@link Card} carries neither a
     * passcode nor a print code, so that a card the database does not know is still written
     * with its original code; an empty string when there is no raw code either.
     */
    private String rawCodeOrEmpty() {
        if (rawCode == null) {
            return "";
        }
        return rawCode;
    }

    /**
     * Tells whether the line needs the {@code ,<flags>} section: a specific artwork, an owned
     * copy, a copy in a deck or a "don't remove" mark. Every flag must trigger the comma,
     * otherwise the flag letters are glued to the code and corrupt it on reload.
     */
    private boolean hasFlagSection() {
        return specificArtwork || ownershipStatus == OwnershipStatus.OWNED || isInDeck || dontRemove;
    }

    /**
     * Converts this card element to a string.
     * <p>
     * The string representation of this card element is in the format of
     * "passcode,artwork,O,D,+" where "passcode" is the passcode of the card,
     * "artwork" is the artwork number of the card, "O" stands for owned,
     * "D" stands for in a deck, and "+" stands for do not remove.
     * </p>
     * @return a string representation of this card element
     */
    public String toString() {
        String returnValue;

        returnValue = this.getCard().getPassCode();
        if (returnValue == null) {
            returnValue = this.getCard().getPrintCode();
        }
        if (returnValue == null) {
            returnValue = rawCodeOrEmpty();
        }
        if (hasFlagSection()) {
            returnValue += ",";
        }
        if (specificArtwork) {
            returnValue += "*";
            returnValue += this.getCard().getArtNumber();
        }
        if (ownershipStatus == OwnershipStatus.OWNED) {
            returnValue += "O";
        }
        if (isInDeck) {
            returnValue += "D";
        }
        if (dontRemove) {
            returnValue += "+";
        }

        return returnValue;
    }

    /**
     * Serialises this element for the OwnedCardsCollection file.
     * Priority: printCode (edition-specific) > passCode (generic) > rawCode (non-DB fallback)
     * <p>
     * Format (all parts after the first are optional and backward-compatible):
     * <pre>
     *   &lt;id&gt;[,&lt;flags&gt;][|&lt;conditionCode&gt;|&lt;rarityCode&gt;|&lt;tag1&gt;;&lt;tag2&gt;…]
     * </pre>
     * Examples:
     * <pre>
     *   12345678                          – basic card, no extras
     *   12345678,OD                       – owned, in deck
     *   12345678,O|NM|SR|trade;signed     – owned, Near Mint, Super Rare, two tags
     *   12345678,O|NM||trade             – owned, Near Mint, no rarity, one tag
     * </pre>
     * The pipe section is written only when at least one new field is set,
     * ensuring round-trip compatibility with older file parsers that do not
     * know about these fields (they will stop at the first {@code |}).
     * </p>
     */
    public String toCollectionString() {
        String id = null;
        if (this.card != null) {
            id = this.card.getPrintCode();
        }
        if (id == null && this.card != null) {
            id = this.card.getPassCode();
        }
        if (id == null) {
            id = rawCodeOrEmpty();
        }
        if (this.card != null && this.card.getPassCode() != null
                && !PrintCodeToKonamiId.candidatesOf(this.card.getPrintCode()).isEmpty()) {
            id += CardFactory.PRINT_CODE_PASS_CODE_SEPARATOR + this.card.getPassCode();
        }

        if (hasFlagSection()) {
            id += ",";
        }
        if (specificArtwork) {
            id += "*";
            id += this.card.getArtNumber();
        }
        if (ownershipStatus == OwnershipStatus.OWNED) {
            id += "O";
        }
        if (isInDeck) {
            id += "D";
        }
        if (dontRemove) {
            id += "+";
        }

        // ── Append new fields ──────────────────────────────────────────────
        boolean hasCondition = condition != null;
        boolean hasRarity = rarity != null;
        boolean hasTags = customTags != null && !customTags.isEmpty();

        if (hasCondition || hasRarity || hasTags) {
            id += "|";
            id += hasCondition ? condition.getCode() : "";
            id += "|";
            id += hasRarity ? rarity.getCode() : "";
            if (hasTags) {
                id += "|" + String.join(";", customTags);
            }
        }

        return id;
    }

    /**
     * Serialises this element for the saved detailed OuicheList (format 2):
     * {@code <code>[,<flags>][|<wanted condition>|<wanted rarity>|<tags>[|<owned condition>|<owned rarity>]]}.
     * The flags are {@code *N} (artwork), {@code O} (owned) or {@code S} (owned but substandard), {@code D}
     * (in a deck) and {@code +} (do not remove). The last two fields are the condition and rarity of the owned
     * copy matched to a substandard slot. Trailing empty fields are not written.
     *
     * @return the line, or an empty string when the card has no code at all
     */
    public String toOuicheListLine() {
        String id = this.card != null ? this.card.getPassCode() : null;
        if (id == null && this.card != null) {
            id = this.card.getPrintCode();
        }
        if (id == null) {
            id = rawCodeOrEmpty();
        }
        if (id.isEmpty()) {
            return "";
        }
        StringBuilder flags = new StringBuilder();
        if (specificArtwork) {
            flags.append("*").append(this.card.getArtNumber());
        }
        if (ownershipStatus == OwnershipStatus.OWNED) {
            flags.append("O");
        } else if (ownershipStatus == OwnershipStatus.OWNED_SUBSTANDARD) {
            flags.append("S");
        }
        if (isInDeck) {
            flags.append("D");
        }
        if (dontRemove) {
            flags.append("+");
        }
        StringBuilder line = new StringBuilder(id);
        if (flags.length() > 0) {
            line.append(",").append(flags);
        }
        List<String> fields = new ArrayList<>();
        fields.add(condition != null ? condition.getCode() : "");
        fields.add(rarity != null ? rarity.getCode() : "");
        fields.add(customTags != null ? String.join(";", customTags) : "");
        CardElement ownedCopy = ownershipStatus == OwnershipStatus.OWNED_SUBSTANDARD ? matchedOwnedCopy : null;
        fields.add(ownedCopy != null && ownedCopy.condition != null ? ownedCopy.condition.getCode() : "");
        fields.add(ownedCopy != null && ownedCopy.rarity != null ? ownedCopy.rarity.getCode() : "");
        int last = fields.size() - 1;
        while (last >= 0 && fields.get(last).isEmpty()) {
            last--;
        }
        for (int i = 0; i <= last; i++) {
            line.append("|").append(fields.get(i));
        }
        return line.toString();
    }

    /**
     * Serialises this element for the saved compact OuicheList, which says which cards are needed and nothing
     * more: {@code <code>[,*N][|<wanted condition>|<wanted rarity>|<print code>]} ({@code ouichelist.md}, "Saved
     * files: grammar", {@code [S4-91]}). The print code, the edition, is written as the fourth field only when the
     * card carries one and it is not already the code (a card known by its print code only); empty fields before
     * a present one are written empty and trailing empty fields are not written. Ownership, deck and "do not
     * remove" flags, tags and the owned copy are not written.
     *
     * @return the line, or an empty string when the card has no code at all
     */
    public String toShoppingLine() {
        String id = this.card != null ? this.card.getPassCode() : null;
        if (id == null && this.card != null) {
            id = this.card.getPrintCode();
        }
        if (id == null) {
            id = rawCodeOrEmpty();
        }
        if (id.isEmpty()) {
            return "";
        }
        StringBuilder line = new StringBuilder(id);
        if (specificArtwork) {
            line.append(",*").append(this.card.getArtNumber());
        }
        String printCode = this.card != null ? this.card.getPrintCode() : null;
        boolean writesEdition = printCode != null && !printCode.trim().isEmpty() && !printCode.trim().equals(id);
        List<String> fields = new ArrayList<>();
        fields.add(condition != null ? condition.getCode() : "");
        fields.add(rarity != null ? rarity.getCode() : "");
        fields.add(writesEdition ? printCode.trim() : "");
        int last = fields.size() - 1;
        while (last >= 0 && fields.get(last).isEmpty()) {
            last--;
        }
        for (int i = 0; i <= last; i++) {
            line.append("|").append(fields.get(i));
        }
        return line.toString();
    }

    public String getPrice() {
        return this.getCard().getPrice();
    }

    /**
     * Save format for ThemeCollections: passCode first (printCode as fallback),
     * with artwork marker if a non-default artwork is identified, then the "don't remove"
     * mark: {@code code[,*N][+]} followed by the optional {@code |condition|rarity|tags} part.
     * <p>
     * Two sources for artwork:
     * - CardElement.artwork (set when the card was imported from a .ytc file)
     * - card.getArtNumber()  (set when the card was picked in AllExistingCardsPane)
     */
    public String toThemeCollectionString() {
        // ThemeCollection format: passCode first, printCode as fallback
        String id = this.getCard().getPassCode();
        if (id == null) {
            id = this.getCard().getPrintCode();
        }
        if (id == null) {
            id = rawCodeOrEmpty();
        }

        // Flag section: ",*N" for a specific artwork, then "+" for "don't remove"
        String artworkMarker = "";
        if (this.specificArtwork && this.artwork > 0) {
            artworkMarker = "*" + this.artwork;
        } else {
            String cardArtNumber = this.getCard().getArtNumber();
            if (cardArtNumber != null && !cardArtNumber.isEmpty()) {
                try {
                    int artNum = Integer.parseInt(cardArtNumber);
                    if (artNum > 1) {
                        artworkMarker = "*" + artNum;
                    }
                } catch (NumberFormatException ignored) {
                }
            }
        }
        String dontRemoveMarker = Boolean.TRUE.equals(this.dontRemove) ? "+" : "";
        if (!artworkMarker.isEmpty() || !dontRemoveMarker.isEmpty()) {
            id = id + "," + artworkMarker + dontRemoveMarker;
        }

        // Append quality / tag fields — same pipe format as toCollectionString().
        // Only written when at least one field is set (backward-compatible).
        boolean hasCondition = condition != null;
        boolean hasRarity = rarity != null;
        boolean hasTags = customTags != null && !customTags.isEmpty();

        if (hasCondition || hasRarity || hasTags) {
            id += "|";
            id += hasCondition ? condition.getCode() : "";
            id += "|";
            id += hasRarity ? rarity.getCode() : "";
            if (hasTags) {
                id += "|" + String.join(";", customTags);
            }
        }

        return id;
    }
}