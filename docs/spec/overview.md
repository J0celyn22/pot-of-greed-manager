# Pot of Greed Manager — Overview

**Status: DRAFT.** Built from verified code inventory plus your answers so far.
Items marked `[CONFIRM]` are still inferred from code, not confirmed intent.

## What the app is

A Java 17 / JavaFX desktop app for managing a physical Yu-Gi-Oh card
collection: tracking what's owned, defining decks and theme collections as
targets, and computing what's still needed.

## Core model (confirmed by you)

- **My Collection** is what you **own**.
- **Decks and Collections** are **target lists** — what you want to have.
- **OuicheList** is computed from the two above: it lists **all cards wanted by
  Decks and Collections**, with the ones you already own hideable (the "Hide
  owned cards" toggle) — confirmed by you.

## The six tabs (confirmed in `main_layout.fxml` / `SharedCollectionTab.TabType`)

1. **My Collection** — `OwnedCardsCollection`: Boxes, sub-Boxes, CardsGroups.
2. **Decks and Collections** — `DecksAndCollectionsList`: `ThemeCollection`s
   and standalone Decks.
3. **OuicheList** — computed from My Collection + Decks and Collections.
   `OuicheListUpdater` keeps it in sync from both sides (implemented); the
   reverse direction (editing the OuicheList updates Decks/Collections) is
   also implemented, with known bugs still open.
4. **Archetypes** — read-only archetype card lists; one "Generate Archetype
   Lists" action.
5. **Friend's Collection** — checks your OuicheList against a friend's cards:
   load the friend's collection file and your OuicheList, generate a list of
   what they have that you need, and save it (confirmed by you).
6. **Shop's Collection** — price-capped lookup against external sellers (UltraJeux, CardMarket + seller dropdown),
   driven by the OuicheList.

## Data model (names as used in code)

- `OwnedCardsCollection` → Boxes → sub-Boxes → `CardsGroup`s → `CardElement`s.
- `DecksAndCollectionsList` → `ThemeCollection`s and `Deck`s. A *Loose
  Collection* (to be renamed *Global Collection*, `[S4-82]`) is the card list of the whole collection (all the
  Collections and Decks taken as one big Collection): its cards are validated by the cards of the Decks and Collections,
  except those marked `+`.
- `OuicheList` — computed, not directly owned data.
- `CardElement` / `Card` — a card instance vs. static database data (name,
  type, attribute, level, **rank** (separate field), ATK/DEF, artwork, ...).
- **Xyz monsters** (confirmed by you): an Xyz has no level, only a rank. Both fields exist in `Card`, but for an Xyz the
  source value goes into `rank` and `level` stays empty; every consumer (detail pane, sort, filter) then uses `rank` for
  Xyz, `level` for other monsters, the link value for Link. The distinction is kept in case it is needed later.
  **Today:** `level` is filled for every monster and `rank` only if the source has a `rank` key; the detail pane falls
  back to level, the sort (`CardSorter`) reads rank with no fallback (code differs; Trello bug ticket). `[CONFIRM]` what
  the data source provides for Xyz.

## Language

The UI is currently English, with French literals hard-coded in places (e.g.
the type-of-cards category names). Target: all language-dependent text lives in
language files. **Confirmed languages: French and English for now.** Extensible: adding a language file to the language
directory adds a language, with no code change. `[S4-12]` **Confirmed by you:** the language is chosen in an in-app
**settings** screen (menu); the **default is English**. Today: no language mechanism in the code (no language files, no
setting), strings are hard-coded.

## Architecture note

MVC split across `Model`, `View`, `Controller`, `Utils`. Long-term goal:
storage or view layer swappable without touching the others.

## Open items

- (none at this level — remaining gaps are per-tab behavior, covered in the
  tab files.)
