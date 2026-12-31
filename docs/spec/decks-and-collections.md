# Pot of Greed Manager — Decks and Collections

**Status: DRAFT.** Inventory of the tab (header, files, model, archetypes, dirty
state, OuicheList sync), extracted from code. Everything is `[CONFIRM]` (deduced
from code) unless marked confirmed by you. The navigation menu, main pane tree, right
pane, card cell, shortcuts and filter are shared and live in `shared-layout.md`.
This tab's per-card rules (Decks hold bare cards; Collections hold target
condition/rarity) are recorded in `shared-layout.md`.

## Role

Decks and Collections are **target lists**: what you want to have (confirmed).

- A **Deck** has Main, Extra and Side lists of bare cards.
- A **Collection** (`ThemeCollection`) has its own cards (with optional target condition, rarity, tags, artwork), cards
  **not to add**, linked Decks (in groups), and archetypes.
- A **Global Collection** applies to your whole collection, not to specific decks (confirmed). It was called "Loose
  Collection" until 12/12/2026 (renamed Global, `[S4-82]`, done; section "Global Collections" below).

## Header controls (inventory from `SharedCollectionTab.buildDecksHeader`, `CollectionFileIO`, `SaveStateCoordinator`)

| Control                      | Behavior today                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                     |
|------------------------------|----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Directory field              | **Hidden**. Browse is the only way to set the folder, besides hand-editing `default_folders.txt` (line 2).                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                         |
| Browse                       | Folder chooser "Select Decks/Collections Folder". Sets the path in memory only: does **not** load, does **not** remember it (the path file is only written when the OuicheList is generated).                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                      |
| Load                         | **Reloads the folder from disk** every time (confirmed by you, `[S4-89]`), replacing what is in memory: a Deck added, a Collection removed or a file edited outside the app shows up, and after Browse to another folder, Load reads that folder. **If a Deck or Collection has unsaved changes**, a popup asks first: "Unsaved changes in Decks and Collections will be lost." / "Reload from disk anyway?" (Yes / No); No changes nothing. Unsaved marks are cleared, the selection is cleared, the tree is rebuilt and the OuicheList is regenerated in full if it already exists. A null or missing folder throws (logged only) and leaves the loaded list and the unsaved marks as they were. |
| Save                         | Saves all **dirty** decks and collections (see "Files"), clears the dirty marks, rebuilds the navigation menu. Also Ctrl+S. No backup, no message on success or failure.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                           |
| Generate HTML                | **Target (confirmed by you): exports everything.** Today it writes `Lists/Decks List.html` and, under `Decks/`: `Decks Menu.html` plus `<deck> - List.html` and `<deck> - Mosaic.html`, **for standalone decks only**. **Collections and linked decks are not exported.** Output folder `<app folder>/../Output/`. First use per session generates all card pages (slow). No feedback beyond the log.                                                                                                                                                                                                                                                                                              |
| Hide archetypes & exceptions | Toggle, off at startup. When on, the label reads "Show archetypes & exceptions" and the "Archetypes" and "Cards not to add" sections are not displayed (Cards and Decks stay; navigation highlights unchanged). Not remembered.                                                                                                                                                                                                                                                                                                                                                                                                                                                                    |
| Show condition / rarity      | Toggle, **on by default** (confirmed by you). One flag shared by My Collection, Decks and OuicheList. Today the button looks "on" at startup but the overlay is actually **off**; the first click turns it on.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                     |

## Files and formats (`ThemeCollection`, `Deck`, `DecksAndCollectionsList`)

- **One flat folder, no sub-folders.** Each `.ytc` file is a Collection, each `.ydk` file is a Deck. The name is the
  file name without extension. Load order is the operating system's listing order (no sorting).
- **Collection file (`.ytc`):**
    - Optional first line `#Global`: marks a Global Collection (`[S4-82]`, done). The old marker `#Loose` is still read;
      only `#Global` is written, so an old file is migrated the next time it is saved. Covered by the round-trip tests
      for both markers; what is missing is a way to change it in the interface (see below).
    - Flags of a card line: only `*N` and `+` exist in a `.ytc` (no `O`, `S` or `D`, which belong to My Collection and
      to the OuicheList files; see `ouichelist.md`, "Saved files: grammar"). `+` means "don't remove" (`[S4-75]`).
    - Then one card per line: pass code (print code as fallback), optional `,*N` (artwork), optional `+` ("don't
      remove",
      `[S4-75]`; alone it is written `,+`, after an artwork `,*N+`), optional
      `|<condition>|<rarity>|tag1;tag2` (written only if at least one is set). Grammar:
      `code[,*N][+][|condition|rarity|tags]`. Cards run until the first section marker.
      `*N` is written only when the card's "specific artwork" flag is set; without it the card saves no artwork and
      accepts any artwork (intended, confirmed by you). The flag must be active whenever the artwork is not the default
      one: on creation from a card (done) and when an artwork is picked in the edit popup (done); at load it is set only
      when the line has `*N` (`[S4-18]` moot: the file stores an artwork only as `*N`, so a non-default artwork cannot
      arrive without the flag; `[CONFIRM]` deduced from code).
    - **Artwork number and pass code (target, confirmed by you 31/12/2026; code differs).** `[S4-D160]` There will be
      more artworks than pass codes. A Deck line can hold only a pass code, so the pass code gives the artwork there. In
      a Collection, the best is the pass code of the artwork, but an artwork number, when present, is used instead. On
      saving a specific artwork, the artwork number is always written, with the artwork's own pass code when it has one.
      Today: the image follows the number when a `.ytc` is loaded (`ThemeCollection`); the other loaders were not seen
      to do it `[CONFIRM]`.
    - `#Not to add` (only written if not empty): cards not to add, same syntax.
    - `#Linked decks` (not for Global Collections): one deck name per line; `##` separates groups.
    - `#Archetypes` (only if not empty): one archetype name per line, to the end of the file.
- **Deck file (`.ydk`):** `#created with PotOfGreedManager`, `#main`, `#extra`, `!side`, then pass codes only (a section
  is written only if not empty). A card with no passcode is written with its print code, else with the code it was read
  from, never as the text `null`; a card with no code at all is not written. A `null` line found at load is kept as a
  card and a warning names the deck (`[S4-67]`, confirmed by you, 06/12/2026). A UTF-8 byte order mark at the start of a
  Deck, Collection, My Collection, `OuicheListDetailed.txt` or third-party list file is ignored, so the first marker is
  still
  recognised (`[S4-73]`). A blank or whitespace-only line in a Deck, a Collection (cards, Not to add, Linked decks,
  Archetypes), `OuicheListDetailed.txt` or a third-party list never becomes a card, a deck or an archetype (confirmed by
  you,
  06/12/2026: empty lines should not cause issues). `[S4-71]` `[S4-66]` `[CONFIRM]` print code in a
  .ydk is the author's proposal (other software reads pass codes only); the "keeps its code" rule is confirmed by you
  (06/12/2026, `[S4-64]`). Unknown `#`/`!` lines are kept and re-written at the end. A line that cannot be read is
  silently dropped.
- **Links:** a Collection links Decks **by name only**. A `.ydk` named by any collection is not shown as standalone. A
  linked deck whose file is missing loads as an empty deck (warning in the log).
- **First launch, no folder:** the tab shows nothing (the error is logged).

## Model rules

- **Global Collection** (`isGlobal()`): in the combined wanted list, standalone decks and normal
  collections are counted first; a Global Collection card is added only if that card (print code or pass code) is not
  already wanted, except that a "don't remove" copy replaces the existing one. Global Collections do not propagate group
  changes to the OuicheList. They are shown in italics. They are created with "Add Global Collection", named "New Global
  Collection".
- **Normal Collection:** for each group of linked decks it counts the **maximum** copies across the decks of that group,
  not the sum; a card also listed by the collection takes the first copy.
- **Sections:** Main, Extra and Side lists; a section is shown in the tree only while not empty.
- **Deck rules enforced:** only the Main/Extra split (Fusion, Synchro, Xyz, Link cards go to Extra; Side accepts
  anything), applied by redirection on add/move/paste. **No limit is enforced or flagged** on copies per card, Main size
  or Extra size. Target (confirmed by you): violations are flagged, never blocked.
- **Order:** collections first, then standalone decks, each in file-listing order. Groups with several decks appear as
  "Group N".

## What the main pane tree shows for a Collection

In order: its own **Cards**, its **Decks**, its **Archetypes** (one group per archetype, named `[ARCHETYPE]` + name in
the code), then **Cards not to add**. Item header buttons are in `shared-layout.md`.

## Archetypes (`DecksCollectionsController`, `ArchetypeCardSelectionPopup`)

- A Collection stores only the **archetype names** in its file. The cards picked in the popup are stored in the
  Collection's cards (selected) or in "Cards not to add" (unselected).
- **Add archetype** (navigation right-click on a Collection): lists archetypes not yet added, ordered by name contained
  in the collection name first, then by how many of the collection's cards belong to the archetype. Choosing one adds
  the name, marks the Collection dirty and opens the card-selection popup (all cards selected by default; click a
  thumbnail to toggle; OK adds selected cards to the Collection and unselected ones to "Cards not to add", de-duplicated
  by Konami ID; **Cancel or Esc keeps the archetype name** but adds no cards).
- **Missing archetype cards:** an archetype card is missing when neither its Konami ID nor its pass code is found in the
  Collection's cards, its "Cards not to add" (so excluded cards count as present) or any of its linked decks. Missing
  cards glow in the archetype group.
- **Missing artworks:** a card with several artworks in the database is "missing" if some artwork is absent from the
  Collection's cards or its "Cards not to add" (**linked decks are not looked at**).
- The Collection is highlighted in the navigation menu when either kind is missing (messages in `shared-layout.md`).

## Per-item Save, dirty state

- **Save on a Deck header** writes that deck's `.ydk` unconditionally. **Save on a Collection header** writes its `.ytc`
  and its dirty linked decks. Both clear the marks. Errors are logged only.
- Dirty marks are per Deck and per Collection (identity). The navigation shows `* ` before a dirty name; the tab title
  becomes `* Decks and Collections`. A Collection is also rewritten when one of its linked decks is dirty.
- Structural edits (remove, move a deck between collections, some card moves) mark **everything** dirty; most card edits
  mark only the owner.
- Closing the window with unsaved changes: same "Unsaved Changes" dialog as My Collection.

## Global Collections `[S4-82]`

Confirmed by you (12/12/2026):

- **Concept.** Consider all the Collections and Decks as parts of one big Collection. A **Global Collection** then acts
  as the **list of the cards of that big Collection** (its own card list). Its cards are **validated by the cards found
  in the Decks and Collections**: a copy that fills a slot in a Deck or Collection also satisfies the Global one, so the
  card is not counted twice. The exception is a card marked **`+`**, which needs its own copy. This is what the
  OuicheList computation already does (Global Collections are counted after the standalone Decks and the normal
  Collections; a card is added only if not already wanted; a `+` copy is always added), so the rule below ("Global
  Collection" in Model rules) does not change, it gets its definition.
- **Nested Collections (decided 12/12/2026, `[S4-84]`).** A Global Collection **cannot be nested**: it exists only at
  top level. The "applies to a subtree" behavior is obtained with a regular Collection that contains Decks and other
  Collections (section "Nested Collections" below).
- **Name (done, `[S4-82]`).** "Loose" was not accurate; the name is **Global** ("Global Collection"). Done in one go, no
  behavior change: menu entries ("Add Loose Collection" became "Add Global Collection", the default name "New Loose
  Collection" became "New Global Collection"), the file marker (`#Loose` became `#Global` in `.ytc` and in the
  OuicheList
  detailed file, the old marker still read, never written), the identifiers (`ThemeCollection.isGlobal()` /
  `setGlobal(boolean)`, replacing `getConnectToWholeCollection()` / `setConnectToWholeCollection(Boolean)`), the specs
  and
  the tests' names.
- **Interface (`[S4-83]`, code written, to check by hand).** A Collection can be **switched between Global and regular**
  from its context menu, not only created as one. Entry labels (confirmed by you): "Make Global Collection" /
  "Make regular Collection", the label following the current kind. A Global Collection has no linked Decks (a
  `#Linked decks` section is not written for it), so **making a Collection Global is refused while it has linked
  Decks**; making it regular is always allowed. Only the flag changes (name and own cards are kept). The
  Collection is marked unsaved, and when the OuicheList has been generated it is **regenerated in full** (no
  incremental update), marked unsaved and its view refreshed (`## OuicheList sync` below). Model rules:
  `GlobalCollectionSwitch`, tested by `GlobalCollectionSwitchTest`.
- **No Deck can be added to a Global Collection (confirmed by you, 14/12/2026, `[S4-85]`).** Its context menu has no
  "Add Deck", it is not offered as a destination in a Deck's "Move to...", and a Deck dragged onto it (or between or
  next to its Decks) stays where it was, without a message. Tested by `GlobalCollectionDeckLinkTest` and
  `GlobalCollectionNavMenuTest`. `[CONFIRM]` a Collection file that holds both `#Global` and `#Linked decks` (only
  possible by hand or if saved state predates this rule in memory) still loads its Decks, and the next save drops the
  section.
- **"Make Global Collection" is hidden (confirmed by you, 14/12/2026, `[S4-86]`)** on a Collection that has linked
  Decks, instead of being offered and then refused. No information message is shown (confirmed by you, 14/12/2026:
  the former "This Collection cannot become Global" popup was removed as dead code).
  `[CONFIRM]` "contains elements"
  means linked Decks only: own cards and archetypes do not hide the entry.
- **Save and load.** The Global state is saved with the special marker as the first line of the Collection's file, and
  loaded back (`#Global`; the old `#Loose` is still read).

## Nested Collections `[S4-84]` (specification only, nothing implemented)

Decided by you (12/12/2026):

- **Concept.** A Collection can contain Decks (linked Decks, as today) **and other Collections**.
- **A Global Collection cannot be nested.** It exists only at top level and contains nothing. Consequences (`[CONFIRM]`
  as the natural reading): it cannot be moved into another Collection, and a Collection that contains Decks or
  Collections cannot become Global (the refusal of `[S4-83]` extends from "has linked Decks" to "has linked Decks or
  child Collections"). The effect of a Global Collection on a subtree is obtained with a regular Collection holding
  Decks and Collections.
- **Depth.** No depth limit in principle. A limit of **5 levels** (a top-level Collection being level 1) may be
  enforced to avoid unexpected situations; creating or moving a Collection below level 5 would then be refused with a
  message. `[CONFIRM]` whether to enforce it at all.
- **Names.** A Collection name is unique among **all Collections at every level**; a Deck name is unique among Decks; a
  Deck and a Collection may share a name (`[S4-76]`).
- **Belonging.** A Deck belongs to at most one Collection (its direct parent); a Collection has at most one parent
  Collection. No cycle is possible (a Collection cannot be moved into itself or into one of its descendants).
- **Still open** (to settle before implementing): file format of the nesting (proposal: a `#Collections` section in the
  parent's `.ytc` listing the child Collection names, like `#Linked decks`), the order in which the OuicheList counts
  nested levels, the navigation tree and drag and drop, how the OuicheList detailed file nests `===Name====` headers.

## OuicheList sync

- Every edit of a Deck or Collection, card-level or structural (create, rename, move, delete, make Global), updates the
  OuicheList once it has been generated (`ouichelist.md`, "Synchronisation", `[S4-D153]`).
- **Archetypes:** the generation does not read a Collection's archetypes or its "Not to add" cards, so adding or
  removing one changes nothing in the OuicheList. `[CONFIRM]` whether your earlier answer (adding or removing an
  archetype must update the OuicheList) expects something the generation does not do today.

## Known defects found (not investigated)

- **Fixed (`[S4-69]`):** a Collection card line with an artwork **and** a condition, rarity or tag (for example
  `123456,*2|NM|R`) made the reader try to read `2|NM|R` as a number, so the whole Collection failed to load. The
  reader now parses the line like every other card line. Reproduced by a test (`NumberFormatException`), then fixed.
- **Fixed (`[S4-75]`, bug confirmed by you 07/12/2026):** the "don't remove" flag `+` of a Collection card was lost on
  save, because `CardElement.toThemeCollectionString` did not write it (the reader already understood it). The writer
  now writes `code[,*N][+]` before the `|` part, in the cards list and in `#Not to add`. Rule unchanged: a card of the
  Collection marked `+` is not counted as owned when it is once in a deck and only one copy is owned (one copy for the
  deck, one for the Collection). Reproduced by `ThemeCollectionDontRemoveFlagTest` (10 red round trips), then fixed; the
  same class checks that the OuicheList computation uses the flag read from a file (one copy: missing once; two copies:
  nothing missing; without the flag: nothing missing). Collections saved before the fix and re-saved since have lost
  their `+` in the file: it must be restored by hand.
- **Fixed (`[S4-88]`):** renaming a Deck or Collection used to write a *new* file at the next Save and leave the old
  one, and deleting one never removed its file, so it came back at the next launch. Now the file follows the action
  at once (`DecksFolderActions`, `DecksFolderFiles`): rename moves `<name>.ydk` / `<name>.ytc`; renaming a linked Deck
  rewrites its line in the `#Linked decks` section of the Collection files that name it; removing a Deck deletes its
  file and its line in those Collection files (otherwise the Collection reloads with an empty Deck of that name);
  removing a Collection deletes its `.ytc` only, its linked Decks **become standalone Decks and keep their files**
  (confirmed by you, 15/12/2026). A never-saved item has no file: only the model changes. A rename onto a name whose
  file already exists, or a failed file operation, is refused with a message and nothing changes. Deleting a file
  asks for confirmation first, naming the file; an item without a file keeps the former confirmation (asked only when
  it is not empty). `[CONFIRM]` the exact wording of that confirmation. Tested by `DecksFolderFilesTest` and
  `DecksFolderActionsTest`. Not covered: a Deck or Collection renamed from the OuicheList tab is not a supported path.
- **Fixed (`[S4-70]`):** linked-deck groups were split at load: `A`, `B`, `##`, `C` was read back as `[A] [B] [] [C]`,
  so
  the "maximum per group" rule stopped applying after a reload. The reader now keeps the decks between two `##` in one
  group and creates no empty group. Reproduced by tests, then fixed. Collections saved before the fix and re-saved
  since have already lost their grouping in the file: it must be restored by hand.
- **Rule, confirmed by you (07/12/2026 and 10/12/2026), `[S4-76]`:** a Deck belongs to at most one Collection, because a
  Deck occupies a physical place in the owned collection. The interface must not allow otherwise (it is low priority:
  moves and drops already remove the Deck from its old place first). If files break the rule (edited by hand), the
  folder loader keeps every Collection unchanged, so a later save cannot destroy a link, and logs a warning naming the
  Deck and the Collections. Done: `DecksAndCollectionsList.findLinkedDeckConflicts()` (names compared ignoring case, as
  the name is the file name; the same Deck twice in one Collection is not a conflict) and the loader warning, tested by
  `DeckBelongsToOneCollectionTest`.
    - **Names, confirmed by you (10/12/2026), `[S4-76]`:** the name is the file name, so two Decks cannot share a name
      and two Collections cannot share a name (ignoring case and surrounding spaces); a Deck and a Collection may
      (`.ydk` and `.ytc`). No other rule. The check is made on the model names, never on the label, which carries the
      `* ` dirty prefix. `DecksAndCollectionsList.isNameTakenByAnother(object, name)` (tested by
      `CollectionNameUniquenessTest`) is used by the three inline renames of Decks and Collections (new item, "Create
      Collection", "Rename"): a refused name keeps the field open with a red border and the message "This name is
      already used."; the item is neither renamed nor marked dirty, and Cancel behaves as before (a new item is
      removed). Checked by hand by you (10/12/2026): refusal works. Creating a Deck by import or by code does not go
      through this check.
- **Fixed (`[S4-89]`):** Load never reloaded (the one-shot flag was never reset). Reproduced by
  `DecksAndCollectionsReloadTest`, then fixed (`DecksAndCollectionsReload`,
  `CollectionFileIO.reloadDecksAndCollectionsDirectory`).
- Browse neither loads nor remembers; Save, Load and Export fail silently (log only).
- Generate HTML skips Collections and linked decks (`ThemeCollectionToHtml` is unused). Target (confirmed by you):
  export **everything** (collections, linked decks and standalone decks).
- Stub context-menu entries in the main pane tree ("Add Deck", "Add archetype" on a Collection header, "Add" on the
  "Archetypes" header) do nothing; the working versions are in the navigation menu.
- The "Show condition / rarity" button looks on while the overlay is off.
- A `//TODO` for an error window exists in `OuicheListGenerationService`.

## Points to validate

1. **Rename and delete:** confirmed by you: renaming must rename the file and deleting must delete the file, following
   the user's action (done, `[S4-88]`; see "Known defects"). **Timing (confirmed by you):** the file is renamed or
   deleted
   **immediately when the user acts**, with a **confirmation popup before a deletion**. If the Deck or Collection has
   **no file yet** (new and never saved), nothing happens on disk and the question does not arise. **Renaming a linked
   Deck** automatically **updates the reference in the Collections that link it** (confirmed by you). **Name already
   taken (confirmed by you):** creating or renaming a Deck or Collection with a name that already exists is **refused
   with a message**.
2. **Deck rules:** confirmed by you: the app must **flag** deck-rule violations (3 copies per card, Main 40–60, Extra up
   to 15) without blocking the addition (not implemented today). **Rules flagged (confirmed by you):** copies per card
   (3 by default, 1 or 2 where a banlist says so), **Main 40–60**, **Extra up to 15**, **Side up to 15**. **Banlists:**
   there are very many (TCG, OCG, by date, Genesys, retro formats, etc.). **By default no banlist is active**; a
   **drop-down** lets the user choose one. The **Genesys** format is point-based: **points must be counted** in that
   version. **Look of a violation (confirmed by you), both:** a **"forbidden card" badge on the card** with explanatory
   text on hover, **and** a **label in the deck header** (e.g. "Main 38/40" in red). `[S4-17]` **Confirmed by you:** the
   banlist drop-down is **one global menu in the Decks and Collections tab header** (not per deck); **with no banlist
   active, the 3-copies-per-card limit is still flagged.** `[CONFIRM]` the source and update of the banlists and Genesys
   point values: **undecided, to be analysed at implementation.**
3. **Load** here behaves like My Collection's (confirmed by you): reloads from disk, with a confirmation if there are
   unsaved changes. Done for this tab (`[S4-89]`, see the Load row); My Collection's Load is still one-shot.
   `[CONFIRM]` the wording of the popup, and that the OuicheList is regenerated at once (the cost on a large
   collection has not been measured).
4. Archetype popup **Cancel**: today the archetype name stays added with no cards. Intended (confirmed by you): Cancel
   **undoes the addition**, name included (code differs, to fix).
5. A card in "Cards not to add" counts as present for the missing-archetype check (confirmed by you, matches the code).
6. Missing-artwork check looks only at the Collection's own cards and its "Cards not to add", not at linked decks
   (confirmed by you, matches the code).
7. Structural edits (create, rename, move, delete) must be pushed to the OuicheList (confirmed by you); not implemented
   today. Archetype and Global changes: also pushed (confirmed by you).
