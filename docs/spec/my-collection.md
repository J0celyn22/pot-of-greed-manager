# Pot of Greed Manager — My Collection

**Status: DRAFT.** Header, file format, model, dirty state and the "Mark unsorted
cards" rules, extracted from code. Everything is `[CONFIRM]` (deduced from code)
unless marked confirmed by you. The navigation menu, main pane tree, right pane,
card cell, shortcuts and filter are shared with other tabs and live in
`shared-layout.md`.

## Role

My Collection is what you **own** (confirmed): a list of Boxes, each holding
Categories (card groups) of physical copies, one entry per copy.

## Header controls (inventory from `SharedCollectionTab`, `CollectionFileIO`, `SaveStateCoordinator`)

| Control                 | Behavior today                                                                                                                                                                                                                                                                                   |
|-------------------------|--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| File path field         | **Hidden** (invisible and unmanaged); Browse is the only way to set the path, besides hand-editing `default_folders.txt`.                                                                                                                                                                        |
| Browse                  | File chooser "Select Collection File", filter "Text Files (*.txt)". Sets the path in memory only: it does **not** load, and does **not** remember it for the next launch.                                                                                                                        |
| Load                    | Loads the file at the current path, **only if nothing is loaded yet** (a one-shot flag). Once a collection is loaded, Load does nothing: it cannot reload from disk or discard changes. A null path throws; errors are only logged (no dialog). It does not refresh the tree.                    |
| Save                    | Writes the collection back to the same file (UTF-8, overwrite, no backup). Does nothing, silently, if there are no unsaved changes or no path is set. Clears the dirty mark, then rebuilds the navigation menu. Success and failure are only logged (no message). Also Ctrl+S.                   |
| Generate HTML           | Writes three files into `<app folder>/../Output/Lists/`: "Collection Complete List.html", "Collection - List.html", "Collection - Mosaic.html". Does not open them, no feedback beyond the log. Sub-boxes are ignored by the export. First use per session also generates all card pages (slow). |
| Mark incomplete cards   | Toggle, on at startup (confirmed), see `shared-layout.md`.                                                                                                                                                                                                                                       |
| Mark unsorted cards     | Toggle, on at startup (confirmed); rules below.                                                                                                                                                                                                                                                  |
| Show condition / rarity | Toggle. **Confirmed: on by default** (state + rarity overlay shown at launch; one flag shared with Decks and OuicheList). Code today: off, so the first click turns it on (code differs).                                                                                                        |

- **Collection files, confirmed target (`[S4-111]`, confirmed by you, 19/12/2026).** A Collection file may have **any
  name** (not only `MyCollection`). The user can **load** a file, **create a new** empty Collection, **save** and **save
  under
  another name** (Save as). **Load replaces the currently loaded Collection** with the selected one (no more one-shot
  flag, so a file can be loaded again from disk). The path selection (Browse) and Load may be **merged into one button**
  later (design choice, not decided). **Future direction (not designed, no spec yet):** several Collections loaded at
  once, to run OuicheList or third-party list calculations. **Today:** Browse only sets the path and Load works once
  (see
  the table); there is no New and no Save as.
  `[S4-118]` **Discarding changes (confirmed by you, 19/12/2026):** when an action would discard a Collection that has
  unsaved changes (Load, New), the user is asked with three choices: **Cancel**, **Save first** (then continue), or
  **Continue without saving**. **Cancel is the pre-selected (default) button**, to avoid mistakes. `[CONFIRM]` the
  wording
  of the buttons, and whether the close dialog ("Save", "Don't Save", "Cancel") and the Decks and Collections Load
  confirmation (`[S4-89]`) are aligned on it.
  `[S4-119]` **Overwriting (confirmed by you, 19/12/2026):** **Save as** asks for confirmation when the chosen file
  already
  exists. **Save** has to be specified; the stated direction is **no confirmation when the file overwritten is the one
  being saved** (the file the Collection was loaded from or last saved to). `[CONFIRM]` a backup (not discussed).
- **Where the path comes from:** `default_folders.txt` in the working directory (line 1: collection file, line 2: decks
  folder, line 3: third-party list). It is written only when the OuicheList is generated, never by Browse.
- **Confirmed target (all file-based tabs):** a **default path is always set**: the one used in the previous session,
  remembered across launches. It can be changed, and any file name is accepted (not only `Collection.txt`). The `.txt`
  **extension** is to be abandoned; the **file format itself stays as described here** (hand-editable plain text), only
  the extension changes. Old `.txt` files are **not** opened any more: you rename them by hand (no import, no
  migration). `[S4-13]` **Confirmed by you:** the remembered path is stored in **one single settings file**, replacing
  `default_folders.txt` (today: `CollectionFileIO` reads/writes `default_folders.txt`, written only when the OuicheList
  is generated). **Extensions (confirmed by you):** My Collection and the OuicheList file may **share one extension**,
  since their structure looks the same; to be settled at implementation, after an analysis of both formats. The
  theme-collection and deck extensions are unchanged (code today: `.ytc` and `.ydk`). `.ytc` is confirmed for a theme
  collection. `.ycl` is free and **may be used for My Collection**; whether the OuicheList shares it (or takes `.yol`)
  and the final choice are validated at implementation. `[CONFIRM]` the third-party list extension and the file chooser
  filters; which tabs the rule covers (collection file, decks folder, OuicheList file, third-party list, outputs).
- **First launch / no path:** the tree is empty (root "My Cards Collection"), Save is a silent no-op until a path is
  set.
- No widget is ever disabled.

## File format (`OwnedCardsCollection`, `CardElement`)

Plain text, one line per item, lines trimmed; empty lines and lines starting with `#` or `!` are ignored.

- `=== Name ===` (starts with `=`): a **Box**. Leading and trailing `=` are stripped to get the name.
- `--- Name ---` (starts with `-`): a **Category** of the last box (ignored if no box yet).
- Anything else: a **card** of the last box's last category (cards before the first box are ignored; a card line that
  fails to parse is **silently dropped**).
- **Card line:** `<printCode>[,<flags>][|<condition>|<rarity>|<tag1>;<tag2>]`. Flags (any order): `O` owned, `D` in
  deck, `+` don't remove, `*n` specific artwork n. The `|` part is written only when condition, rarity or tags exist.
  `S` (owned but substandard) and the `Nx` multiplier do not exist in this file: they belong to the OuicheList files
  (`ouichelist.md`, "Saved files: grammar", `[S4-80]`).
  A print code that names several cards is written `<printCode>=<passCode>` once a card is chosen (`DL1-001=…`), so
  that the next load is not ambiguous; other print codes are written alone (confirmed by you, 22/12/2026, `[S4-135]`;
  `card-database.md` section 7 point 5).
  Every flag, `D` alone included, is preceded by the comma. `[S4-65]` A card the database does not recognise keeps its
  original code on save (confirmed by you, 06/12/2026). `[S4-64]`
- **Specific artwork:** `*n` is written only when the card's "specific artwork" flag is set; a card without it saves no
  artwork and accepts any artwork (intended, confirmed by you). The flag must be active whenever the artwork is not the
  default one: on creation from a card (done), when an artwork is picked in the edit popup (done), and at load
  (`[S4-16]` moot: the file stores an artwork only as `*n`, so a non-default artwork cannot arrive without the flag;
  `[CONFIRM]` deduced from code).
- **Written layout:** box line = `=` × (5 + 3 × depth) + name + `=` up to 50 characters; category line = `---` + name +
  `-` up to 50. A box's categories come first, then its sub-boxes. A group with an empty name is written with no
  category line (its cards sit directly under the box line).
- No fixed file name or location.

## Model rules

- Box → Categories (cards groups) → card elements, **one element per physical copy**; nothing prevents the same card
  from being in several places.
- A Box can contain sub-Boxes (created by "Add Box in", Move to..., or drag-nesting). The model allows any depth; the
  navigation menu shows two levels.
- **Sub-boxes are read back:** the loader reads the depth of a box line from its leading `=` (5 + 3 x depth) and makes a
  deeper box a sub-box of the open box above it (a line with fewer than 5 `=`, or with no box above, is top-level; a
  jump of several levels attaches to the deepest open box). **Confirmed by you: flattening was not intended.** Fixed
  with tests. `[S4-68]` Confirmed by you (06/12/2026): only the `=` **before** the name give the depth, those after the
  name are cosmetic; this also applies to hand-written files (a line with 8 `=` or more before the name that follows a
  box is a sub-box, where it used to be a top-level box). The collection totals (`OwnedCardsCollection.getCardCount`,
  `getCategoryCount`, `getPrice`) and `toList()` (the owned pool of the
  OuicheList) include sub-boxes. **Still open:** `Box.getCardCount`, `Box.getPrice` (per box) and the HTML export
  ignore sub-boxes.
- A card added to a box with no category goes to an unnamed group; it is written without a category line.
- Names are stored without decorators (`=`, `-`); a sub-box without a name shows as "(Unnamed sub-box)". Uniqueness of
  names is not enforced (see the name-lookup bug, and `shared-layout.md`, navigation lookup).
- Order = list order, kept on save.

## Scroll position

Confirmed by you [S4-D156]: adding a card keeps the view at the place where the card is added.

- [CONFIRM] A card that is already visible leaves the view where it is. A card added out of sight, including in another
  category, moves the view just enough to show it.
- [CONFIRM] Rebuilding the tree (structure change) keeps the row at the top of the view.
- Code: `MyCollectionScroller`. A card hidden by the active filter does not move the view.

## Dirty state and closing

- Any change marks My Collection dirty; the tab title becomes "* My Collection". Saving clears it. No autosave.
- Closing the window with unsaved tabs: dialog "Unsaved Changes" / "The following tabs have unsaved changes:" listing
  the tabs, buttons **Save**, **Don't Save**, **Cancel**. Save saves the dirty tabs then exits; on failure an error
  dialog "Save Error" ("Could not save all changes.") is shown and the app stays open.
- Editing My Collection updates a generated OuicheList for the touched cards, without regenerating it (`ouichelist.md`,
  "Synchronisation", `[S4-D153]`).

## Known defects found (not investigated)

- Per-box counts and price, and the HTML export, ignore sub-boxes (nesting on reload is fixed, `[S4-68]`).
- Load does nothing once loaded; no reload; load/save/export failures are silent (log only). Targets: `[S4-111]` (Load
  replaces, New, Save as) and `[S4-112]` (error messages, `shared-layout.md`).
- Browse does not load and does not remember the chosen file.
- Unparsable card lines are dropped on load without any message (they disappear at the next save).
- `OwnedCardsCollectionToHtml` would fail on a Box with a null name.

## Mark unsorted cards — current rules (extracted from code)

**What it is for.** Highlights owned cards that should be moved: they sit in a
category (a `CardsGroup`) where they do not belong, or a Deck/Collection could
use them. Only on **My Collection**, only while the toggle is on (when off, none
of the computation below runs). The result is a white glow plus an orange hover
line; the same result highlights the Box/Category in the navigation menu ("This box|category contains unsorted cards.").

**Inputs.** The card (by pass code, or print code when both sides have one), the **name of the category it is in**, your
Decks and Collections, and your owned
collection. A Deck/Collection "owns" a copy when it sits in a category **named
exactly like that Deck/Collection** (case and accents ignored). All category
names for card types are hard-coded French or English (e.g. "Monstres Fusion",
"Dragon", "Magies Continues", "Fusion Monsters"...).

**Decision, in order — the first rule that answers wins.**

| # | The category the card sits in is...                                                                                                                                                                                                             | Card is marked unsorted when...                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                   | Hover text                                                       |
|---|-------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|------------------------------------------------------------------|
| A | named like a **Collection**                                                                                                                                                                                                                     | **Intended (confirmed by you):** the card is marked when the copies placed in that category exceed the **wanted quantity**, or when neither the Collection nor its linked Decks list the card. Wanted quantity = the same computation as the OuicheList: for each group of linked decks, the maximum across its decks; the Collection's own entry takes the first copy; "don't remove" cards count on top. **Today:** only presence is checked (the Collection or any linked deck lists the card = sorted, whatever the count); an unlisted card falls through to rules B–E and is marked only if another Deck/Collection wants it (code differs) | Same text as the other rules                                     |
| B | named like a standalone **Deck**                                                                                                                                                                                                                | the Deck does **not** list the card (main/extra/side). Listed = sorted                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                            | "This card can be sorted to a deck or collection that needs it." |
| C | a recognised **type category**                                                                                                                                                                                                                  | the card is **not** of that type; **or** it is of that type and some Deck/Collection lists it but does not yet have enough copies placed in its own category (required count > copies in the category named after it)                                                                                                                                                                                                                                                                                                                                                                                                                             | same text                                                        |
| D | anything else (custom name)                                                                                                                                                                                                                     | some Deck/Collection lists the card and has fewer copies placed in its own category than it lists                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                 | same text                                                        |
| E | (applies after A–D say "sorted", **and** the category is not named like a Deck/Collection) **Upgrade candidate**: some Deck/Collection lists the card, already has all its copies placed, and this copy is better than one of the placed copies | "⬆ This copy has better condition/rarity — can replace the one in your deck or collection."                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                      |
| F | (applies after A–E say "sorted", **and** the category **is** named like a Deck/Collection) **Downgrade**: an owned copy outside that category is better than this one                                                                           | "⬇ A better copy exists in your collection — consider swapping this one out."                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                    |

**"Better copy"** (E and F): the other copy has a strictly better condition (lower on the scale Mint → Damaged; a known
condition always beats an unrecorded
one), **or** the Deck/Collection lists an expected rarity that the compared copy
lacks and this one has. Copies already in the same category are never counted as
upgrades.

**Notes**

- The cards counted are those physically in categories named after the Deck/Collection; a Deck's card list itself
  carries no condition.
- A "Required condition/rarity" only exists in Collections (Decks hold bare cards, confirmed by you).
- The navigation highlight order is: no print code, then incomplete, then unsorted (the first two only when Mark
  incomplete is on).

## Points to validate

1. **Rule A, collection group, presence and quantity:** confirmed by you: a card in a category named like a Collection
   must be marked when neither the Collection nor its linked Decks list it, **and** when the copies exceed the wanted
   quantity (combined as in the OuicheList computation, see the table). Today only presence is checked: **code differs
   from intent** (Trello bug ticket created). Rule B (standalone Deck) has the same count gap (see point 3).
2. **Rule D, custom categories** (e.g. "Binder", "To sort", "Main Deck", "Extra Deck") behave like an inbox: marked only
   while some Deck/Collection still has a free slot for the card (confirmed by you). The "Main Deck" / "Extra Deck"
   categories are not in the recognised type list, so they follow this rule.
3. **Rules A and B count nothing:** a category named like a Deck/Collection holding 4 copies of a card it lists 3 times
   marks all 4 as sorted today. Intended (confirmed by you): the **surplus copy is marked**. Code differs (bug to
   ticket). **Surplus copy (confirmed by you):** the copy of **lowest quality** is marked; if qualities are equivalent,
   the **last** copy; if the copies' **rarities differ**, **all** the copies of that card in the category are marked.
   `[S4-14]` **Quality (confirmed by you):** two copies of the **same rarity** are compared by **condition**; two copies
   of **different rarities** cannot be compared automatically, so when one must be marked, **both** are marked.
4. **Rule C, type mismatch** uses today the same hover text as a real "needed by a Deck" case. Intended (confirmed by
   you): a **dedicated message** for a card that does not belong to its type category; `[S4-15]` **Wording (confirmed by
   you):** "Wrong type: this card does not match this category." Today: the rule C hover text is the generic one.
5. **"Better copy" and unset conditions.** Principle (stated by you): a copy with no condition counts as the default
   condition (Good), and long-term every My Collection card will have a condition, so the case disappears. Code check:
   that holds for the OuicheList computation and the HTML export (`getEffectiveCondition`), but **not** for rules E/F
   (an unset placed copy is always treated as worse than any copy with a condition) nor for the orange marks in the
   "Move to..." / "Add to..." menus (`isBetterCondition`: an unset condition is never compared). Both are therefore
   inconsistent with the principle until all cards have a condition. **Confirmed: leave them as they are** until every
   card has a condition (no interim alignment on "unset = Good" for rules E/F and the orange marks of the "Move to..." /
   "Add to..." menus).
6. **Type names** are hard-coded in French and English only; they will move to the language file (existing "Gestion
   Langue" ticket).
7. **Dead path on this tab:** the code also marks a My Collection card when it is in the grid's `missingSet`, but that
   set is only built by the Decks and Collections and Archetypes controllers, never for My Collection. So this branch
   never fires here (only archetype groups use it).
