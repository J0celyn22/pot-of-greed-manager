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
   `OuicheListSynchronizer` keeps it identical to a generation (`[S4-D153]`); the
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
- `DecksAndCollectionsList` → `ThemeCollection`s and `Deck`s. A *Global
  Collection* (`[S4-82]`, formerly called Loose) is the card list of the whole collection (all the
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

### App language and card language (`[S4-115]`)

Two different things, not to be mixed:

- **App language:** the language of the interface (setting above) and, **confirmed target (confirmed by you,
  19/12/2026),
  of the card names displayed**. Not implemented yet. Today the right pane and the cards show the English name only; the
  detail pane lists the names as "EN:", "FR:", "JA:" rows and the Mosaic hover popup lists EN/FR/JA names (see
  `shared-layout.md`). `[S4-116]` **Fallback (confirmed by you, 19/12/2026):** when the card has no name in the wanted
  language, the name falls back to the **interface language**, then to **English** (when English is a different
  language).
  Several names can be visible at once in some places (detail pane, hover popup, lists): how many names, in which order
  and in which size is to be specified **place by place**. Only the Mobile has such a rule today (`mobile-display.md`:
  up to 2 languages chosen in the settings, the primary large and the secondary small and only if different, fallback
  English); the Desktop specs have none. `[CONFIRM]` how the card's own language (next item) enters this chain.
- **The card's own language** (confirmed by you as a separate notion, 19/12/2026): it exists **only for a card with a
  print
  code** and is the language of that printing, a property of the physical copy, independent of the app language. A card
  without a print code has no own language. `[S4-117]` **Source (confirmed by you, 19/12/2026):** for now it is read
  from
  the language (country) letters of the print code (form `SET-LL001`, `LL` = the language letters). This **does not work
  for every print code** (older or regional codes with one letter or none), so the rule for the others **has to be
  specified**. Today it is parsed best-effort (`CardTextMatcher.parseLanguagesFromPrintCode`) and used only by the
  camera
  scanner, to offer the printings in the language it read.
- **Undecided (question for the owner when the work reaches it):** whether and where the card's own language is shown,
  filtered or kept in the files; whether a copy printed in French shows its French name whatever the app language;
  whether the OuicheList can require a language.

## Not planned (confirmed by you, 19/12/2026)

- `[S4-113]` **No automatic bulk move of cards and no general undo.** The elements of My Collection correspond to
  **physical
  cards**: the application follows the cards, not the other way round. Moving everything at once in the application
  would
  leave you unable to follow and move the physical cards to the right place. The suggestions stay as they are: the "Mark
  unsorted cards" marks, and moving one card at a time ("Move to...", drag and drop).
- `[S4-114]` **No "Is sleeved" property** on cards (an idea you had for a long time and decided against). State
  (condition) and
  rarity are the properties kept for the physical copies.

## Architecture note

MVC split across `Model`, `View`, `Controller`, `Utils`. Long-term goal:
storage or view layer swappable without touching the others.

## Open items

- (none at this level — remaining gaps are per-tab behavior, covered in the
  tab files.)
