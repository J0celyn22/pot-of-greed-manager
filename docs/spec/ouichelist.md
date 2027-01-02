# Pot of Greed Manager — OuicheList

**Status: DRAFT.** Inventory of the tab (header, computation, display, persistence,
sync, interactions), extracted from code. Everything is `[CONFIRM]` (deduced from
code) unless marked confirmed by you. The navigation menu, main pane tree, right pane,
card cell, shortcuts and filter are shared and live in `shared-layout.md`.

## Role

The OuicheList lists **all cards wanted by Decks and Collections** (confirmed). The
ones you already own can be hidden ("Hide owned cards"). It is **computed**, not
edited data: a deep copy of Decks and Collections whose slots carry a status.

## Statuses (per wanted slot)

| Status            | Meaning                                                                                                                                                                                                                                  |
|-------------------|------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| MISSING           | no owned copy available for this slot                                                                                                                                                                                                    |
| OWNED_SUBSTANDARD | an owned copy was matched but is below the required condition or rarity; the slot keeps the WANTED condition and rarity and remembers the matched owned copy (`CardElement.getMatchedOwnedCopy()`, transient), in Global Collections too |
| OWNED             | an owned copy fully satisfies the slot                                                                                                                                                                                                   |

Statuses are never saved in the model files.

## Header controls (inventory from `SharedCollectionTab`, `OuicheListGenerationService`)

| Control                                     | Behavior today                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                            |
|---------------------------------------------|-----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Generate OuicheList – Decks and Collections | Loads My Collection and Decks if not loaded, **recomputes the full detailed list**, writes into `<app folder>/../Output/Lists/`: "Detailed OuicheList - List.html", "Detailed OuicheList - Mosaic.html", and the "Available Cards" pages; marks the tab dirty; plays the laugh sound. No view refresh was found in this path, so the tree may keep showing the old list until another refresh. `[CONFIRM]`                                                                                                                                                                                                                                                                                                                                                                                                |
| Save                                        | Writes `<output folder>OuicheList.txt` (UTF-8, all cards of the detailed list, owned ones included, in a file layout of `===Collection===`, `---Deck---`, `---Collection---`, `===Decks===` headers, written in **format 2** with the condition, rarity, substandard state, deck parts, linked-deck groups and Loose marker, `[S4-80]`, see point 4) and clears the dirty mark. If nothing is generated: only a log line, no message. Also Ctrl+S.                                                                                                                                                                                                                                                                                                                                                        |
| Generate OuicheList – Type of cards         | Builds the "compact" lists from the detailed list (recomputing it only if missing) and writes many HTML pages ("Available Cards", "OuicheList", a mosaic page, "MonsterList", "SpellList", "TrapList", about 25 monster-type lists, 14 monster-kind lists, 6 spell lists, 3 trap lists); marks the tab dirty; laugh sound.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                |
| Generate All Lists                          | In order: load My Collection, export its HTML, load Decks and Collections, export their HTML, generate the OuicheList, generate the Type-of-cards lists. Errors only logged.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                              |
| Compact / Detailed toggle                   | Label "Compact mode" at startup; switches between the **Detailed** tree view (default) and the **Compact** view (see below).                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                              |
| Mosaic / List toggle                        | Hidden at startup in Detailed mode; becomes visible after toggling to Compact and back (**confirmed bug:** the button must be visible from launch in Detailed mode). In Detailed mode, "List" offers the list rows, "Mosaic" offers the mosaic. In Compact mode it switches between the compact list (default) and the compact mosaic.                                                                                                                                                                                                                                                                                                                                                                                                                                                                    |
| Hide owned cards                            | Toggle, off at startup; label becomes "Show owned cards". See display.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                    |
| Show condition / rarity                     | Toggle, on by default (confirmed by you), shared flag.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                    |
| (Load)                                      | **There is no Load button on this tab.** Loading an `OuicheListDetailed.txt` is done from the **Friend's Collection** tab header ("OuicheList" field + Browse + Load). It keeps only the wanted cards (owned ones are skipped, a substandard slot is read as missing, section markers are not read as cards) and **replaces the same in-memory OuicheList** this tab displays. Nothing is loaded at startup.                                                                                                                                                                                                                                                                                                                                                                                              |

No dialogs: errors and results go to the log only.

## Computation (inventory from `OuicheListComputer`)

- **Wanted slots**, in this order: normal Collections (with their linked-deck groups), standalone Decks, then Global
  Collections.
- **Owned pool:** every owned copy, flattened across all Boxes and Categories (sub-boxes ignored). **The category a copy
  sits in is not considered**: a copy is available to any slot, whether or not it is already placed in a deck-named
  category.
- **Matching** is by **Konami ID** (card identity); a slot with a specific artwork (`*`) matches by artwork first. Print
  code and pass code are not used to match; print code is only part of the grouping key.
- **Two rounds:** round 1 requires the quality (status OWNED); round 2 fills remaining MISSING slots with any copy
  (status OWNED_SUBSTANDARD). In round 2 the wanted slot stays in place and remembers the owned copy taken from the
  pool; before the mobile export change, Global Collections replaced the slot by the owned copy in round 2 (wanted
  condition, rarity, artwork and print code lost), and non-Global slots forgot the owned copy (verified at commit
  `1771fb7`, now fixed and tested).
- **Quality check:** the owned condition must be as good as or better than the required one, where an **unset condition
  counts as Good on both sides**; if the slot has a rarity, the owned rarity must equal it. So an owned Played copy does
  **not** satisfy a slot with no stated condition (it becomes OWNED_SUBSTANDARD). This matches the principle you stated
  (unset = default Good); the code's own comment says otherwise (stale).
- **Within a group:** copies of the same card shared by several decks of the same linked group are counted once
  (maximum, not sum); "don't remove" (`+`) cards count on top.
- **Global Collections** (definition and rules in `decks-and-collections.md`, `[S4-82]`; called Loose Collections before
  12/12/2026) are filled last, first from a full fresh pool, then from what is left. Their "don't remove" slots are
  never
  matched. **General rule (
  confirmed by you), Global or not:** a "Don't remove" (`+`) card must **appear in the OuicheList when it is not present
  in the Collection, even if a card of a deck already validates it** (a "don't remove" slot is not satisfied by a copy
  that serves another slot). Today Global Collections' "don't remove" slots are never matched at all, so they always
  show
  as missing even when owned (code differs). "The Collection" is **My Collection** (confirmed by you): the card must be
  **physically present there, in addition to the copy that serves the Deck**. `[S4-44]` **Specific artwork (confirmed by
  you), Global or not:** a slot with a specific artwork (`*`) is matched **only by that artwork**, with **no fallback**
  to another version of the card. `[S4-D159]` **Two steps (confirmed by
  you 31/12/2026):** the slots asking for a specific artwork are checked against My Collection first, across the whole
  list, then the slots asking for none, which any artwork validates. The Konami ID identifies the card, never the
  artwork. A specific-artwork slot whose artwork is owned only below the required quality is OWNED_SUBSTANDARD; a copy
  of the required quality is preferred. Linked decks and a Collection's own list share a copy with a specific-artwork
  slot only when that copy validates a slot asking for the same artwork, or has been taken by the slot itself; a shared
  copy counts once (maximum, not sum). Today: implemented in `OuicheListComputer` and `OuicheListSharing`, with the
  two steps inside each quality round (`[S4-D162]`), so a generic slot that a copy fits takes it before a
  specific-artwork slot it does not fit. Among the copies that fit, a slot leaves those whose artwork or print
  code another slot asks for. Linked decks take from My Collection no more copies of a card than the largest of them
  asks for.
  Global Collections are served after all the others, with the same two steps.
- **Matching priority (confirmed by you 27/12/2026 and 31/12/2026).** `[S4-D150]` A slot with a **print code** is
  validated **only by a copy with that print code**, as a slot with a specific artwork is only by that artwork
  (`[S4-44]`). `[S4-D161]` `[S4-D162]` (31/12/2026) The quality round comes before the artwork step: a copy goes
  first to a slot it fits entirely. Inside each round, after the artwork step (`[S4-D159]`), slots are served **across
  the whole list** from the most to the least demanding: print code, then rarity, then the stricter
  condition, and "don't remove" first only between equally demanding slots. A copy therefore goes first to a slot it
  fits exactly, so that no more cards have to be bought than needed. In the quality round a slot takes the least good
  copy that fits. A shared copy must also have the print code of the slot it serves; shared below the required
  quality, it leaves that slot OWNED_SUBSTANDARD; one copy shared by linked decks validates one card of the list.
  Today: implemented in `OuicheListDemand`, `OuicheListComputer` and `OuicheListSharing`.
- **Category priority (confirmed by you 27/12/2026 and 31/12/2026; done).** `[S4-D152]` A copy in a category named
  like a Deck or Collection is validated **there first** (after the card's own specificities, `[S4-D161]`, and before
  "don't remove"): with a single copy, it goes to that Deck or Collection, even
  if another one comes earlier in the list. This holds for further copies as long as the category still has copies to
  validate. A card directly in a Box named like it counts too; its named categories and
  sub-Boxes go by their own names (confirmed by you 02/01/2027). Names are compared as file names, ignoring case
  (`OuicheListCategories`). A specific artwork or print code slot elsewhere comes
  before a generic slot of the same-named Deck or Collection, and the quality round comes first (confirmed by you
  31/12/2026).
- **Global Collections and "don't remove" (confirmed by you 27/12/2026):** their cards are **not** tagged `+` by
  default, so a copy that validates a Global slot can also validate a slot elsewhere. A card tagged `+` needs its own
  copy (rule of `decks-and-collections.md`, "Global Collections"). Done: such a card is served with the other
  "don't remove" cards of the whole list (first group of `[S4-D161]`), its copy validates nothing else in a Global
  Collection (the copy of a "don't remove" card of any other Collection does validate a normal Global card, confirmed
  by you 02/01/2027), and when missing it adds one to the counts of the compact list.
- **Compact lists:** per card key (artwork, print code, condition, rarity), counts: maximum within a deck group, sum
  across groups, a Collection's own card list shares with its decks (maximum), standalone decks count one per slot,
  Global Collections only add cards not already listed.

## Display (inventory from `OuicheListController`, `CardTreeCell`)

- **Detailed view (default):** a tree of the Collections that have at least one slot not OWNED, then standalone Decks,
  Global Collections last; Decks and sections as on the Decks tab, but **without** the "Archetypes" and "Cards not to
  add" sections. If nothing is missing: the label "Nothing missing!".
- **Stats label** on Collection and Deck rows: `(missing/total - missingPrice€/totalPrice€ - owned%)`; OWNED_SUBSTANDARD
  counts as missing.
- **Mosaic:** owned cards are grayed; OWNED_SUBSTANDARD gets a red glow and the hover warning ("⚠ The copy you own does
  not meet the condition or rarity requirements."); condition/rarity badges per the toggle.
- **List rows:** thumbnail, name (EN, FR fallback), border white (missing) or red (substandard), grayed if owned;
  substandard rows add "Required condition: …" and "Required rarity: …".
- **Compact view:** two sections, **"Cards to acquire"** (MISSING) and **"Copies to upgrade (owned but below required
  quality)"** (OWNED_SUBSTANDARD). Rows show FR, EN and JA names, "×N", unit price and "= total€"; substandard rows are
  orange with "Req. condition: …" (always the effective condition) and "Req. rarity: …". The left-pane filter applies to
  both sections. If both are empty after filtering: "OuicheList is empty."
- **Hide owned cards:** Detailed view hides OWNED slots (OWNED_SUBSTANDARD slots stay visible); the predicate is applied
  to **all** registered groups, not only this tab. Compact view hides, in "Cards to acquire", cards found in your owned
  collection right now; the upgrade section is never hidden.
- **Navigation menu:** the Collections and Decks that have missing cards, always highlighted ("This collection has
  missing cards." / "This deck has missing cards.").

## Persistence and dirty state

- **Two saved files, written together by the Save button / Ctrl+S (`[S4-80]`):** `OuicheListDetailed.txt` (the detailed
  list,
  format 3 (`[S4-90]`): what is needed, where, and what is owned, so that nothing has to be computed again) and
  `OuicheListCompact.txt` (the cards to get and nothing more, for a shop and for the phone). Grammars: section "Saved
  files: grammar" below.
- **Start and first visit (`[S4-79]`):** the OuicheList is not loaded at startup. On the first visit to the tab,
  `SavedOuicheListLoader` loads `OuicheListDetailed.txt` when no source (My Collection file, Decks and Collections
  folder with
  its sub-folders) has a modification date later than it; otherwise, or if the file is absent, of another format,
  without its `#Available` section or malformed, the list is generated (HTML files written, sound played, tab dirty). A
  list loaded from the file is not dirty and does not rewrite the HTML pages. The Friend's tab still uses the same
  in-memory list (its Load button replaces it).
- `isGenerated` means the detailed list exists in memory.
- **Dirty (`* OuicheList`)** is set by the two generate buttons **and by every incremental update** (owned card added or
  removed, deck card added, removed or moved; `OuicheList.setChangeListener`, `[S4-21]` fixed). Close with unsaved
  changes follows the "Unsaved Changes" dialog ("Ask on closing", `[S4-80]`); nothing is saved automatically.
- **Saving while My Collection or the Decks and Collections are unsaved** shows a warning popup (`[S4-80]`, see point 4
  of "Points to validate").
- Load re-import (Friend's tab): the legacy reader keeps wanted cards only and reads the new format; standalone Decks
  come back as Decks (`[S4-72]`).

## Saved files: grammar `[S4-80]`

Facts read in the code at the delivery of 12/12/2026; the layout details are proposals of the author `[CONFIRM]` except
where point 4 says confirmed.

**Card line** (detailed file, My Collection, Collections, Decks use subsets):
`code[,flags][|cond|rarity|tags[|ownedCond|ownedRarity]]`, `code` = pass code, print code as fallback, else the code the
card was read from.

| Flag | Meaning                                                                                                                                                                                                                                                                                                                                                                            | Where                                                                                                             |
|------|------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|-------------------------------------------------------------------------------------------------------------------|
| `*N` | specific artwork N (the N-th artwork of the card); written only when the "specific artwork" flag is set                                                                                                                                                                                                                                                                            | My Collection, `.ytc`, detailed file, compact file (`,*N`)                                                        |
| `O`  | owned (the slot is satisfied by an owned copy of the required quality)                                                                                                                                                                                                                                                                                                             | My Collection, detailed file                                                                                      |
| `S`  | owned but substandard: a copy was matched but is below the required condition or rarity; **replaces `O`**, never both (confirmed by you, 11/12/2026)                                                                                                                                                                                                                               | detailed file only                                                                                                |
| `D`  | in a deck                                                                                                                                                                                                                                                                                                                                                                          | My Collection, detailed file                                                                                      |
| `+`  | **don't remove**: the card needs its own copy, a copy sitting in a Deck of the same Collection does not validate it (it takes two copies: one for the Deck, one for the Collection; `[S4-75]`). In a Global Collection (decks-and-collections.md, `[S4-82]`) a `+` card is the exception to "validated by the cards of the Decks and Collections": it is always counted on its own | My Collection, `.ytc`, detailed file; **not written in the compact file** (the compact list is counts, not slots) |

Flags are preceded by one comma, written in the order `*N`, `O` or `S`, `D`, `+` (read in any order). Fields after `|`:
wanted condition, wanted rarity, tags separated by `;`; then, for an `S` slot only, the condition and rarity of the
owned copy that was matched. Trailing empty fields are not written.

**Detailed file `OuicheListDetailed.txt`, format 3:** first line `#OuicheList format 3`; `===Name========` per
Collection
(followed by `#Global`, `[S4-82]`, for a Global Collection; the old `#Loose` is still read); `---Name------------` per
linked Deck,
`##` between two groups of linked decks; `---Collection----------` for the Collection's own cards; a Deck's cards under
`#main`, `#extra`, `!side` (a part with no card is not written); `===Decks===============` then `---Name-------` per
standalone Deck; last section `#Available` (the Available cards, needed by the incremental updates; a file without it is
incomplete). Written atomically (temporary file, then replaced).

**Names and markers, confirmed by you (15/12/2026), `[S4-90]`:** the detailed file is `OuicheListDetailed.txt` (was
`OuicheList.txt`), its last section is `#Available` (was `#Unused`), the compact file keeps its name and its separate
substandard section, whose sections are `#Missing` / `#Upgrade` (were lower case). The two first-line markers become
`format 3` so that a file of the previous names is refused by version and the list regenerated (`[CONFIRM]`: the version
bump is the author's choice; the old `OuicheList.txt` is no longer read and can be deleted by hand).

**Compact file `OuicheListCompact.txt`, format 3:** first line `#OuicheList compact format 3`; then, when the card file
in use is
known, the comment line `#card data <date>` (the ygoprodeck `last_update` of that file, for example
`2026-12-13 00:05:44`;
confirmed by you, 17/12/2026, `desktop_database_changes.md` D1; readers ignore unknown `#` lines, the phone can warn
when its
artwork numbers may differ); section `#Missing` (cards
still to get) then `#Upgrade` (owned but substandard); one line per distinct card: `[Nx]code[,*N][|condition|rarity]`.
**`Nx`** is the number of copies needed, written before the code only when N is greater than one (`3x12345678,*2|NM|R`);
lowercase `x`, digits first, so it cannot be confused with `*N` (after the code) nor with a code (pass codes are digits
only, print codes have an uppercase letter or a hyphen). Derived from the detailed list at save time. Read by the
third-party list import (N copies) and by the phone (`[S4-81]`, working since 13/12/2026).

**Edition (`[S4-91]`, decided 16/12/2026; implemented 17/12/2026):** an optional **fourth field** carries the print
code, written only when the card carries one, that is when a specific edition is required (a deck or collection line
written with a print code; the compact key `imagePath|printCode|condition|rarity` already has it):
`[Nx]code[,*N][|condition|rarity[|printcode]]`. Empty fields before a present one are written empty and trailing empty
fields are omitted (`12345678|||LOB-EN005`, `12345678|NM|R|LOB-EN005`, `12345678|NM`); the print code is not repeated
when it is already the `code` (card known by its print code only). Two slots of the same card with different editions
(or one with and one without) are separate lines. The phone reads the field and shows it as the edition.
`CardElement.toShoppingLine()` writes it; the third-party list import reads it (`CompactLineReader`) **only in a file
that starts with the compact format line**: in every other file the fourth field is the tags, as before.

**One identity rule for card codes, decided 17/12/2026 on the author's recommendation (`[S4-96]`, `[CONFIRM]` until you
say so):** the pass code identifies the card and the print code is the *edition*, carried as a separate field where the
grammar has room for it (the compact file, field 4). The Collection and `.ytc` writers keep their existing rule (print
code first, a code with a hyphen is a print code) because their fields after `|` are already taken (condition, rarity,
tags); both readers accept either form, so no file needs migrating. Rejected: writing the print code in place of the
pass code in the compact file too (the phone would lose the card whenever its print code table does not know the
code, and its edition display would need a change).

Also proposed (`[CONFIRM]`, `docs/desktop_database_changes.md` D1): a comment line `#card data <date>` after the
format line (the ygoprodeck `last_update` of the card data used), ignored by readers that do not know it, so that the
phone can warn when its artwork numbers may differ from the Desktop's. Planned with the version check (`checkDBVer.php`,
A4), which is where the Desktop learns that date.

## Synchronisation

**Rule (`[S4-D153]`, definition proposed 26/12/2026, confirmed by you 27/12/2026 with the delivery request):** after
any modification of My Collection or of the Decks and Collections, the list in memory is identical to a generation,
without generating it in full: the generation is run again only for the cards (Konami ID) the modification touched, and
their statuses and available copies are carried into the list.

**Today (`OuicheListSynchronizer`, delivery 18):** a list that was generated, or loaded from
`OuicheListDetailed.txt`, is followed. Every "modified" mark of My Collection, a Deck or a Collection requests a
synchronisation, run once at the end of the user action. For each card, what the generation reads (wanted slots and
owned copies, in order) is compared with the previous synchronisation. The Collection, Deck and section objects of the
list are kept. The list is marked unsaved when a slot or the available cards change. The duration is logged. A list
imported by the Friend's Load is not followed: it keeps the previous card-by-card update (`OuicheListUpdater`,
`[CONFIRM]`). The saved file is no longer used while My Collection or a Deck or Collection has unsaved changes,
because its date rule cannot see them (`[CONFIRM]`).

**Screen:** only the sections whose display changed are redrawn; the whole view is redrawn only when a Collection or a
Deck appears, disappears or is renamed. While the OuicheList tab is hidden, nothing is redrawn until it is shown.

**Reverse (OuicheList → Decks and Collections):** the tab shows a deep copy. In the **mosaic** view, dropping cards
redirects to the real Deck/Collection group and card (found by name and index), applies the change there, and the
updater re-syncs the copy; if the real target is not found the drop is rejected. Dropping a card on the right pane
removes the real Deck/Collection card only (never an owned card). Other editing actions are not available on this tab.

## Interactions on this tab

- **Drag and drop:** only in the Detailed mosaic view (cards, gaps between cards, right-pane removal). List and Compact
  views have none.
- **Context menus:** none (cards, titles).
- **Keyboard:** Ctrl+S, Ctrl+Shift+S, Ctrl+Tab, Esc and Ctrl+C work. Delete does nothing; Numpad and Enter quick-add are
  for My Collection and Decks only. Ctrl+X, Ctrl+D, Ctrl+V and "↑3" on this tab were not verified. **Confirmed target:
  Ctrl+X, Ctrl+V and Ctrl+D all act on this tab, on the real Decks and Collections, with the OuicheList updated
  accordingly** (with Delete, see point 5). `[S4-19]` **"↑3" (detail-pane button, confirmed by you):** target =
  **complete to three copies in the real Deck/Collection**, like on Decks and Collections. Today: the button is shown on
  this tab and wired to `handleCompleteToThree`, but the container lookup (`findDirectContainer`) only handles tabs 0
  and 1, so nothing happens here (code differs).
- **Scanner:** the Camera button is enabled, but scanning does nothing beyond OCR here (see `shared-layout.md`; target:
  tell whether the scanned card is wanted).

## Known defects found (not investigated)

- Generate buttons do not obviously refresh the displayed tree.
- Fixed (`[S4-D153]`): owned-card edits, moves and reorders now update the OuicheList, and removing a card no longer
  leaves freely shared siblings OWNED.
- Fixed (`[S4-72]`, confirmed by you 06/12/2026: no data transformed): a saved OuicheList came back with decorated names
  (`Hero========`), the Collection's own cards in a bogus deck `Collection----------`, and the standalone Decks in a
  bogus Collection named `Decks==============`. The import now removes the header decorations it knows, reads
  `---Collection----------` as the Collection's own cards and `===Decks===============` as the standalone Decks section.
  Before the fix: standalone Decks reload from a saved OuicheList as a bogus Collection; `OuicheListIO.ouicheListSave`
  used to write an empty line for a card with no codes; it now writes the card's original code when it has one and skips
  (with a warning) a card that has none. Confirmed by you (06/12/2026): a card the database does not recognise keeps its
  code through load and save in every file format. `[S4-64]` Fixed with the code: a card line whose only flag was `D`
  was written glued to the code (`111D`) and read back as another code; it is now `111,D`. `[S4-65]`
- First-visit regeneration overwrites an OuicheList loaded from the Friend's Collection tab; the Mosaic/List button is
  hidden at startup in Detailed mode.
- Hide owned cards is global (all registered groups), not scoped to this tab.
- List view uses red for substandard; Compact view uses orange; labels differ ("Required condition" vs "Req.
  condition").
- Stale comments (`ownedCopySatisfiesQuality` says any condition is accepted; key description in `OuicheList`).
  `//TODO fenêtre erreur` x3.
- Duplicate overwritten button handlers in `SharedCollectionTab`.

## Points to validate

1. **OWNED_SUBSTANDARD and "Hide owned cards":** such a card (owned but below the required quality) stays visible
   (confirmed by you, matches the code).
2. **Owned-card edits** (condition, rarity), moves and reorders must update the OuicheList **incrementally** (confirmed
   by you). Done (`[S4-D153]`, "Synchronisation").
3. **Unset required condition = Good** makes a Played copy "substandard" for an unconstrained slot. Consistent with your
   principle. **Confirmed by you: intended**, including for slots whose condition was never chosen: a Played copy does
   not satisfy a slot without a stated condition (it becomes OWNED_SUBSTANDARD).
4. **First generation and Load.** Confirmed by you (target): the **first visit to either the OuicheList tab or the
   Friend's Collection tab generates a first version**, which is then **kept up to date** incrementally; it is **not
   reloaded** unless you use the Load button. Code today: only the OuicheList tab generates on first visit (the Friend's
   Collection tab does nothing on first visit), and that generation overwrites a list loaded earlier from the Friend's
   tab's Load button (both use the same in-memory list). Generate buttons recompute the list from scratch on demand
   today. **Confirmed target:** once the list is kept fully up to date without bugs, the two Generate OuicheList buttons
   no longer exist. They are replaced by **Export to HTML** (see point 8). Until then they stay as a manual full
   recompute. **Target changed, confirmed by you (11/12/2026), `[S4-79]`:** the OuicheList is **not regenerated at
   startup nor when the tab opens when a saved OuicheList exists**: the saved version (`OuicheListDetailed.txt`, whose
   path the
   application knows) is loaded and used instead; this is faster. The saved version may only be used if **none of My
   Collection, the Decks and the Collections changed after it**, judged from the **dates of their files**; if one did,
   or if there is **no saved OuicheList**, the list is generated. The Load button of the Friend's Collection tab stays
   the explicit way to load another file. The same rule holds on the phone later (`mobile-display.md` section 6, "Input
   format"). **Not decided, to settle before coding `[CONFIRM]` (author's findings, commit `17118c2` plus deliveries 1
   to 8):**
   **Saved file = complete detailed list, confirmed by you (11/12/2026), `[S4-80]`** (this reverses the 07/12 decisions
   that `OuicheListDetailed.txt` does not write `|condition|rarity`, sections and groups, which only held while the list
   was
   recomputed): the **detailed** OuicheList is saved, not only the compact one, with the wanted **condition, rarity and
   tags** of each slot and its **substandard state**. The flag **`S` replaces `O`** for an owned copy that fails the
   requirement (`S` = owned Substandard; `O` stays "owned"); the **condition and rarity of the owned copy** are two more
   fields after the tags: `code,SD|NM|R||PL|C` (wanted NM / R, no tags, owned PL / C); trailing empty fields are not
   written. **Proposals of the author, `[CONFIRM]`** (implemented in step 1, `OuicheListIO`,
   `CardElement.toOuicheListLine`): first line `#OuicheList format 3`; deck parts under `#main`, `#extra`, `!side` (a
   part with no card is not written); `##` between two groups of linked decks; `#Global` under the header of a Global
   Collection (the old `#Loose` is still read); the complete reader (`loadSavedOuicheList`) refuses a file of the old
   format or of a newer version and
   the caller regenerates; the compact lists are rebuilt from the detailed list (missing, and substandard apart); the
   save is atomic (temporary file, then replaced), so an interrupted save keeps the previous file; the legacy
   `importOuicheList` (Friend's Collection Load) reads the new file, keeps wanted cards only, reads an `S` slot as
   missing and never reads a marker line as a card. **Two saved files, confirmed by you (12/12/2026), `[S4-80]`:** the
   **detailed** file (`OuicheListDetailed.txt`) saves exactly which cards are needed, where, and which are owned, so
   that
   nothing is calculated again (speed); the **compact** file is a separate list of **which cards are needed and nothing
   more**, to know what to buy in a shop, online or elsewhere. They may be grouped later if that proves more logical.
   The Save button writes both. **Proposals of the author, `[CONFIRM]`:** the compact file is `OuicheListCompact.txt`,
   first line `#OuicheList compact format 3`, section `#Missing` (one line per distinct card still to get) then
   `#Upgrade` (one line per distinct card owned but below the requirement), a line being
   `[Nx]code[,*N][|condition|rarity]` (no ownership, deck or tag information); the multiplier prefix `Nx` (lowercase x,
   digits first) is written only when more than one copy is needed and cannot be confused with the artwork `,*N`;
   confirmed by you (12/12/2026) as the way to avoid repeated lines, `[S4-80]`; its lists are derived from the detailed
   list at save time (the tab computes only the detailed list, so the compact lists in memory can be empty); it is never
   read back by the application (the compact lists in memory are rebuilt from the detailed file at load); the
   third-party list import (`importThirdPartyList`) reads it: `#` lines are skipped and a line `Nx<card>` gives N copies
   (confirmed by you, 12/12/2026, `[S4-80]`; `ThirdPartyListMultiplierImportTest`). **Code state (step 2 done,
   `[S4-79]`, `[S4-80]`):** when the OuicheList tab opens for the first time, `SavedOuicheListLoader` loads
   `OuicheListDetailed.txt` if `SavedOuicheListFreshness` finds that none of the My Collection file and the Decks and
   Collections folder (sub-folders included) has a modification date later than the saved file; otherwise, or if the
   file is absent, of another format, incomplete or malformed, the list is generated as before. The loaded list is not
   marked as modified; every incremental update (owned card added or removed, deck card added, removed or moved) now
   marks it, through `OuicheList.setChangeListener`, so the existing Unsaved Changes dialog offers to save it on closing
   (point 6 `[S4-21]`: the mark was set only by the Generate buttons, code differed, now fixed for incremental updates).
   The saved detailed file has a last section `#Available` (the "Available cards" the incremental updates need); a file
   without it is not complete and not used. Opening the tab from a saved file no longer rewrites the HTML pages of
   `Output/Lists` (the Generate buttons still do). Verified offline: the file format, the date rule and the listener
   (`OuicheListDetailedSaveFormatTest`, `SavedOuicheListFreshnessTest`, `OuicheListChangeListenerTest`); **not
   verified:** the tab wiring, the closing dialog, the behavior of incremental updates on a loaded list. **Warning
   before saving, confirmed by you (12/12/2026), `[S4-80]`:** saving the OuicheList while My Collection or the Decks and
   Collections have unsaved changes shows a warning popup, because the date rule cannot see unsaved edits: the saved
   list would describe the unsaved Deck but be newer than the Deck file, so the next launch would trust a list that does
   not match the files on disk. Wording `[CONFIRM]`, buttons **Save anyway** / **Cancel** (Cancel leaves the OuicheList
   unsaved and marked as modified): title "Unsaved changes", header "Some files are not saved", text "My Collection and
   Decks and Collections have unsaved changes. The saved OuicheList will describe these changes, but the files on disk
   will not. At the next launch the saved OuicheList will be used and will not match them. Save the OuicheList anyway?"
   (only the unsaved ones are named). The closing dialog and Ctrl+S "save all" save the OuicheList after the others, so
   they show no popup. Implemented in `OuicheListSaveGuard`, called by `OuicheListGenerationService.saveOuicheList`; the
   texts are hard-coded in English (no language mechanism yet). **Autosave, confirmed by you (11/12/2026), `[S4-80]`: "
   Ask on closing"**: a modified list is offered for saving by the existing Unsaved Changes dialog when the application
   closes; nothing is written automatically after a recompute. A list not saved after a session of edits is older than
   its sources at the next launch and is then regenerated: accepted. **Open points `[CONFIRM]`:** an incremental update
   applied on a loaded list (owned card added or removed) has not been verified by hand yet; the size and read time of a
   complete file are not measured (the load logs `OuicheList loaded from ... in N ms`).
    - *Measure first.* The recompute time was logged by the "OuicheList mobile" button (`recompute N ms`), which was
      removed (`[S4-92]`); the gain of this change depends on that time, and it was never reported. Measure it again
      from "Generate OuicheList" (profiling listed in the roadmap) before deciding.
5. **Actions available on this tab:** confirmed by you: a **card context menu** and **Delete / Cut** on the keyboard
   must exist and update the real Decks and Collections (not implemented today; Delete does nothing here, no context
   menu). **Long-term, those actions are provided by detail-area buttons and a right-click quick move rather than a
   context menu** (see `shared-layout.md`). Paste and Duplicate: see the Keyboard bullet in "Interactions on this tab"
   (confirmed). `[S4-20]` **Drag and drop (confirmed by you):** it must also work in the **Detailed List view** (not
   implemented today); the **Compact view stays read-only** (the effect of a change there would not be intuitive to
   predict, even with precise rules).
6. **Generate buttons** should refresh the displayed tree. **Superseded:** the buttons are to disappear (point 4).
   **Confirmed by you: the refresh bug is not to be fixed**: the buttons are simply **renamed** and keep their current
   function, which is to **export to HTML**. **Target (confirmed by you):** the export button computes the list **only
   if it does not exist** (in theory never, since the list is always loaded before the tab content can display).
   **Interim:** the buttons keep their current behavior, including the full recompute, until you are sure the OuicheList
   update works without bugs. `[S4-21]` **Dirty mark and sound (confirmed by you):** the `* OuicheList` mark appears
   when the list is **generated or modified**; today only the two Generate buttons set it and incremental updates never
   do (code differs). **An export without any modification sets no mark (confirmed by you).** **Sound:** it only signals
   the end of the task; the export is now fast, so it **may be removed, not decided yet**.
7. **Hide owned** applies **only to the OuicheList tab** (confirmed by you). Today it is applied to all registered
   groups (code differs).
8. **Export buttons (confirmed by you).** The OuicheList tab gets an **Export to HTML** button in place of the Generate
   buttons. Button names must state what each one exports (e.g. detailed lists vs type-of-cards lists); if the export is
   fast enough, a **single** button replaces them. The export must not block the UI and shows a progress bar (rules in
   `shared-layout.md`, "Loading and background work"). **Confirmed by you: a single "Export to HTML" button if the
   export is fast enough, otherwise several** (named for what each exports). **"Generate All Lists" disappears**,
   replaced by the single export button (confirmed by you).
