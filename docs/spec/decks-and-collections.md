# Pot of Greed Manager — Decks and Collections

**Status: DRAFT.** Inventory of the tab (header, files, model, archetypes, dirty
state, OuicheList sync), extracted from code. Everything is `[CONFIRM]` (deduced
from code) unless marked confirmed by you. The navigation menu, middle tree, right
pane, card cell, shortcuts and filter are shared and live in `shared-layout.md`.
This tab's per-card rules (Decks hold bare cards; Collections hold target
condition/rarity) are recorded in `shared-layout.md`.

## Role

Decks and Collections are **target lists**: what you want to have (confirmed).

- A **Deck** has Main, Extra and Side lists of bare cards.
- A **Collection** (`ThemeCollection`) has its own cards (with optional target condition, rarity, tags, artwork), cards
  **not to add**, linked Decks (in groups), and archetypes.
- A **Loose Collection** applies to your whole collection, not to specific decks (confirmed).

## Header controls (inventory from `SharedCollectionTab.buildDecksHeader`, `CollectionFileIO`, `SaveStateCoordinator`)

| Control                      | Behavior today                                                                                                                                                                                                                                                                                                                                                                                        |
|------------------------------|-------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Directory field              | **Hidden**. Browse is the only way to set the folder, besides hand-editing `default_folders.txt` (line 2).                                                                                                                                                                                                                                                                                            |
| Browse                       | Folder chooser "Select Decks/Collections Folder". Sets the path in memory only: does **not** load, does **not** remember it (the path file is only written when the OuicheList is generated).                                                                                                                                                                                                         |
| Load                         | Loads the folder **only if nothing is loaded yet** (one-shot flag nothing ever resets), then rebuilds the tree. After Browse to another folder, Load re-reads nothing. Never checks unsaved changes. A null or missing folder throws (logged only).                                                                                                                                                   |
| Save                         | Saves all **dirty** decks and collections (see "Files"), clears the dirty marks, rebuilds the navigation menu. Also Ctrl+S. No backup, no message on success or failure.                                                                                                                                                                                                                              |
| Generate HTML                | **Target (confirmed by you): exports everything.** Today it writes `Lists/Decks List.html` and, under `Decks/`: `Decks Menu.html` plus `<deck> - List.html` and `<deck> - Mosaic.html`, **for standalone decks only**. **Collections and linked decks are not exported.** Output folder `<app folder>/../Output/`. First use per session generates all card pages (slow). No feedback beyond the log. |
| Hide archetypes & exceptions | Toggle, off at startup. When on, the label reads "Show archetypes & exceptions" and the "Archetypes" and "Cards not to add" sections are not displayed (Cards and Decks stay; navigation highlights unchanged). Not remembered.                                                                                                                                                                       |
| Show condition / rarity      | Toggle, **on by default** (confirmed by you). One flag shared by My Collection, Decks and OuicheList. Today the button looks "on" at startup but the overlay is actually **off**; the first click turns it on.                                                                                                                                                                                        |

## Files and formats (`ThemeCollection`, `Deck`, `DecksAndCollectionsList`)

- **One flat folder, no sub-folders.** Each `.ytc` file is a Collection, each `.ydk` file is a Deck. The name is the
  file name without extension. Load order is the operating system's listing order (no sorting).
- **Collection file (`.ytc`):**
    - Optional first line `#Loose`: marks a Loose Collection.
    - Then one card per line: pass code (print code as fallback), optional `,*N` (artwork), optional
      `|<condition>|<rarity>|tag1;tag2` (written only if at least one is set). Cards run until the first section marker.
      `*N` is written only when the card's "specific artwork" flag is set; without it the card saves no artwork and
      accepts any artwork (intended, confirmed by you). The flag must be active whenever the artwork is not the default
      one: on creation from a card (done) and when an artwork is picked in the edit popup (done); at load it is set only
      when the line has `*N` (`[S4-18]` moot: the file stores an artwork only as `*N`, so a non-default artwork cannot
      arrive without the flag; `[CONFIRM]` deduced from code).
    - `#Not to add` (only written if not empty): cards not to add, same syntax.
    - `#Linked decks` (not for Loose Collections): one deck name per line; `##` separates groups.
    - `#Archetypes` (only if not empty): one archetype name per line, to the end of the file.
- **Deck file (`.ydk`):** `#created with PotOfGreedManager`, `#main`, `#extra`, `!side`, then pass codes only (a section
  is written only if not empty). Unknown `#`/`!` lines are kept and re-written at the end. A line that cannot be read is
  silently dropped.
- **Links:** a Collection links Decks **by name only**. A `.ydk` named by any collection is not shown as standalone. A
  linked deck whose file is missing loads as an empty deck (warning in the log).
- **First launch, no folder:** the tab shows nothing (the error is logged).

## Model rules

- **Loose Collection** (`connectToWholeCollection`): in the combined wanted list, standalone decks and normal
  collections are counted first; a Loose Collection card is added only if that card (print code or pass code) is not
  already wanted, except that a "don't remove" copy replaces the existing one. Loose collections do not propagate group
  changes to the OuicheList. They are shown in italics. They are created with "Add Loose Collection", named "New Loose
  Collection".
- **Normal Collection:** for each group of linked decks it counts the **maximum** copies across the decks of that group,
  not the sum; a card also listed by the collection takes the first copy.
- **Sections:** Main, Extra and Side lists; a section is shown in the tree only while not empty.
- **Deck rules enforced:** only the Main/Extra split (Fusion, Synchro, Xyz, Link cards go to Extra; Side accepts
  anything), applied by redirection on add/move/paste. **No limit is enforced or flagged** on copies per card, Main size
  or Extra size. Target (confirmed by you): violations are flagged, never blocked.
- **Order:** collections first, then standalone decks, each in file-listing order. Groups with several decks appear as
  "Group N".

## What the middle tree shows for a Collection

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

## OuicheList sync

- **Card-level edits** in a Deck or Collection (add, remove, move) update the OuicheList incrementally and refresh its
  view, but only once the OuicheList has been generated.
- **Structural edits** (create, rename, move, delete a deck or collection; add/remove an archetype; change Loose) do
  **not** update the OuicheList; it catches up at the next regeneration (the OuicheList tab rebuilds it the first time
  it is opened, or with its Generate buttons). **Not intended (confirmed by you):** creating, renaming, moving and
  deleting a Deck or Collection must update the OuicheList (code differs). Same for **adding/removing an archetype and
  changing Loose** (confirmed by you).

## Known defects found (not investigated)

- **Likely load failure, to verify at runtime:** a Collection card line with an artwork **and** a condition, rarity or
  tag (for example `123456,*2|NM|R`) is written by the app, but the reader splits at the comma and tries to read
  `2|NM|R` as a number, so loading would throw and the Collection would fail to load. High confidence from reading the
  code, not run.
- **Rename and delete only change memory:** renaming a Deck or Collection writes a *new* file at the next Save and
  leaves the old one; deleting one never removes its file, so it comes back at the next launch.
- **Linked-deck groups are split at load (high confidence, not run):** the writer groups the decks and separates groups
  with `##`, but the reader (`ThemeCollection`) calls `addDeck` for every deck line, and `addDeck` always creates a new
  one-deck group; each `##` adds an empty group. `A`, `B`, `##`, `C` is read back as `[A] [B] [] [C]`, so the "maximum
  per group" rule no longer applies after a reload.
- Load never reloads (flag never reset); Browse neither loads nor remembers; Save, Load and Export fail silently (log
  only).
- Generate HTML skips Collections and linked decks (`ThemeCollectionToHtml` is unused). Target (confirmed by you):
  export **everything** (collections, linked decks and standalone decks).
- Stub context-menu entries in the middle tree ("Add Deck", "Add archetype" on a Collection header, "Add" on the
  "Archetypes" header) do nothing; the working versions are in the navigation menu.
- The "Show condition / rarity" button looks on while the overlay is off.
- A `//TODO` for an error window exists in `OuicheListGenerationService`.

## Points to validate

1. **Rename and delete:** confirmed by you: renaming must rename the file and deleting must delete the file, following
   the user's action (not implemented today). **Timing (confirmed by you):** the file is renamed or deleted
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
   unsaved changes. Not implemented today (one-shot flag, no check, see the Load row).
4. Archetype popup **Cancel**: today the archetype name stays added with no cards. Intended (confirmed by you): Cancel
   **undoes the addition**, name included (code differs, to fix).
5. A card in "Cards not to add" counts as present for the missing-archetype check (confirmed by you, matches the code).
6. Missing-artwork check looks only at the Collection's own cards and its "Cards not to add", not at linked decks
   (confirmed by you, matches the code).
7. Structural edits (create, rename, move, delete) must be pushed to the OuicheList (confirmed by you); not implemented
   today. Archetype and Loose changes: also pushed (confirmed by you).
