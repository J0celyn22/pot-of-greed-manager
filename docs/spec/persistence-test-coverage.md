# Persistence test coverage (load, save, reload)

Status: DRAFT 1, 07/12/2026. Goal (owner, 07/12/2026): no data is lost, transformed or added wrongly when a
file is loaded and saved. Every test names the spec statement it checks. Card codes in the tests are
non-numeric stubs ("TESTCARD1") so the tests do not depend on the card database; the one test on a real
MDPro deck (`DeckFileCoverageTest.realMdproDeck_keepsEveryCode`) is only meaningful where the database is
loaded (the Maven run on the owner's machine). File names with accents need a UTF-8 file system (Windows, and
Linux with `LC_ALL=C.UTF-8`).

## Matrix

| Format                                        | Test classes                                                                                           | Partitions covered                                                                                                                                                                                                                                                                                                                 |
|-----------------------------------------------|--------------------------------------------------------------------------------------------------------|------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Card line (all formats)                       | `CardElementRoundTripTest`, `CardElementTest`                                                          | identifier (passcode, print code, both, raw code, none) x flags (none, O, D, +, *N and combinations) x quality section (none, condition, rarity, tags, all) x serialiser (collection, OuicheList, .ytc)                                                                                                                            |
| Deck `.ydk`                                   | `DeckFileCoverageTest`, `DeckAndOuicheListSaveTest`, `BlankLineHandlingTest`                           | sections present / empty / duplicates / order x input section order x trailing MDPro block x unknown section before `#main` x `#side` marker x header replaced x LF / CRLF / BOM x names (space, accents, dot, non-Latin) x print code x idempotence x blank lines x `null` line warning                                           |
| Collection `.ytc`                             | `ThemeCollectionRoundTripTest`, `ThemeCollectionFileCoverageTest`, `BlankLineHandlingTest`             | kind (normal / Global / legacy `#Loose` marker) x card shapes (plain, artwork, quality, both) x sections (absent / empty marker / one / several / all together) x linked-deck groups x missing deck file x names x archetype names (accents, non-Latin, punctuation) x LF / CRLF / BOM / empty file x idempotence                  |
| My Collection                                 | `OwnedCardsCollectionRoundTripTest`, `OwnedCardsCollectionFileCoverageTest`, `BlankLineHandlingTest`   | box depth (top, sub, sub-sub) x trailing `=` cosmetic x empty box / category x same name twice x names (accents, non-Latin, inner `-` and `=`) x duplicates and order x every flag combination with quality x totals with sub-boxes x LF / CRLF / BOM x large collection x idempotence                                             |
| Folder                                        | `DecksAndCollectionsFolderLoadTest`                                                                    | Collection / standalone Deck / linked by one or two Collections / linked but missing / same base name / other extension / sub-folder / folder save reproduces the files                                                                                                                                                            |
| `OuicheListDetailed.txt`                      | `OuicheListFileRoundTripTest`, `DeckAndOuicheListSaveTest`, `BlankLineHandlingTest`                    | origin (own cards / linked deck / standalone deck) x names x owned cards not imported x artwork x compact counts rebuilt x code-less card skipped x blank lines                                                                                                                                                                    |
| `OuicheListDetailed.txt` format 2 (`[S4-80]`) | `OuicheListDetailedSaveFormatTest`                                                                     | slot (missing / owned / substandard with 2, 1, 0 owned values) x flags `D`, `+`, `*N` x wanted condition, rarity, tags x deck parts x linked groups x Global / legacy `#Loose` x standalone Decks x `#Unused` (none, some, absent) x reader (complete, old format, newer version, malformed, blank lines, accents) x legacy import |
| Compact file, third-party import (`[S4-80]`)  | `OuicheListCompactSaveTest`, `ThirdPartyListMultiplierImportTest`                                      | one copy / several copies (`Nx`) x artwork, condition, rarity x `#missing` / `#upgrade` x derived from the detailed list x existing file replaced; import: prefix, `1x`, `x` inside a code, uppercase `X`, markers, round trip                                                                                                     |
| Saved list use (`[S4-79]`)                    | `SavedOuicheListFreshnessTest`, `OuicheListChangeListenerTest`, `OuicheListSaveGuardTest` (Controller) | saved file absent / older / newer / same date x file or folder source (sub-folders, empty, missing) ; each incremental operation tells the listener ; nothing / My Collection / Decks / both unsaved x answer                                                                                                                      |
| Unused cards, third-party list                | `OuicheListFileRoundTripTest`, `BlankLineHandlingTest`                                                 | order and duplicates kept, decorations and blank lines ignored                                                                                                                                                                                                                                                                     |

## Defects found by these tests and fixed

`[S4-64]` to `[S4-73]`: unrecognised code kept on save, flag `D` alone, `.ydk` `null`, `.ytc` artwork with
condition, linked-deck groups, sub-boxes, blank lines, OuicheList import headers, byte order mark.

## Decisions of 07/12/2026 on the open points

1 default (keep in an unnamed first box, should never happen); 2 default (recomputed); 3 condition and rarity are saved
for My Collection and for Collections (already tested), not for Decks, `OuicheListDetailed.txt` unchanged; 4 default; 5
a Deck
belongs to one Collection (`[S4-76]`, detection to specify); 6 accepted; 7 the `+` flag is in the `.ytc` grammar
(`[S4-75]`, fixed).

## Open points as asked (spec silent at the time)

1. My Collection: a card or category line before the first box line is dropped on load.
2. (Settled 12/12/2026, `[S4-80]`: format 2 writes sections and groups.) `OuicheListDetailed.txt`: the main / extra /
   side
   sections of a deck and the groups of linked decks are not in the
   format, so a re-imported deck has every card in its main deck.
3. (Settled 12/12/2026, `[S4-80]`: format 2 writes them.) `OuicheListDetailed.txt`: the wanted condition and rarity
   (`|NM|R`)
   are not written by `CardElement.toString`, so they
   are lost on re-import (the compact key includes them).
4. A file that is not valid UTF-8 (for example saved as ANSI with accents) makes `Files.readAllLines` throw, so the
   whole file fails to load; the Deck loader uses the platform default charset.
5. A Deck linked by two Collections is two independent objects saved to the same file: the last save wins.
6. The creator header of a `.ydk` (`#created by MDPro4`) is replaced by ours; everything else is kept.
7. Fixed (`[S4-75]`): the `+` (don't remove) flag was not written in a Collection file; it is now part of the `.ytc`
   grammar (`ThemeCollectionDontRemoveFlagTest`).
