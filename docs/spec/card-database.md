# Pot of Greed Manager — Card database (Desktop)

Status: DRAFT 1, 16/12/2026. Decision `[S4-93]` (owner, 13-16/12/2026): the Desktop card database is reworked with the
logic that the Mobile
conversation wrote, tested and validated on a phone, **ported to Java**, with a **SQLite store**. This file is the
target behaviour; the list of
changes with their evidence is `docs/desktop_database_changes.md`; the phone's version of the same design is
`docs/spec/mobile-card-database.md`
(reference implementation in Kotlin, with its JVM tests, in the Android repository: `carddata/source/` and
`tools/carddata_test/`).

Facts about the current code were read in `master` (12-15/12/2026): `DataBaseUpdate`, `FileFetcher`, `NotFoundCache`,
`CardDatabaseManager`,
`KonamiIdToNames`, `PrintCodeToKonamiId`, `Database.createAllCardsList`, `addresses.json`.

## 1. Role

One place that knows, for every card: its main pass code, its artworks in order (image id per artwork), its names in the
supported languages,
its Konami ID, its print codes, and its facts (type, attributes, banlists, release dates, formats, Genesys points).
Everything else (collection,
decks, OuicheList, scan) asks it.

## 2. Sources

| Id  | Source                                                                                                               | Content                                                                                                                                                                                     | Invalidated by                 |
|-----|----------------------------------------------------------------------------------------------------------------------|---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|--------------------------------|
| S1  | `https://db.ygoprodeck.com/api/v7/cardinfo.php?misc=yes`                                                             | cards: `id` (main pass code), `name`, `card_images[]` (image ids in artwork order), `card_sets[]`, facts, `banlist_info`, `misc_info` (`konami_id`, `tcg_date`, `ocg_date`, `formats`, ...) | S7                             |
| S1b | the same with `&format=genesys` and `&format=genesys%20ocg` (one request each: a second `format` replaces the first) | `misc_info.genesys_points`, `misc_info.genesys_ocg_points` for the cards of the format                                                                                                      | S7                             |
| S7  | `https://db.ygoprodeck.com/api/v7/checkDBVer.php`                                                                    | `[{"database_version":"148.34","last_update":"2026-12-13 00:05:44"}]`                                                                                                                       | -                              |
| S2  | `https://db.ygoresources.com/data/idx/card/name/<lang>` (`en fr de es it pt ja ko`)                                  | name -> Konami IDs                                                                                                                                                                          | S6                             |
| S3  | `https://db.ygoresources.com/data/idx/printcode/_sets` and `.../printcode/<setcode>`                                 | set codes; per set: suffix -> Konami ID (print code = set code + suffix)                                                                                                                    | S6                             |
| S4  | `https://db.ygoprodeck.com/api/v7/cardinfo.php?konami_id=<id>`                                                       | one card (answers for the Konami IDs that no card reaches)                                                                                                                                  | S7                             |
| S5  | `https://images.ygoprodeck.com/images/cards/<imageId>.jpg`                                                           | the image                                                                                                                                                                                   | never (immutable per image id) |
| S6  | `https://db.ygoresources.com/manifest/0` (header `X-Cache-Revision`) and `/manifest/<revision>`                      | revision and changed names (third level of the object)                                                                                                                                      | -                              |

## 3. Rules

**Files are kept.** A file that is held and not invalidated is used as it is and never requested again. A "not found"
answer is kept too, keyed by the
ygoprodeck `database_version`: no timer; a new version allows one more try; a manifest naming the key clears it.

**Staleness.** A ygoprodeck file is stale when it is not held, or when `database_version` or `last_update` differs from
the pair stored at the last
download (compared as text). If the check fails and a file is held, nothing is downloaded and the next run asks again.
ygoresources files follow their
revision and manifests (a held file named by a manifest is downloaded again).

**Independent steps.** ygoprodeck files, revision, manifests, names, set files and Konami requests are separate steps; a
failure in one never cancels
another. The revision advances only when every manifest was read and every file it named was stored.

**A new cardinfo is used at once.** Download to a temporary file, parse it completely (a damaged, empty or HTML answer
is refused and the held file stays),
rebuild the index, swap it in one step, store the new file and the new version pair, delete the old file last.

**Pacing.** One shared pacer (10 requests per second at most, whatever the number of threads); retry later on 408, 429,
5xx and network errors; a loop
stops after 5 failures in a row and the next run continues where it stopped. Everything already stored is not asked
again.

## 4. Joins

1. Card to Konami ID by `misc_info.konami_id` (an ID join). Ignore IDs `<= 0` (placeholders).
2. Else by English name: exact match, then after normalisation (HTML entities decoded, Latin accents removed, case and
   punctuation ignored), accepted only
   if exactly one English name has that form. **Every** Konami ID listed for the name belongs to the card.
3. Else through the card's print codes (`card_sets[].set_code` through the print code table).
4. Konami IDs that no card reaches: one request each to S4, once; the answer is kept in the store and the Konami ID is
   joined to the card.
5. What stays unjoined is reported (count and list), keeps its English name, and is not an error (tokens, Skill Cards,
   unreleased cards: 209 on 12/12/2026).
6. A Konami ID claimed by two cards stays with the first claimant (cards already joined by `konami_id` win); the refusal
   is logged.

Artwork N of a card is `card_images[N - 1]` of S1. The OuicheList `*N` uses it.

## 5. Store (SQLite)

One file, schema version in `PRAGMA user_version` (1). Tables: `meta` (versions, revision), `fetch_log` ("not found"
with epoch), `card` (pass code, English name,
join kind), `artwork` (image id, pass code, number), `konami` (Konami ID, pass code, claim order), `konami_answer`,
`card_name` (pass code, language, name),
`card_set` (pass code, set code), `card_fact` (pass code, key, value; every scalar of the card, `banlist_info.*` and
`misc_info.*`, arrays joined by `|`; daily counters
`views`, `viewsweek`, `upvotes`, `downvotes` and prices are not kept), `print_code` (set code, suffix, Konami ID: about
256,000 rows). All of it is written in
transactions; saving the index replaces it whole in one transaction; one set file replaces its own rows.

Kept as plain files: `cardinfo.json` and its format overlays, the name indexes, the images. A schema newer than the
program is refused.

## 6. Acceptance (owner's data, 12/12/2026)

`cardinfo.php?misc=yes`: 14,734 cards; 14,448 joined by `konami_id`, 77 by exact name, 0 normalised, 0 by print code,
209 unjoined; 31 Konami IDs reached by no card;
91 placeholder IDs ignored; 4,391 sets and 255,961 print codes. The Mobile test program prints the same figures on the
same files (`tools/carddata_test`, `run_carddata_test.ps1`).

## 7. Points to validate

1. Whether the Collection, the Decks and Collections and the OuicheList also move into the store (after the card
   database; not decided).
2. Genesys overlays: the format arguments are `genesys` and `genesys ocg`; other `format` values (Master Duel, Duel
   Links, Speed Duel, Rush) may be wanted later.
3. `cards_Lite.json` (MDPro3) is not covered by S7; keep a time rule for it or drop it if nothing reads it.
4. Whether the Desktop keeps the images where it keeps them today (the store only needs to know which ones exist).
