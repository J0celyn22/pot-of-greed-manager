# Pot of Greed Manager — Shared Layout

**Status: DRAFT, partial.** Window/header structure and per-tab controls are
verified against FXML and `SharedCollectionTab.java`. Everything under "Not yet
covered" is a follow-up pass.

## Window structure (confirmed from `SharedCollectionTab`)

Every tab is a `SharedCollectionTab`: `[left column | separator | display area]`.

**Left column**: the collapsible **card-detail pane** (`CardDetailPane`: shows the
selected card's details, including level/rank) stacked above the collapsible **navigation menu** (`NavigationItem` /
`NavigationMenu`; contents depend on the
active tab).

**Display area** (everything right of the left column), top to bottom:

1. **Header row** (fixed height 200px), one `HBox`:
    - Left third (fixed): tab-specific controls (table below).
    - Vertical separator.
    - Right two-thirds (grows): `FilterPane`. A **Camera** button on the
      FilterPane swaps `CardScannerPane` into this same slot (and back). While
      the scanner is shown the header row temporarily grows taller.
      `CardScannerPane` controls: Camera (choose device), Rapid Scan toggle,
      Close, a preview area with status text, a detection-feedback line, and
      buttons to pick between candidate cards. While the scanner is open the FilterPane is only detached (its values and
      the 5 pages are kept) and is put back on close; see "Card scanner" below.
    - Pressing Enter inside the FilterPane triggers the quick-add (see shortcuts).
2. Separator.
3. **Content row**: the **main pane** (`[S4-107]` confirmed by you, 19/12/2026: formerly called the "middle pane"; the
   name is the same in every spec file; tree view; grows to fill) | vertical
   separator | the **right pane** (fixed ~375px; its cards display is injected
   by `RealMainController.injectSharedRightPanel`).

*Implementation note:* `ThreePartTab` and `AllExistingCardsPane.fxml` (which my
first draft described as the body layout) are not used by the running app —
they're legacy; the real layout is the structure above.

## Right pane (inventory from `RealMainController`, `CardsListCell`, `CardsMosaicRowCell`, `CardSorter`)

Status: all `[CONFIRM]` unless stated. One shared FilterPane and one right pane are re-injected into each tab (the
filter state therefore persists across tabs). **Confirmed by you (27/12/2026), `[S4-D153]`:** filters are shared by all
tabs on purpose; there are no separate filters per tab (card `ZMmoJEG0`; card `QCTlUN2M` is abandoned).

- **Top bar:** `List`/`Mosaic` toggle, `Printed`/`Unique` toggle, then sort buttons `AZ`, `ATK↓`, `DEF↓`, `LVL↓`. Toggle
  labels show the mode you would switch *to*. Defaults: **Mosaic, Unique, sorted ATK↓**. `[S4-110]` **Confirmed by you (
  19/12/2026):** the view mode,
  Printed/Unique and the sort are **not remembered between launches**; the app starts on these defaults every time.
- **Unique** lists each card once (keyed by pass code); **Printed** lists every printing (keyed by print code).
  Printed/Unique also changes what the FilterPane "PrintCode" box matches (print code in Printed, **pass code** in
  Unique).
- **Mosaic cell:** image only (no name, code or price), cards in rows computed from the pane width. **List cell:**
  image, English name, and a code line (print code in Printed, pass code in Unique). No price anywhere in the right
  pane.
- **Sort:** one active button at a time (they replace each other, not combine). Clicking the active one flips its
  direction (AZ/ZA, ↓/↑); clicking another keeps that button's last direction. The order always starts with main type
  (Monster, Spell, Trap, other) then subcategory (Monsters: Normal, Effect, Ritual, Pendulum, Fusion, Synchro, Link,
  others such as Xyz last; Spells: Normal, Continuous, Quick-Play, Equip, Field, Ritual; Traps: Normal, Continuous,
  Counter), **then** the chosen key. ATK/DEF only order monsters (spells/traps by name). LVL uses level, rank for Xyz,
  link value for Link. AZ tie-breaks (level, ATK) do not reverse for ZA. **Confirmed by you:** Xyz last among monsters
  is intended. The type-then-subcategory grouping does **not** have to be always applied first: an **extra button** may
  be added so both versions can be displayed (grouped by type then subcategory, or sorted directly by the chosen key).
  Not implemented today (the grouping is fixed). `[S4-40]` **Confirmed by you:** the extra button is a **toggle button
  in the right pane**; **default = grouped by type then subcategory**. `[CONFIRM]` that the full sort-button list (4
  buttons) is complete.
- **Selection:** click / Ctrl+click / Shift+click (range over the displayed order), selection border `#cdfc04`. Clicking
  empty space clears the selection. No double-click action.
- **Drag:** from the right pane, drag = move-style add; dragging a selected card drags the whole right-pane selection
  (see "Drag and drop" in the main pane section).
- **Hover (Mosaic only):** popup with "Print code", "Passcode", "Konami ID", then EN/FR/JA names; "(no data)" if none.
  No hover in List mode.
- **Context menu:** My Collection and Decks and Collections only: "Add to..." (lazy destinations) and "Copy" (copies
  bare cards). No menu on the other tabs. In **Mosaic mode on My Collection, "Copy" is missing** (List mode has it).
  **Confirmed by you:** both display modes (List and Mosaic) offer the same items, "Copy" and "Add to..." included
  (Mosaic on My Collection lacks "Copy" today: code differs). `[S4-42]` **Confirmed by you:** "Add to..." is **also
  offered on main-pane cards of My Collection**; it adds **one copy of the card, without condition or rarity**, to a
  Deck or Collection (not implemented today: the per-tab table shows "Add to..." only on Archetypes, code differs).
- **Dropping a main-pane card on a right-pane card removes it** from the collection/decks
  (RightPaneRemovalDropTarget). It is installed on the card cells only (not on empty space), on whatever tab the drag
  started from. OuicheList copies are mapped to the real Deck/Collection card and removed there. **Confirmed by you:**
  intended on **My Collection**, **Decks and Collections** and the **OuicheList** (on the OuicheList, the drop removes
  the real Deck/Collection card, with the relevant updates to Decks and Collections and to the OuicheList).
  **Exception:** cards in a Collection's **archetype groups** cannot be removed this way, since archetype lists are
  immutable. Dropping on empty space does nothing. `[S4-43]` **Confirmed by you:** the archetype exception shows a
  **rejected drop cursor** (no removal); on **Friend's and Shop's** the drop removal does **not exist** (those tabs stay
  read-only for it).
- **Lazy loading, confirmed target (`[S4-108]`, confirmed by you, 19/12/2026):** card images load **as their cell
  becomes
  visible or comes near the visible area**, and are **unloaded when the cell is no longer visible or is too far from
  the visible area**. Loading and unloading **never freeze the interface**. It applies to the right pane (all existing
  cards) in both List and Mosaic modes, and to the main pane (see "Lazy loading" in the main pane section). Not
  discussed, so left to the implementation (`[CONFIRM]` if it matters): how far "near" is, the cache size, a debounce of
  the filter, and whether Mosaic rows reflow when the pane is resized. **Today (right pane): not implemented.** Every
  filter change copies, filters, sorts and rebuilds the whole list on the
  UI thread, with no pagination, no cap and no debounce (a rebuild per keystroke). Only JavaFX's cell recycling limits
  how
  many cells exist. Images are loaded on the UI thread (cache: LRU sized from the JVM heap). Mosaic rows are computed
  once per rebuild and **do not reflow on resize**.
- Switching tab does not refresh the right list (shared filter, so it stays as it was).

## Per-tab header controls (confirmed via code; default states from comments)

| Tab                   | Controls                                                                                                                                                                                                                                                                                                                   |
|-----------------------|----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| My Collection         | file path field; Browse; Load; Generate HTML; **Save** (also Ctrl+S); toggles: Mark incomplete cards, Mark unsorted cards (both **on** at startup, confirmed by you), Show condition / rarity (**on by default**, confirmed by you; the code still starts it off, which was the earlier intent, not a bug: code to update) |
| Decks and Collections | directory field; Browse; Load; Generate HTML; **Save**; toggles: Hide archetypes & exceptions (off), Show condition / rarity (on)                                                                                                                                                                                          |
| OuicheList            | Generate OuicheList – Decks and Collections; **Save**; Generate OuicheList – Type of cards; Generate All Lists; Compact↔Detailed toggle; Mosaic↔List toggle; toggles: Hide owned cards (off), Show condition / rarity (on)                                                                                                 |
| Archetypes            | Generate Archetype Lists                                                                                                                                                                                                                                                                                                   |
| Friend's Collection   | third-party file field + Browse + Load; OuicheList field + Browse + Load; Generate list; Save                                                                                                                                                                                                                              |
| Shop's Collection     | Max price (default 0.30 €); UltraJeux; CardMarket; CardMarketSeller dropdown                                                                                                                                                                                                                                               |

### Marking toggles (My Collection)

- **Mark incomplete cards** — two severity levels, both shown only while this
  toggle is on (confirmed by you; you'd assumed the red one was always shown,
  but are fine with it being gated by the toggle):
    - **White** — condition or rarity not set (glow colour confirmed by you) (tooltip: "This card is missing
      its condition or rarity.")
    - **Red** — no print code, which is worse because the edition is unknown (tooltip: "This card has no print code —
      the edition is unknown.")
- Highlighting also propagates up: Boxes and categories in the navigation menu
  that contain flagged cards are highlighted, with a tooltip explaining why ("contains cards without a print code",
  "...with no condition or rarity set").
- **Mark unsorted cards** — highlights cards that need moving. The rules are
  non-trivial (several "reasons", including "a better copy of this card exists
  outside the deck/collection-named category it's in") and live in
  `CardSortingRules` / `CardQualityService`. Extracted into `my-collection.md`
  ("Mark unsorted cards — current rules") for your review.

This is the inventory, not the behavior spec — what each control does and what
the user should see still needs writing, control by control.

## Card context menu (labels and structure confirmed via code)

Right-clicking a card offers: **Sort card** (submenu, My Collection), **Move
to...** (submenu), **Add to...** (submenu), Copy, Cut, Paste, Edit Card,
Remove. Which items appear on which tab is superseded by the target described in "Target: buttons replace context menus"
(context menus are to be replaced by buttons); the per-tab table below stays the inventory of today. Submenus load
lazily and
show "Loading...", "No proposals", "No card selected" or "Error building
proposals" when appropriate.

**Sort card** proposes, in three groups separated by lines:

1. **Decks and Collections** destinations for the card.
2. **Type-of-cards Box** destinations — sorting categories by card type (e.g. Normal Monsters, Fusion, Synchro, Xyz,
   Link, Pendulum, Ritual,
   Continuous Spells, Quick-Play, Field, Main Deck, Extra Deck...). Mechanism (confirmed in code): the card's properties
   are mapped to hard-coded French
   category names (e.g. a Fusion card → "Monstres Fusion", Normal → "Monstres
   Normaux"), which are then matched against categories of those exact names in
   your collection. So the names are fixed in code and your collection's
   categories must use them. **Target (confirmed by you):** these names depend
   on the app language, so long-term they move out of the code into a language
   file. Today they are hard-coded French.
3. **Swap** proposals — swap this card with another **owned copy of the same
   card**. In Decks and Collections: every owned copy is offered; orange marks a
   strict quality improvement over the clicked one. In My Collection: orange
   marks a candidate that sits in a deck-named group and for which the clicked
   copy would be an upgrade.

Sort card proposals that rest on a name (a category named after a Deck or Collection, the type categories) use an
exact name, sub-Boxes included, resolved when the menu is built.

### Target: buttons replace context menus; right-click becomes a quick move

**Confirmed by you, long-term target, not implemented:**

- **Card context menus are replaced by buttons in the detail area** (left column, `CardDetailPane`). The actions of
  today's card context menu (Add to..., Move to..., Copy, Cut, Paste, Edit Card, Remove, ...) become buttons there.
- **Navigation-menu context menus are replaced by buttons in the interface** (the actions of today's navigation
  right-click menus).
- This **frees the right-click** for one specific quick action, modeled on Master Duel: **from the main pane,
  right-click removes the clicked card; from the right pane, right-click adds the clicked card to the list currently
  being edited.**
- This also settles the OuicheList and Archetypes gap: they have no card context menu today; the same buttons will serve
  them where an action applies (see `ouichelist.md`, point 5, and `archetypes.md`).
- **"The list currently being edited" = the group (section) selected or last clicked in the main-pane tree**
  (confirmed by you).
- **Tabs with the right-click quick move (confirmed by you): My Collection, Decks and Collections and the OuicheList**
  (on the OuicheList, removal acts on the real Deck/Collection); **not Archetypes** (read-only, see `archetypes.md`).
  `[CONFIRM]` whether the buttons act on the current selection, and the transition (context menus kept until the buttons
  exist).
- **Candidate Kanban tickets** (to review in the Kanban conversation, nothing written to Trello): (1) card action
  buttons in the detail area; (2) navigation-menu action buttons; (3) right-click quick move (main pane removes, right
  pane adds); (4) remove the context menus once (1) and (2) are in place.

## Keyboard shortcuts (confirmed via `KeyboardShortcutHandler`)

| Shortcut                   | Behavior                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                              |
|----------------------------|-----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Ctrl+S                     | Save the current tab's data (My Collection, Decks and Collections, OuicheList). Does nothing on Archetypes / Friend's / Shop's. Works even in a text field. **Confirmed target:** on Friend's, Ctrl+S saves the result, like the Save button (see `friends-and-shops.md`).                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                            |
| Ctrl+Shift+S               | Save everything with unsaved changes.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                 |
| Ctrl+Tab / Ctrl+Shift+Tab  | Next / previous tab, wrapping. Works even in a text field.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                            |
| Esc                        | Clear the card selection (not the clipboard).                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                         |
| Delete                     | Main-pane selection only. Asks "Delete N cards?" **only above 10 cards**. My Collection and Decks and Collections remove the selected copies (by identity) and update the OuicheList. After deleting a single card, the selection jumps to another copy of the same card (matching card instance, then passcode, printcode, Konami ID; the **last** match in tree order wins). On the OuicheList tab nothing is removed but the selection is cleared. **Confirmed by you:** the jump to another copy of the same card is **intended on Decks and Collections and on the OuicheList**. On **My Collection it must not happen**: after a deletion **nothing is selected** (the jump costs time there). **Exception:** if the add marker (the insertion point for the next card to add) was on the deleted card because it was the **last card added**, the marker moves to the **previous card** (whether or not it is the same card), so the next added card takes the place of the one just deleted. Not implemented for My Collection today (code differs). `[CONFIRM]` "add marker" = the last-clicked/last-added card used as the quick-add and paste destination. |
| Ctrl+C                     | Main pane: copies the selected copies as snapshots (condition, rarity, tags, artwork choice kept). Right pane: copies bare cards. Same on all tabs; no archetype-group check (the context menu has one).                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                              |
| Ctrl+X                     | Main-pane selection only: copy, then delete (same >10 confirmation; if cancelled the clipboard stays filled).                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                         |
| Ctrl+D                     | Main-pane selection only: inserts one extra copy (metadata kept) right after each selected card; selection moves to the duplicates.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                   |
| Ctrl+V                     | Runs whenever the clipboard is non-empty, on any tab. Destination, first match wins: (1) after the last selected main-pane card (pasted as a contiguous run, metadata kept); (2) after the last main-pane card clicked; (3) into the last-clicked navigation entry (no tab check). Nothing happens, silently, if none applies.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                        |
| Numpad 1–9                 | My Collection and Decks and Collections only (key is consumed on every tab). Adds N copies of each selected right-pane card (or of the single displayed card if exactly one is shown). New copies have no condition/rarity. Destination, first match wins: (1) after the last selected / last clicked main-pane card; (2) last-clicked navigation entry if its type matches the tab (Box or Category on My Collection; Deck or Collection on Decks and Collections); (3) after the last card of the active tree; (4) the last non-empty nav group found by breadth-first search. Silent if nothing found.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                             |
| Enter (in the filter pane) | My Collection and Decks and Collections only: adds **one** copy of the card shown, only if exactly one card is displayed (ignores selection). Enter is swallowed in the filter pane on every tab. Same destination rules as Numpad.                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                   |

Text fields: all shortcuts except Ctrl+S, Ctrl+Shift+S and Ctrl+Tab are ignored while a text field has focus (Enter in
the filter pane is the exception: it has its own handler).

Open points (resolved ones are marked as confirmed):

- Ctrl+V / Numpad destination priority "last clicked card first, then last-clicked navigation entry" is confirmed by
  you. **Confirmed by you:** the clipboard is **shared** between tabs and its **origin is not checked**; what is checked
  is the **type of data** it holds, and the paste is done accordingly: if it holds `Card` data where a `CardElement` is
  needed (or the reverse), it is **converted**, with **popups to complete the missing elements**. A **confirmation
  popup** is shown before validating the paste **only when a conversion or completion is needed**. The **destination**
  navigation entry (rule 3 of Ctrl+V) is **ignored if it does not belong to the visible tab**, as Numpad already does
  (so Ctrl+V does get a tab check on the entry; code differs today). Not implemented today (conversion, popups).
- **Confirmed by you:** on My Collection, quick-add and paste of a card **without a print code** open the Edit Card
  popup, **like drops do** (today they never do: code differs).
- Quick-add / paste into a Deck nav entry puts Extra Deck cards in Extra and everything else in Main. Confirmed by you:
  targeting a deck by name only ever means Main or Extra; moving a card to Side must remain possible manually (no known
  bug).
- **Decks hold bare cards; Collections hold target condition/rarity** (confirmed by you; code agrees: a Deck file stores
  only pass codes, a Collection file stores `passcode|condition|rarity|tags`). A Deck is not a physical card, so it has
  no condition; in memory its lists are `CardElement`s but the extra fields are never saved. In a Collection, an unset
  condition counts as the default "Good" when matching owned copies, and an unset rarity means "any rarity" (**Confirmed
  by you:** unset condition = Good, unset rarity = any rarity; both are the intended target).
- Paste into a **Deck** nav entry therefore correctly drops condition/rarity/tags (not a bug). Paste into a
  **Collection** nav entry also drops them today (`[S4-52]` history, chantier E: pasting into a Collection or a Deck has
  kept only `getCard()` since before the 29/06/2026 code move (commit `6b2cf21`), with an original comment in
  `RealMainController`; it is **not a regression**, and the copy side, `CardElement(CardElement)` l.120-132, keeps every
  parameter); confirmed by you: pasting a copy into a Collection should open an Edit Card popup like My Collection's,
  **prefilled** with the copied condition/rarity/tags, to be validated (not implemented today).
- After-element insertion in a Main/Extra section redirects incompatible cards to the sibling section (appended). If the
  sibling is not found those cards are silently dropped.
- Paste is allowed on the OuicheList tab (no tab guard), Delete/Cut/Duplicate too; only Delete is a no-op there.

**Keyboard vs context menu** (the two paths differ):

|        | Keyboard                       | Context menu                                                                                                                                          |
|--------|--------------------------------|-------------------------------------------------------------------------------------------------------------------------------------------------------|
| Copy   | whole selection                | clicked card (whole selection if it contains the clicked one); archetype groups copy bare cards                                                       |
| Cut    | by identity, confirms above 10 | Decks: by *card* not copy (can remove another copy); no confirmation                                                                                  |
| Paste  | see Ctrl+V                     | always after the clicked card. My Collection: no OuicheList notification, no Main/Extra redirect. Decks: metadata dropped, no OuicheList notification |
| Remove | —                              | My Collection: no confirmation                                                                                                                        |

The missing OuicheList notification on context-menu paste (My Collection and Decks) is a **bug** (confirmed by you).
**Confirmed by you, to align the context menu on the keyboard:** Cut via the Decks context menu works **by exact copy (
identity)**, with the **confirmation above 10 cards**; Remove via the My Collection context menu **asks confirmation
above 10 cards**, like Delete (code differs for both). `[S4-46]` **Copy (confirmed by you): the context menu keeps its
behavior** (the clicked card; the whole selection if it contains the clicked card), unlike the keyboard (whole
selection). **Paste (confirmed by you, `[S4-49]`):** the context-menu Paste **keeps pasting after the clicked card**.
`[CONFIRM]` the remaining difference: archetype groups copy bare cards.

## Navigation menu (inventory from the nav builders and populators)

Every behavior below is `[CONFIRM]` unless stated. OuicheList and Archetypes entries have **no right-click menu**.

### What each tab's menu contains

| Tab                   | Nodes                                                                                                                                                                                           |
|-----------------------|-------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| My Collection         | Box (top), sub-Box (one level shown), Category. Sub-boxes of sub-boxes are never rendered. Categories whose name is empty are skipped.                                                          |
| Decks and Collections | Collections (Global Collections shown in italics), their linked Decks, then standalone Decks. Deck sections (Main/Extra/Side) and a collection's "Archetypes" section are **not** menu entries. |
| OuicheList            | Only collections / decks that have missing cards, always highlighted ("This collection has missing cards." / "This deck has missing cards.").                                                   |
| Archetypes            | Flat list of archetype names; "No archetypes." when empty.                                                                                                                                      |

- **Labels:** Decks and Collections prefixes unsaved items with "* " and shows collections in bold. My Collection has no
  dirty mark and no count.
- **Highlight** (label colour `#cdfc04`, orange hover popup with the reason):
    - My Collection: first match of no print code → no condition/rarity → unsorted (the first two only when Mark
      incomplete is on, the third when Mark unsorted is on). Messages: "This box|category contains cards without a print
      code." / "...with no condition or rarity set." / "This box|category contains unsorted cards." A highlighted child
      also highlights its parent box (parent shows the child's message) unless already highlighted.
    - Decks and Collections: collections only, for missing archetype cards and/or missing artworks ("This collection
      contains missing archetype cards." / "...cards with missing artwork variants."). Decks are never highlighted.
- Entries with children show a triangle. My Collection and OuicheList stay expanded; Decks and Collections remembers
  expansion (default collapsed).
- **Click:** selects/scrolls to the matching node in the main pane tree and records it as the "last clicked navigation
  entry" (used by Ctrl+V and quick-add). No double-click action.
- **Exact target (confirmed by you, `[S4-D148]`):** navigation clicks and Move to... act on the exact object chosen,
  never on the first object with the same name. A navigation click on My Collection, Decks and Collections and
  OuicheList selects the node holding that object (`NavigationHelper.navigateToData`). Archetypes are still looked
  up by name, their names being unique.

### Right-click menus (My Collection)

| Node          | Items                                                                           |
|---------------|---------------------------------------------------------------------------------|
| Box / sub-Box | Move to..., Add Box in, Add Box after, Add Category, Rename, Paste, ───, Remove |
| Category      | Move to..., Add Category, Rename, Paste, ───, Remove                            |
| Empty area    | Add Box                                                                         |

- **Add Box in**: appends a "New Box" sub-box. **Add Box after**: sibling after this box. **Add Category**: on a box,
  appended to it; on a category, inserted after it. New items immediately open an inline rename.
- **Move to...** (box): every other box and sub-box (not itself or its descendants), shown as "Box" / "Box / Sub"; "No
  Box (top level)" only for a sub-box; disabled "No other boxes" if none. **Move to...** (category): each box
  (appended), "Box / Category" (inserted after that category), sub-boxes (by bare name).
- **Paste**: visible only when the clipboard is non-empty; into a box → its default group; into a category → that
  category.
- **Remove**: confirmation only if non-empty ("Do you really want to remove this Box/Category?"); **deletes everything
  inside it** (no relocation), sub-boxes included (confirmed by you).

### Right-click menus (Decks and Collections)

| Node                           | Items                                                                                                      |
|--------------------------------|------------------------------------------------------------------------------------------------------------|
| Collection / Global Collection | Add Collection, Add Global Collection, Add Deck, Add archetype ▸, Rename, Paste, ───, Remove               |
| Linked Deck                    | Move to..., Add Collection, Add Global Collection, Add Deck, Rename, Paste, ───, Remove                    |
| Standalone Deck                | Move to..., Add Collection, Add Global Collection, Add Deck, Create Collection, Rename, Paste, ───, Remove |
| Empty area                     | Add Collection, Add Global Collection, Add Deck                                                            |

- Collections have **no Move to...**. Add Collection / Add Global Collection on a collection inserts after it; on a deck
  they append at the end of the list. A Global Collection is a collection with the Global flag (`isGlobal()`, `[S4-82]`,
  renamed from Loose,
  entries "Add Global Collection"). Target: every Collection gets an entry to
  make it Global or not Global (see `decks-and-collections.md`, "Global Collections").
- **Add archetype** lists archetypes not yet on the collection, ordered: name contained in the collection name first
  (bold), then by how many of the collection's cards are in the archetype; entries read "Name (n)". Placeholders "No
  archetypes available" / "All archetypes already added". Picking one adds it and opens the archetype card-selection
  popup.
- **Add Deck** on a collection creates a new deck in it; on a linked deck, a new deck group after its group; on a
  standalone deck, a standalone deck after it.
- **Create Collection** (standalone deck): makes a collection named after the deck and moves the deck into it.
- **Move to...** (deck): "{Collection} / Deck group N", "{Collection} / New Deck group", and "No Collection" (linked
  decks only → becomes standalone).
- **Paste**: into a collection → its own cards; into a deck → **Main Deck only**.
- **Remove**: confirmation only if non-empty ("Do you really want to remove this Collection/Deck?"); removes the
  collection **with its decks**.

### Drag and drop (navigation entries)

- **Drag sources:** Box, sub-Box, Category, Deck. Collections, archetype and OuicheList entries cannot be dragged.
  Collections cannot be reordered.
- **Drop zones:** Box rows are split 15 % before / 70 % into / 15 % after; every other row 30 / 40 / 30. Yellow border =
  before/after, purple background = into. Each box also has an 8 px footer drop strip.
- **Card drops** (from either pane) onto any entry go through the same path as Paste.

| Dragged  | Dropped on            | Result                                                                                              |
|----------|-----------------------|-----------------------------------------------------------------------------------------------------|
| Box      | Box before/after      | Reorder (only two levels searched)                                                                  |
| Box      | Box into              | Becomes sub-box (refused if target is its own descendant)                                           |
| Box      | Category              | Nested in that category's parent box, whatever the position                                         |
| Category | Category              | Before: insert before; after/into: insert after (works across boxes)                                |
| Category | Box                   | Appended to the box (no-op if already in it, so cannot be moved to the end of its own box this way) |
| Deck     | Deck                  | Before: before; after/into: after, in the target's group or standalone list                         |
| Deck     | Collection (any zone) | New single-deck group at the end of the collection                                                  |
| Deck     | Deck-group separator  | New group at that index                                                                             |
| other    |                       | Ignored                                                                                             |

- Moving a box into a sub-box can create a third level that the menu cannot render. The collection drop indicator can
  show before/after although the drop is always "into".
- **Dirty handling:** My Collection drops mark My Collection dirty. Decks drops mark source and destination collections
  dirty; a standalone deck moved into a collection, or out of one, may leave one side unmarked.

### Known defects found (not investigated)

- Dead code: `NavigationItem.highlighted` is never set; `NavigationDragDrop.moveBoxToTopLevel` / `moveDeckToStandalone`
  unused (menus have duplicates); first `setOnLabelClicked` calls for collections are overwritten; a stray first set of
  drop handlers is overwritten by the second.
- Paste-visibility listeners are added on every menu build and never removed.
- "Deck group N" numbering in Move to... can disagree with what the nav displays (empty units skipped); removing a deck
  can shift the chosen index. `[S4-9]` Not found on re-reading: the tree (`DecksCollectionsController`) and the Move
  to... menu (`DecksNavMenuBuilder`) both use the same per-collection `unitIndex`, incremented for every unit including
  empty ones. The "removing a deck shifts the index" part was not checked.

## FilterPane (inventory from `FilterPane`, `CardFilterMatcher`, `CardGroupRegistry`)

Status: all `[CONFIRM]` unless stated.

- **Widgets:** Category (All/Monster/Spell/Trap) → Subtype (depends on category; **multi-select only for Monster**,
  plain click toggles and keeps the popup open, Shift+click selects one and closes; Spell/Trap single-select),
  Attribute, Type, "Multiple artworks" toggle, Lv/Rank/Link, Scale, "Link markers" (3×3 popup of the 8 directions), ATK,
  DEF, Archetype (editable, case-insensitive substring narrowing), Tags, Name, PrintCode (autocomplete on set prefix,
  max 12), PassCode, Konami ID, Effect, Genesys Points, Year, Word Count, Price, Pack, State, Rarity, page buttons 1–5,
  and the Camera button. Defaults: every combo "(All)", every text box empty.
- **Pages:** five independent filter pages, all disabled at start. Editing any field enables the current page. Within a
  page all non-empty criteria are ANDed; **a card must pass every enabled page (AND between pages)**. Each page has two
  corner flags saying whether it applies to the **main** pane and/or the **right** pane (defaults: page 1 right only,
  page 2 main only, page 3 both, pages 4–5 neither). Buttons: page enable toggle (keeps values), "Disable all" (keeps
  values), "Active" resets the current page, "All" resets all five. **Confirmed by you:** the page semantics (AND
  between pages, per-page main/right flags) and the defaults are intended as they are. Known defect kept: the "Clear"
  text beside the buttons does nothing.
- **Text matching:** case-insensitive substring, **not accent-insensitive**. Name matches EN, FR or JA. Effect matches
  the card text. Archetype is an exact (case-insensitive) name. Tags: comma-separated tokens, a card passes if **any**
  token is a substring of any of the copy's tags (OR).
- **Numbers (ATK, DEF, Lv/Rank/Link, Scale, Word Count):** exact integer or inclusive range `a-b`; no operators.
  Unparseable text matches everything. Price: exact or range, `,` accepted as decimal point. Lv/Rank/Link matches level,
  rank or link value. Subtype (multi): the card must have **all** selected subtypes. Link markers: the card must have
  **all** selected. For Spell/Trap, the monster-only criteria are skipped.
- **Not implemented:** **Year, Genesys Points, Pack, State and Rarity filter nothing** (the widgets save/load per page
  but the matcher never reads them; Pack/State/Rarity lists contain only "(All)"). Confirmed by you: they are **planned
  and must be implemented** (not implemented today). `[S4-36]` **Values and scope (confirmed by you):** **Pack**
  values = the sets of the database; **State** = the condition scale; **Rarity** = every rarity of `CardRarity`.
  **State** applies to the **main pane only** (a database card in the right pane has no condition). **Rarity** also
  applies to the **main pane only for now**; it can reach the right pane once the database defines the rarities
  available in each edition (if the database is refined enough). **Pack** applies to **both panes**, since the print
  code tells which set a card comes from. **Genesys Points** = the card's Genesys cost, same syntax as the number fields
  (exact or `a-b`). Today: `Card` and `Database` hold no Genesys or year field (`[CONFIRM]` the data source for both).
  **Year** = the year of the card's **first release, all editions** (confirmed by you, `[S4-48]`). `[S4-47]` **Drag a
  card onto a filter field (confirmed by you, Trello `YrEfww6S`):** the touched field takes the card's corresponding
  value, if available; one drop per field (no single drop zone); the existing value is **replaced**; a drop of **several
  cards is refused**. Not implemented today: `FilterPane` has no drop handler. `[CONFIRM]` field with no value on the
  card, list-valued fields (Archetype), drag sources, immediate filtering.
- **Main vs right:** every criterion applies to both panes (per page flags), except **Tags, which only applies to the
  main pane**. In the main pane, filtering hides individual cards; group headers are probably still shown for empty
  groups (not confirmed at runtime). "Hide owned cards" is applied independently of the FilterPane. The OuicheList
  compact view uses the same filter on both of its sections.
- **Refresh quirks:** choosing "Link markers" or a PrintCode suggestion refreshes only the right pane (main pane
  updates at the next change). Scale is not greyed out for non-Pendulum categories although the code comment says so.
- Enter in the FilterPane is the quick-add described in the shortcuts table; it is swallowed on every tab.

## Card detail pane (left column, inventory from `CardDetailPane`)

- Header button "▼ Card Detail" / "▶ Card Detail" collapses it (starts expanded, collapse state not remembered). Updates
  on every selection change (main or right), not on hover.
- **Image resolution follows the zoom (`[S4-109]`, confirmed by you, 19/12/2026):** the image shown is decoded at a size
  that adapts to the zoom level (main grid Ctrl+scroll, card detail pane), so a zoomed card is sharp and not a stretched
  thumbnail. If a blurry zoom shows up again it is a regression, not the intended behavior. Verified in code
  (19/12/2026):
  `CardImageResolution` quantizes the decode width into tiers, and the detail pane loads a single card at the requested
  height; not verified at runtime (needs your build).
- **Nothing selected:** "No card selected".
- **One card:** names ("EN:", "FR:", "JA:" rows, empty ones omitted), image (click = full-screen view, Esc/click outside
  closes), RARITY and COND. (only for a main-pane copy, absent for a database card), WORDS, and for monsters LEVEL /
  RANK (Xyz; today it falls back to level when rank is empty, target: rank filled at load for Xyz, no fallback, see
  `overview.md`) / LINK (hidden when 0), then the effect text. **Attribute, type line, scale, ATK/DEF, archetype, price,
  print codes and owned counts are not shown.** **Confirmed by you, target for the detail pane:** add **price**, **owned
  quantities** and the **PrintCode**. If the **image fails to load**, show **attribute, type, scale and ATK/DEF** in its
  place. If there is **enough room**, alongside the buttons that replace the context menus (see "Target: buttons replace
  context menus"), the **Edit Card fields** can be shown **inline when a single card is selected**, in place of the Edit
  button (artwork excepted: it gets a button). Details to be settled at implementation, with the spec corrected in
  parallel. `[S4-38]` **Confirmed by you:** when the image loads, **only the fields listed above are shown** (attribute,
  type line, scale, ATK/DEF and archetype stay hidden; they appear only in place of a failed image). `[CONFIRM]` the
  exact layout, to be settled at implementation.
- **Several cards:** "n cards", an image grid, RARITY/COND. from the first selected copy only, and word-count min–max
  and average. No names, no text.
- **Buttons (main-pane selection only, tabs My Collection / Decks and Collections / OuicheList):** `-1` (delete
  selection), `+1` (duplicate), `↑3` (complete to three), and "✏ Edit" for a single card. In a multi-selection of copies
  the detail pane lists one tile per copy.

## Card scanner (inventory from `CardScannerPane`, `CardScannerCoordinator`)

- **Availability:** Camera button enabled on My Collection, Decks and Collections, OuicheList; disabled on Archetypes,
  Friend's, Shop's. Changing tab closes the scanner.
- **Adding is implemented on My Collection only.** On Decks and Collections / OuicheList the scanner runs OCR but only
  shows "Detected: <name> — scanning to add isn't wired up for this tab yet" (and the multiple-printings / artworks
  variants). Code comment: the design for those tabs is an open question. **Target (confirmed by you), not implemented
  today:** on Decks and Collections, a scanned card can be added to a Deck or Collection; on the OuicheList tab,
  scanning tells you whether the scanned card is wanted (same as the mobile app). `[S4-37]` **Confirmed by you:** on
  Decks and Collections the card goes to the **group selected or last clicked in the main-pane tree** (same
  destination rules as the Numpad quick-add); on the OuicheList, **"wanted" = at least one slot MISSING or
  OWNED_SUBSTANDARD** (not yet owned at the required quality).
- **Where a scanned card goes:** My Collection, same destination rules as Numpad quick-add (after last selected/clicked
  card → last-clicked nav entry → end of tree → last group). Always 1 copy, no condition/rarity; feedback "Added: <name>
  ". No OuicheList verification.
- **Ambiguity:** several printings → one button per print code ("Multiple printings detected for X — choose a printCode
  to add"); several artworks → an artwork gallery in the right pane with a "Cancel" button and a sound ("choose a
  printCode and an artwork to add"). Ctrl/Cmd+click only selects; selection stays highlighted so further clicks add more
  copies. A different card is ignored for 5 s while a multi-artwork gallery is open.
- **Rapid Scan:** toggle that crops OCR to the print-code corner and skips name matching; state persists across opens.
- **Lock / debounce:** a card is added only when the detection locks (500 ms), then full matching pauses 1 s unless the
  OCR text changes.
- **While open:** the FilterPane is detached (values and pages kept) and restored on close; the header row grows to 2.5×
  its height. "Mark incomplete" and "Mark unsorted" are switched off while scanning and restored on close unless you
  clicked them meanwhile. The Camera menu ("Camera N") choice is kept until restart.
- **Requirements on the user's machine:** `python` on the PATH, `python/card_scanner_bridge.py`, `opencv-python` and
  `rapidocr`, plus a webcam. Error messages mention `python/requirements.txt`, which is **not in the repo**. No OS
  camera-permission-specific message exists.
- Stale comment: `RealMainController` says scanned cards glow as a "just added" cue; no such code was found.

## Main pane (inventory from `CardTreeCell`, `CardGridCell`, `SelectionManager`, `CardClipboard`, `DragDropManager`, `CardMoveHandler`, `CardGroupRegistry`)

Status: inventory of what the code does. Every behavior below is `[CONFIRM]` unless
you have already confirmed it elsewhere in this spec.

### Rows in the tree

The tree is built from `TreeItem`s; each is rendered by `CardTreeCell` according to its data.

| Row                         | What it shows                                                                                                                                                                                                                                       |
|-----------------------------|-----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Collection header           | Name. D&C tab: "✎ Rename", "💾 Save", right-click menu ("Add Deck", "Add archetype"). OuicheList tab: name + stats label. Other tabs: name only.                                                                                                   |
| Box header                  | Name. My Collection tab: "✎ Rename". Other tabs: name only.                                                                                                                                                                                        |
| Deck header                 | Name. D&C tab: "⇅ Sort", "✎ Rename", "💾 Save", "🗑 Clear". OuicheList tab: name + stats label. Other tabs: name only.                                                                                                                             |
| "Archetypes" section header | Label; D&C tab: right-click "Add".                                                                                                                                                                                                                  |
| Cards group header          | Triangle (▼ / ▶) + name. My Collection (non-archetype): "✎ Rename". D&C, only for groups named exactly "Cards" or "Cards not to add": "⇅ Sort", "🗑 Clear". Archetype groups (`[ARCHETYPE]` prefix, prefix hidden): D&C right-click "Remove" only. |
| Card cells                  | Mosaic grid (default) of card images; on the OuicheList tab in Detailed mode, a list of bordered rows instead (see below).                                                                                                                          |

- **Sort** (deck/group): sorts the cards with `CardElementSorter`. **Clear**: asks for confirmation if the list is not
  empty, then empties it and notifies the OuicheList. **Rename**: inline popup, Enter confirms, Esc cancels, empty name
  ignored. **Save** (collection/deck): saves that single item.
- **Stats label** (OuicheList titles): `(missing/total - missingPrice€/totalPrice€ - owned%)`. A card counts as missing
  unless its status is OWNED (so OWNED_SUBSTANDARD counts as missing). Price missing or unparsable counts as 0. For a
  collection, the cards are those of every linked deck plus the collection's own cards.
- **OuicheList Detailed (list) mode**: one row per card: 40×58 thumbnail (grayscale if owned), EN name (grey if owned),
  border white or red `#FF3333` for OWNED_SUBSTANDARD, plus "Required condition: …" / "Required rarity: …" in orange
  when set.
- **Collapse**: the ▼/▶ triangle on a group header only hides/shows that group's grid. It does not use the tree's own
  expand state and is not remembered: every rebuild expands the group again.
- **Lazy loading, confirmed target (`[S4-108]`):** same rule as the right pane (images load when visible or near, unload
  when too far, no freeze). You say the main pane already does something similar but "does not work perfectly".
  **Today (re-checked in code on `master` at `ce422c8`, 27/12/2026): not active.** `[S4-D154]` Viewport-gated loading
  was rolled back (commit `376609c`, images not appearing): `CardGridCell.updateItem` asks `CardImageLoader` for the
  image of every cell it is given, and no cell registers with `CardCellViewportRegistry`, so its sweeps have nothing to
  load or release. The rows and grids are still built eagerly, even for collapsed groups (`CardTreeCell`).
- "Hide owned cards" (OuicheList) blanks the cell of an owned card (no image, border or tooltip).

### Card cell

- Image only, sized from the card-size property. **No quantity badge, no name label.**
- **Corner badges** (condition top-left, rarity top-right, 9px white on dark): shown when "Show condition / rarity" is
  on, on My Collection, D&C and OuicheList, never on Archetypes or in archetype groups; each shown only if the value is
  set.
- **Glow** (one at a time, highest priority wins):
    1. Red: OuicheList, owned copy does not meet required condition/rarity.
    2. Red: My Collection, no print code — only when Mark incomplete is on.
    3. White: My Collection, condition or rarity missing — only when Mark incomplete is on.
    4. White: archetype card missing from the collection; card with missing artworks (not on OuicheList); My Collection
       "needs sorting" / "upgrade" / "downgrade" — only when Mark unsorted is on.

    - The missing-condition/rarity glow is **white** (confirmed by you; the tooltip text is orange). The Mark incomplete
      section above still says "orange" and the code's own comment too: both to be aligned to white.
- **Hover popup** (follows the mouse): card text plus a warning line per applicable reason, even when the glow is off.
  Warnings (exact text):
    - "⚠ The copy you own does not meet the condition or rarity requirements."
    - "This card has no print code — the edition is unknown."
    - "This card is missing its condition or rarity."
    - "This card is missing in the collection."
    - "This card can be sorted to a deck or collection that needs it."
    - "Not all artworks of this card are present in this collection."
    - "⬆ This copy has better condition/rarity — can replace the one in your deck or collection."
    - "⬇ A better copy exists in your collection — consider swapping this one out."
- **Owned cards on the OuicheList** (not hidden): image grayscale and dimmed.
- **Selection look**: 2px `#cdfc04` border.

### Selection

Only cards can be selected (never groups or boxes). Two independent sets, one per pane (main: card *elements*, i.e.
copies; right: database cards); only one pane is active at a time and selecting in one clears the other.

| Action           | Result                                                                                  |
|------------------|-----------------------------------------------------------------------------------------|
| Click            | Select only that card.                                                                  |
| Ctrl+click       | Toggle that card.                                                                       |
| Shift+click      | Select the range from the anchor to the clicked card, **across groups**, in tree order. |
| Ctrl+Shift+click | Behaves as Ctrl+click.                                                                  |
| Esc              | Clears everything.                                                                      |
| Double-click     | Nothing.                                                                                |

### Clipboard

Copy stores **snapshots** of the selected copies (condition, rarity, tags and artwork choice are kept). Right-pane
copies store bare cards (no per-copy data). Cut/paste destination rules: not yet inventoried. Pasting from the Decks
context menu creates fresh copies after the clicked card (condition/rarity are **not** kept there; the My Collection
path was not checked). **Confirmed by you:** the difference is partly intended. Pasting a copy into a **Collection**,
including from the context menu, **preserves condition, rarity and tags** through a **prefilled Edit Card popup** (code
differs); pasting into a **Deck** creates a **bare copy** (no condition, rarity or tags) from every menu and shortcut.
`[CONFIRM]` the My Collection context-menu path (not checked).

### Drag and drop (cards)

- Drag always means **move**; there is no Ctrl-to-copy. Dragging a selected card drags the whole selection; dragging an
  unselected card drags just it.
- From the right pane, a drop **adds** new copies (no condition/rarity/tags). On My Collection, new copies without a
  print code open the Edit Card popup.
- Drop position: left half of a card inserts before it, right half after. Dropping a single card on itself is rejected.
- Dropping onto an archetype group is rejected. Dragging *from* an archetype group behaves like dragging from the right
  pane (adds).
- Dropping onto an OuicheList group is redirected to the real Deck/Collection group, then the OuicheList is notified.
- Main/Extra Deck: incompatible cards dropped on one section are redirected to the sibling section of the same deck
  (appended).
- Moves within a group are a remove + insert; moves between groups notify the OuicheList of removals and additions.
- Fixed (kanban card `3i4Ul4IS`, `[S4-87]`): reordering within a group used the insertion index computed before the
  dragged card left its place, so a card dragged forward landed one slot too far. The index now accounts for the
  dragged cards located before the insertion point (`CardGroupRegistry.insertIntoGroupTrackingSources`). Reproduced by
  `CardGroupRegistryReorderPositionTest` (2 red tests), then fixed; `CardGridCellDragAndDropTest` covers the drop
  on the left and right halves of a card through the real drop handler.

### Scroll position after a change

**Confirmed by you (28/12/2026, extended 30/12/2026), `[S4-D155]`:** adding a card must not send the view elsewhere; you
stay where the card is added. This applies to My Collection and to Decks and Collections, whatever the source of the
drag (right pane, or a list in the middle pane). Today (`[S4-D156]`, factual):

- My Collection, Decks and Collections and OuicheList (`CardTreeScroll`): a refresh or rebuild of the tree puts the same
  row back at the same pixel offset. In Decks and Collections and OuicheList, a rebuild also keeps the rows that were
  open or closed. `DecksViewStaysInPlaceTest` covers an add to a Deck in Decks and Collections; OuicheList has no test.
  `[CONFIRM]` In My Collection, when the added card is outside the view (for example a paste on a navigation entry), the
  view then moves just enough to show it (not after "Add to...", see below). A card dropped onto a category keeps the
  view where it is.
- **Confirmed by you (30/12/2026), `[S4-D158]`:** "Add to..." leaves the view where it is, even when the destination is
  out of sight. `AddToStaysInPlaceTest` covers Decks and Collections; My Collection has no test.
- `[CONFIRM]` In Decks and Collections, "Move to..." and moving a Deck still scroll to their target.
- Archetypes does not use this mechanism.

Every card shown in a group must stay visible after a change, including in rows that were off screen at that moment.
Each card grid is built anew with its row (a reused grid could show only its last row of cards), and a row measured off
screen loads no cards (`OffScreenCardGroup`).

### Card context menu (per tab)

| Item       | My Collection                      | Decks and Collections                                      | Archetypes | OuicheList |
|------------|------------------------------------|------------------------------------------------------------|------------|------------|
| Sort card  | yes (hidden for multi-selection)   | no                                                         | no         | —          |
| Move to... | yes                                | yes                                                        | no         | —          |
| Add to...  | no                                 | no                                                         | yes        | —          |
| Copy       | yes                                | yes                                                        | yes        | —          |
| Cut        | yes                                | yes                                                        | no         | —          |
| Paste      | yes (if clipboard not empty)       | yes                                                        | no         | —          |
| Edit Card  | yes (disabled for multi-selection) | yes (edits only the clicked card even for multi-selection) | no         | —          |
| Remove     | yes                                | yes                                                        | no         | —          |

- **OuicheList: no card context menu at all.** Not a defect to fix with a menu: context menus are to be replaced by
  detail-area buttons and a right-click quick move (see "Target: buttons replace context menus").
- **Edit Card** dialog ("Edit Card: <name>"): Condition (list), Rarity (editable list), PrintCode (editable list), Tags
  (comma-separated), Artwork (checkbox "Specific artwork" + thumbnails; only written when the card has more than one
  artwork). Buttons Cancel / OK.
    - **Confirmed targets for Edit Card:**
        - **Availability:** Edit Card is **disabled on cards of a Deck** (Decks hold bare cards: condition, rarity,
          tags, print code and artwork would never be saved in a `.ydk`). It stays available in My Collection and on
          cards of a Collection. Today it is enabled on Deck cards (code differs).
        - **PrintCode:** free text with a drop-down for autocomplete; an unknown value is **accepted** (the database is
          not always complete, e.g. new releases). Same as today.
        - **Rarity:** free text with a drop-down for autocomplete, but only the **available options** can be validated;
          an unknown value is **refused**. Today an unrecognised text is silently stored as "not set" (code differs).
        - `[S4-39]` **Confirmed by you:** "available options" = the rarities listed **for this card in the database, if
          and when available**; **until then, the full rarity list**. A refused value **blocks OK and shows a message**.
- **Move to...** (CardMoveHandler): the menu passes the destination Box or category itself (`[S4-D148]`). The moved
  copy is **appended at the end** of the destination; a Box without an unnamed category gets one. If the card or the
  destination is no longer in the collection, **nothing moves**.

### Known defects found while inventorying (not forensically investigated)

- `CardGridCellDropHandler` is dead code (never instantiated; duplicates `CardGridCell`'s drop logic with less
  behavior).
- `CardTreeCell`: `getSortingPropositionsFor`, `findElementLocation` and `isFirstTabSelected` / `isInArchetypesTreeView`
  are unused. `[S4-11]` `findElementLocation` and `isFirstTabSelected` are private methods of `CardTreeCell` (Trello
  `wPc70Gnx`). `[S4-D157]` The temporary `[PERF-DIAG]` instrumentation of `CardTreeCell` has been removed.
- Javadoc in `CardGridCell` describes glow priorities that no longer match the code.

## Loading and background work

**Target (confirmed by you), not implemented today:**

- **Progress bars at launch** (at least).
- Once the app is on My Collection, **loading Decks and Collections and generating the OuicheList run in the
  background**.
- If you open one of those tabs **before it has finished**, a **progress bar is shown in that tab** until it is ready.
- **Loading order (confirmed by you):** My Collection first (loaded and displayed), then Decks and Collections, then the
  OuicheList (it needs both). Loading My Collection and Decks and Collections **in parallel** is acceptable only if it
  does **not noticeably slow** the display of My Collection; otherwise stay sequential. `[CONFIRM]` to measure once
  implemented. **A tab opened before its dependencies are loaded** (e.g. the OuicheList) shows a **progress bar in the
  tab until it is ready** (confirmed by you; partial content as stated above, if performance allows). Still `[CONFIRM]`:
  whether the OuicheList waits for both loads before starting (it needs both).
- **Launch screen:** a loading page is **part of the final version** (confirmed by you). Open choice, not decided yet:
  show it **in the My Collection tab** or in a **new dedicated start-up and loading screen**.
- **Tab opened while still loading:** show the progress bar **plus partial content** if that does not hurt performance,
  otherwise the bar alone (confirmed by you, conditional on performance). This question does not arise at start-up if
  the loading page is used.
- **No action blocks the UI (confirmed by you):** every long operation runs in the background; the interface stays
  responsive.
- **Progress bar with Cancel button (confirmed by you)** for list and file generation (Generate Archetype Lists,
  Friend's Generate list / Save, Shop scraping, OuicheList generation, exports, etc.). Only operations lasting under
  about ten seconds may go without. Which operations are concerned is to be determined; when in doubt, add the bar to
  all. **Cancel semantics (confirmed by you):** if a previous result already exists, ask whether to replace it with the
  partial result (so the previous result is kept in memory until the answer); if there is no previous result, keep the
  partial result and mark it as incomplete. **"Incomplete" marking (confirmed by you): shown in both places**, as a
  label in the UI (tab or list) **and** in the exported file (header). `[S4-41]` **Confirmed by you:** the label reads
  **"Incomplete"** (in the tab or list) and the file header is a **comment line `# INCOMPLETE`**. `[CONFIRM]` that every
  reader of the files concerned tolerates it (the My Collection reader skips `#` lines; `.ydk` keeps unknown `#` lines
  and rewrites them; `.ytc` uses `#` lines as section markers, so a `.ytc` needs checking); position of the label in the
  UI.
- **Today:** Archetype generation, Friend's Generate/Save and both Shop scrapes run on the FX thread and block the UI
  (see archetypes.md, friends-and-shops.md).

**Today (from code):**

- There is **no progress widget and no background task** anywhere in the code.
- At launch, My Collection is loaded and displayed on the UI thread; the right pane builds the card database on first
  use, also on the UI thread (code fact; the target is in "Loading and background work": background loading, see the
  loading order below).
- Decks and Collections loads and displays on the **first visit** of its tab, on the UI thread, so the window is
  unresponsive meanwhile.
- The OuicheList is generated on the first visit of its tab, on the UI thread (see `ouichelist.md`); the Friend's
  Collection tab generates nothing on first visit.
- Every filter change also rebuilds the right pane on the UI thread (see the right pane section).

## Error messages

**Confirmed target (`[S4-112]`, confirmed by you, 19/12/2026):** when something important goes wrong (loading or saving
a Collection, Deck or OuicheList file, an export, a file generation...), the user gets an **error message** that says
what failed, so that they can at least try something (another file, another folder...). `[CONFIRM]` which operations
count
as important (to settle per tab at implementation), the wording (texts go to the language files, `[S4-12]`), and whether
the message also gives the file path and the cause. **Today:** most failures are only written to the log (see the "Known
defects" of each tab); the only dialog is "Save
Error" when closing the window with unsaved tabs.

## Not yet covered

- Per-tab behavior (my-collection.md, decks-and-collections.md, ouichelist.md, archetypes.md, friends-and-shops.md).
- "Mark unsorted cards" rules (CardSortingRules / CardQualityService), to extract for your validation.
- Card context menu: "Add to..." / "Move to..." destination details; the Edit Card dialog beyond its field list.
- Languages planned (language-file ticket "Gestion Langue"); app language versus card language: see `overview.md`,
  `[S4-115]`.
- Main-pane filter behavior at runtime (empty group headers). Lazy loading is decided (`[S4-108]`); its details are left
  to the implementation.