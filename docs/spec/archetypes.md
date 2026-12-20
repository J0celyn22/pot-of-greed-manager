# Archetypes tab

Status: draft. `[CONFIRM]` = deduced from code, not yet confirmed by the owner.

## Role

Read-only browser of every archetype of the game, with the cards that belong to it. It is a reference tab: nothing is
edited or saved here.

## Header controls

| Control                      | Behavior (current code)                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                       |
|------------------------------|-----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| **Generate Archetype Lists** | Rebuilds the archetype lists from the **full card database** (not only owned cards) and writes static HTML pages to `<Output>/Archetypes/`: `Archetypes Menu.html` plus one page per archetype (previous/next links, one element per distinct card, full menu). Runs on the UI thread, no feedback in the UI, errors only logged. **Confirmed purpose: HTML export for browsing outside the app.** The button should probably be **renamed** to say so (e.g. an "Export ... to HTML" wording, in line with the export buttons of the OuicheList tab, see `ouichelist.md`); `[S4-22]` **Final name (confirmed by you): "Export Archetype Lists to HTML"** (today: "Generate Archetype Lists"). |

The tab has no FilterPane-specific controls beyond the shared ones.

## Navigation menu

- Flat list, one entry per archetype, in the order of `archetypes.json`. Rebuilt every time the tab is selected.
- Empty state: "No archetypes."
- Click: selects the archetype node in the main pane tree and scrolls to it (exact name match). It does not expand the
  node. **Confirmed: no expansion** (select and scroll only, as today).
- No highlight of the current archetype.

## Main pane

- One collapsed node per archetype; header shows the archetype name. No Rename / Sort / Clear buttons.
- Cards are always shown as a mosaic (no list mode).
- Order: database iteration order. No sub-sections, no counts, no sorting. **Confirmed target order:** the same as the
  right pane sort (main type, then subcategory, then name), in the tab **and** in the generated HTML pages. Not
  implemented today. `[S4-23]` **Confirmed by you: the order is fixed** (main type, subcategory, name); the right pane's
  sort buttons do **not** drive it. The order of the archetypes themselves stays that of `archetypes.json`.
- Empty state: "No archetypes available".
- The shared filter applies to every group. "Hide owned cards" has no effect here.
- **Current code:** no missing/owned marking on this tab (the set is always empty). **Confirmed target:** cards not
  owned in My Collection get the standard "missing" glow (white). Not implemented. **Confirmed: an owned-but-substandard
  copy is marked as in the OuicheList (red glow, warning on hover).** **Reference (confirmed by you):** an archetype
  card has no required condition, so "substandard" means a condition **below the default (Good)**; such an owned copy
  counts as insufficient. Rarity is not compared here. `[CONFIRM]` an owned copy with an unset condition (treated as
  Good, per your principle) is not marked: follows from that principle, not checked in code.

## Interactions

- Selection (click, Ctrl, range): works.
- Drag from an archetype card: allowed (add semantics) to Decks/Collections targets; the source is not modified
  (confirmed, as today). Drops onto the tab are rejected.
- Context menu: **none on this tab** in the code. **Confirmed target:** archetypes are read-only, no modification action
  is possible on this tab (so no Cut, Delete, Paste, Duplicate, Rename, Sort, Clear, drop). **Confirmed:** "Add to..."
  (adds a copy elsewhere, does not modify the archetype) and "Copy" **remain available** (context menu and Ctrl+C). Not
  implemented today: no context menu on this tab (only Ctrl+C works). `[S4-3]` The archetype-card menu (Add to..., Copy)
  already exists (`CardGridCellContextMenuBuilder.buildArchetypeCardContextMenu`) but `CardGridCell` shows it only on
  the Decks and Collections tab (Trello `RfDVJvGS`).
- Keyboard: Ctrl+C copies the selection; Esc clears; Ctrl+Tab switches tabs. Ctrl+S, Ctrl+X, Ctrl+D, Numpad and Enter do
  nothing here. Delete only clears the selection (and asks confirmation above 10 cards).

## Archetype data

- Names come from `archetypes.json` (YGOPRODeck API, English names), refreshed when stale.
- Membership of a card: case-insensitive match with one of the card's archetype names, **or** the English card name
  contains the archetype name. The name fallback only applies if the card already has a non-null archetype list.
  **Confirmed: the name fallback is wanted** (membership = the card's archetype list contains the name, or the English
  card name contains the archetype name). `[S4-24]` **Confirmed by you:** the name fallback applies to **all cards,
  including those with no archetype list**: a card whose English name contains an archetype name belongs to it (a game
  rule; English only, to avoid complexity; the fallback only exists to cover gaps in the downloaded database). Today: it
  applies only when the card already has a non-null archetype list (code differs).
- Computed at startup, again by "Generate Archetype Lists".
- The same lists feed the archetype entries in Decks and Collections (see decks-and-collections.md).

## Known defects (candidate Kanban tickets)

1. "Generate Archetype Lists" blocks the UI, gives no success/error message. **Confirmed target:** background execution
   with progress bar and Cancel, unless it lasts under about ten seconds (shared-layout.md).
2. Generation throws `IndexOutOfBoundsException` when there is exactly one archetype.
3. Missing-card glow against My Collection is not implemented on this tab (confirmed target).
4. Generating replaces the in-memory lists but does not refresh the tab.
5. Hard-coded relative path `src/main/resources/styles.css` (breaks outside the repo root). `[S4-54]` History (chantier
   E): the path dates from February 2025 (`3956f40`) and December 2025 (`38ed316`), after the January 2025 jar fixes
   (`dcf1be8`, `97d4c82`); `addresses.json` is **not** affected (it has a jar fallback, `resources/addresses.json`,
   since `97d4c82`). `[S4-1]` Found in four controllers, not only `ArchetypesController`: `DecksCollectionsController`,
   `OuicheListController` and `MyCollectionController` too (Trello `o6n4zEnA`).
6. `ARCHETYPE_MARKER` duplicated. `[S4-2]` Defined four times, not three: `DecksCollectionsController`,
   `CardGroupRegistry`, `ArchetypesController` and `CardTreeCell` (private) (Trello `o6n4zEnA`).
7. `[S4-51]` `SubListCreator.CreateArchetypeLists` (l.412-428) does not skip an empty archetype name: the HTML export
   (`ArchetypesListsToHtml`, l.41-43) would then create a page named `.html` and an empty menu entry (Trello `104Xutav`,
   in Done, commented). `[CONFIRM]` whether `archetypes.json` (API) ever contains an empty name: not checkable here.

## Points to validate

1. Should this tab mark owned/missing cards?
2. Context menu and keyboard actions to enable (Add to..., Copy).
3. Sorting and per-card counts.
4. Name-based membership fallback.
5. Purpose and location of the generated HTML.
