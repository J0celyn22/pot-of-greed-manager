# Pot of Greed Manager — Card database (Desktop)

Status: DRAFT 6, 20/12/2026 (real database suite, section 12, decisions `[S4-124]` to `[S4-129]`). DRAFT 5, 20/12/2026
(B4 to B9, section 10, decision `[S4-120]`). DRAFT 4, 19/12/2026 (A4 to A7, `#card data`
line). DRAFT 3, 19/12/2026 (revision rule, progress count, join by
`konami_id` in code, `[S4-100]`). DRAFT 2, 18/12/2026 (A1 to A3 implemented, section 3 and "Code state"; decisions
`[S4-97]` to `[S4-99]`). DRAFT 1, 16/12/2026. Decision `[S4-93]` (owner, 13-16/12/2026): the Desktop card database is
reworked with the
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
another. The revision advances as soon as the remote revision and every manifest were read and the list of stale files
is saved on
disk (`[S4-100]`, confirmed by you, 19/12/2026): that saved list, not the revision, is the queue of files still to
fetch, so
a run cut short is continued by the next launch and never replays the manifests. A file that cannot be fetched stays in
the list. Stale files are fetched with the card file last, so it is built with the newest name files.

**A new cardinfo is used at once.** Download to a temporary file, parse it completely (a damaged, empty, truncated or
HTML answer is refused and the held file stays), build the new in-memory state apart, replace the held file in one
atomic move (the old file disappears with it), then publish the new state in one step (the swap cannot fail, so it
comes after the file replace). A file that gives no card, or fewer than half the cards in use, is refused too
(`[CONFIRM]`, the author's guard against a half-read file). Cards already handed out (in the Collection, the Decks, the
OuicheList) keep the data they had until they are loaded again; the lookups and the right pane use the new data at
once (`[S4-97]`, confirmed by you, 17/12/2026).

**Start-up (`[S4-97]`).** The update runs once per launch, on a background thread, after the card database has been
loaded for the first time, so the JavaFX thread is never blocked. Its progress is one line in the window title
(`Pot of Greed Manager - Updating the card database (i/n)...`, i the file being fetched); when it ends the title is
restored, or shows
`Card database update incomplete (see the log)` for 15 seconds if a step failed (`[CONFIRM]`: you accepted "a one-line
status label"; the title was chosen because the window has no free place for a label, see "Code state").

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
`views`, `viewsweek`, `upvotes`, `downvotes` are not kept; the rarity codes and the Cardmarket price **are** kept,
`[S4-99]`), `print_code` (set code, suffix, Konami ID: about
256,000 rows). All of it is written in
transactions; saving the index replaces it whole in one transaction; one set file replaces its own rows.

Kept as plain files: `cardinfo.json` and its format overlays, the name indexes, the images. A schema newer than the
program is refused.

## 6. Acceptance (owner's data, 12/12/2026)

`cardinfo.php?misc=yes`: 14,734 cards; 14,448 joined by `konami_id`, 77 by exact name, 0 normalised, 0 by print code,
209 unjoined; 31 Konami IDs reached by no card;
91 placeholder IDs ignored; 4,391 sets and 255,961 print codes. The Mobile test program prints the same figures on the
same files (`tools/carddata_test`, `run_carddata_test.ps1`). How the Desktop checks them: section 12.

## 7. Points to validate

1. Whether the Collection, the Decks and Collections and the OuicheList also move into the store (after the card
   database; not decided).
2. Genesys overlays: the format arguments are `genesys` and `genesys ocg`; other `format` values (Master Duel, Duel
   Links, Speed Duel, Rush) may be wanted later.
3. ~~`cards_Lite.json` (MDPro3)~~ **Dropped (`[S4-98]`, confirmed by you, 17/12/2026):** the source can no longer be
   downloaded and
   nothing reads the file; its address and its daily rule are removed.
4. Whether the Desktop keeps the images where it keeps them today (the store only needs to know which ones exist).
5. Missing print codes (for example `CORI-FR095`), `[S4-129]` (owner, 20/12/2026): the gaps come from the Konami data
   itself (some sets are missing, some sets have holes that appeared since the last local update), so the official
   Konami database cannot be used to fill them. The owner had written set files by hand for the sets he noticed. Most
   sets number their cards from 1 to the size of the set without skipping a number (some start at 0, and the size of a
   set is not known), so a potential hole is detectable: a number between the first and the last of a set that no print
   code covers. How the gaps are filled (`[S4-130]`, owner, 21/12/2026): semi-automatic. Manual set files live in the
   repository (`Database/printcode_manual/<set code>.json`, full print code to Konami ID); they complete the downloaded
   set files
   and are never written by the application; on a different value the manual one wins and the difference is logged.
   Codes deduced from other sources (an older copy of the set files, YGOPRODeck, which holds English codes only, or the
   numbering of another language, which differs for some old structure decks) are candidates for the manual files only:
   the application never resolves a code from them, and the owner checks every number by hand (replaced by `[S4-138]`).
   A hand edit of a held set
   file is neither read again (a set already in the store is not imported again) nor kept (a file named by a manifest is
   downloaded again), hence the separate folder. All languages are completed, whatever the language of the owner's
   collection (a card that he could buy one day must
   be recognized). One print code can name two different cards (`DL1-001`: Penguin Knight in OCG, Thousand-Eyes Restrict
   in TCG; `DL1-002`: Axe of Despair in OCG, Buster Blader in TCG), while the print code table keeps one Konami ID per
   print code (primary key on set code and suffix, and a set file is a JSON object, which holds one value per key):
   `[S4-131]` (owner,
   21/12/2026): a print code may name several cards, as a list of Konami IDs (the one of the set files first); the
   manual
   files will accept a list. The audit lists the possible collisions in `print-code-collisions.csv`. Done 22/12/2026:
   the manual files accept a list (see below). The completion tool is meant to be reused. `[S4-132]` (owner,
   21/12/2026): another source of candidates is the set card
   lists of Yugipedia (`python/print_code_yugipedia.py`): public data, no text is copied; the requests follow the rule
   of
   the CardMarket scraper (0.5 s plus a random 0 to 4.5 s before each, one at a time, pages kept in a cache, stop when
   the
   site asks to slow down). Today: the
   tool does not read the set card list pages. Yugipedia redirects a card number to the page of its card, and the tool
   asks for the missing codes by groups of 50, takes the Konami ID that the page states (else the card named by the page
   title), and stops at once when the codes of the set files sent as a control do not give their Konami ID `[CONFIRM]`
   (a first version searched for the set card list pages and found none of 173, 22/12/2026). **Review (`[S4-138]`,
   owner, 22/12/2026):** opening the files one by one is too long; the owner reviews one CSV that
   keeps only the conflicts and the elements to correct, and the final files are generated from it
   (`python/print_code_review.py`: `export`, then `apply`). Listed: the two sources differ, the page states no Konami
   ID, Yugipedia has no page for a candidate, a candidate that was not asked. Written without
   review: the values that Yugipedia gives and that no candidate contradicts `[CONFIRM]`. A code without a decision and
   a code with no candidate and no page are left out. Done: the read-only audit
   `python/print_code_audit.py`, which writes prefilled files. **Reading the manual files (confirmed by you,
   22/12/2026).** The folder is `Database/printcode_manual/`, versioned (`[S4-133]`). It is a Git
   submodule: the files live in their own repository, `J0celyn22/pot-of-greed-manager-printcodes`, apart from the code
   (`[S4-137]`, confirmed by you, 22/12/2026). The application, the audit and the Yugipedia tool read the folder as
   before;
   an empty or absent folder gives no manual code. Its values are added to the card store at each load and `null` values
   are ignored (`[S4-134]`). A
   print code that names several cards is not resolved by the application: the card is marked in red and keeps only its
   print code, the card editor opens for it after the collection is loaded and offers each card with its image and name,
   the scanner offers the artworks of each card, and the collection file then keeps `printCode=passCode`
   (`my-collection.md`, `[S4-135]`, `[S4-136]`). The compact and detailed OuicheList formats are unchanged.
   Implementation `[CONFIRM]`: the values go to a Desktop-only table, `print_code_manual`, outside the schema shared
   with
   the phone and rewritten at each load (removing an entry gives the set file value back); an unreadable file or value
   is
   logged and skipped; where one card is expected, the first identifier of the list is used. The Desktop scanner reads
   text only (no Draw2), so the person picks the card. **Conflicts (`[S4-139]`, confirmed by you, 23/12/2026).** Every
   print code for which the sources name different
   cards, or one source names several, is listed in `target/print-code-conflicts.csv`, one column per source (set files,
   manual files, older copy, YGOPRODeck, other language, Yugipedia), and not in the review file. The other languages
   are compared only for a code that neither the set files nor the manual files hold. The decision names a source or
   gives the Konami IDs; `apply` carries it to the manual files. An empty decision writes nothing: the value of the set
   file, when there is one, stays. The audit writes the older copies to `print-code-previous.csv` for this. **Check of
   the set files (`[S4-140]`, confirmed by you, 23/12/2026).** The codes that the set files already hold are
   also compared with Yugipedia (`print_code_yugipedia.py --verify-sets`); the differences are conflicts. **Number
   width (`[S4-142]`, confirmed by you, 23/12/2026).** A print code whose number has fewer digits
   than at least 80 % of the codes of the same set and letters (the letters separate the special cards) is listed with
   the expected code in `target/print-code-widths.csv`
   (`print_code_review.py widths`, which rewrites no other file). Some short numbers are genuine, so nothing is written
   without a decision. **Done (25/12/2026).** The manual files are generated, pushed to the submodule and tried in the
   application.
6. Clean up the code of the old card database (the code that the store replaced). Not started; not to be forgotten.
   **Scope (`[S4-141]`, confirmed by you, 23/12/2026).** Nothing of the old code is kept except what the new code uses.
   What can be adapted to the new code is adapted, when the result is cleaner. No code is kept as history, to limit the
   changes, or for compatibility with things no longer used.

## 8. Code state (18/12/2026) and decisions

Implemented (A1 to A3 of `desktop_database_changes.md`): `DatabaseUpdateRun` (independent steps, report, card file
last),
`CardInfoRefresher` (temporary file, complete parse, atomic replace), `Database.prepareRefresh` (new maps and card list
built apart, published in one step, listeners told), `DataBaseUpdate.startInBackground` (one run at a time, daemon
thread,
notices), timeouts on the revision and manifest requests (15 s connect, 30 s read; 120 s read for the card file). Called
from `RealMain.start` once the controller has loaded the database. `CardTextMatcher` drops its indexes and the right
pane
is rebuilt (on the JavaFX thread) when a new card file is published.

Known limits `[CONFIRM]`: the refresh rebuilds `CardDatabaseManager`'s maps, the card list and the names of
`KonamiIdToNames`. `[S4-D149]` The archetype lists are rebuilt with it, and the print code tables are built again at
the end of every update run, if they were already built. A run that changes `archetypes.json` without a new card file
does not rebuild the lists, and an Archetypes view already open keeps its content until rebuilt. `[S4-146]`
`CardNameIndex` is rebuilt whenever names are published. While the new state is built both
the old and the new card file tree are in
memory (the parsed file needs hundreds of MB until B9, streaming, replaces the tree reader). The first load at start-up
still downloads a stale or missing file on the calling thread (`Database`'s static initialiser), as before. The Desktop
reads two copies of `addresses.json` (`src/main/java/Model/Database/` in a source run, `resources/` in a package) and
they
differ (the packaged one lists `es`, `de`, `it`, `pt`, `ko` name indexes, the other only `en`, `fr`, `ja`).

**Decisions of 17/12/2026 (confirmed by you).** `[S4-97]` progress notice and new data in use while the application runs
(see section 3). `[S4-98]` `cards_Lite.json` dropped. `[S4-99]` the rarity codes (`card_sets[].set_rarity_code`) and the
Cardmarket price (`card_prices[0].cardmarket_price`) are stored as `card_fact` keys, schema version 1 unchanged, because
the
phone will show a reference price for a scanned card too; the key names are settled by `[S4-121]` (section 11): the
phone's `SourceReaders` (which drops prices today) must read the same two keys so the two databases keep one layout.

**Decision of 19/12/2026 (confirmed by you).** `[S4-100]` The small per-card files (`<konamiId>.json`) are no longer
needed: the card file is asked with `misc=yes` and the cards are joined to their Konami IDs by `misc_info.konami_id`
first (B1), every Konami ID listed for the card's English name belongs to the card (B2), and the network is asked only
for
IDs that no card reaches, once each, never for IDs `<= 0` (B3). A card file that carries the field for fewer than half
of
its cards (downloaded before `misc=yes`) makes no network request at all, and a held file without `misc_info` is marked
stale once so that it is downloaded again. The answer table `konami_answer` of B3 comes with the SQLite store (task 5);
until
then `NotFoundCache` keeps the "not found" answers. B4 to B9: done 20/12/2026 (section 10).

The real-database test `CardFileRefreshRealDatabaseTest` runs only with `-Dpogm.realDatabaseTests=true`.

**Manifest names (`[S4-100]`).** A name a manifest lists marks a file stale only when that file is held (an absent file
is
downloaded when first needed), a name made only of digits (a Konami ID file) is ignored, and the stale list is saved
once
per run, not once per name (saving after each of thousands of names rewrote the whole list every time).

**Old stale entries (`[S4-100]`).** Before fetching, a run drops from the saved stale list every entry whose file is not
held (except the card file) and every Konami ID file (digits only, `.json`): earlier versions left thousands of them in
`invalidated_paths.txt`. An entry leaves the list when its file is fetched successfully, or when a run drops it as
above; a
file that cannot be fetched stays, so the next launch tries again.

**Manifests (`[S4-101]`, confirmed by you, 19/12/2026, with the pages 33000, 32999, 33650 and 33651).**
`/manifest/<revision>`
holds **every** path changed since that revision (the ygoresources cache rule: store the latest `X-Cache-Revision`, ask
the
manifest of the last known value, invalidate those paths, request them when needed). One request is enough: the run
reads
the manifest of the held revision once (none when it equals the remote revision), never the ones in between. A manifest
is
`{"data": {...}}`; the files of the Desktop are under `data.idx`: `card.name.<language>` (a name index) and
`printcode.<code>`
(a print code file, `_sets` the set list); a value 0 means the path is gone and is not requested `[CONFIRM]`.
`data.card`
(card ids), `data.qa`, `meta` and the other `idx` entries are not files of the Desktop. Earlier code read the third
level
and so never found a name index or a print code; the old log warnings (`card`, `printcode`, `faq.js`...) were that.

**Writes are atomic (`[S4-101]`).** A downloaded file is written to a temporary file next to its target and moved over
it in
one step. Before, `Files.write` could leave a half-written file that a reader on another thread (the maps are built on
the
JavaFX thread while the update downloads) found as invalid JSON; `openJson` then skipped the whole set. This is a
suspected
cause of the print codes reported missing on 19/12/2026 `[CONFIRM]`, not a verified one. A stale entry that is not a
regular
file (a folder path such as `...\target\`) is dropped.

## 9. Version check, pacing and "not found" answers (A4 to A7, implemented 19/12/2026)

**A4, version check.** The daily time rule is gone. Each run asks `https://db.ygoprodeck.com/api/v7/checkDBVer.php` once
(`[{"database_version":"148.34","last_update":"2026-12-13 00:05:44"}]`). `cardinfo.json` and `archetypes.json` are stale
when the pair
differs, as text, from the pair stored at the last download of that file (`ygoprodeck/versions.json`, one pair per file
plus the
last version seen), or when the file is not held. If the check fails and the file is held, it is kept; the failure is
reported (the title shows the incomplete notice). The pair stored is the one seen by the run's check, so a file that was
downloaded by
a lazy first load (no run) has no pair and is downloaded once more at the next run `[CONFIRM]`. The card file downloaded
before `misc=yes` is still marked stale once (section 8).

**A5, pacer and failures.** Every network request of `FileFetcher`, the version check and the revision/manifest steps
start through one
`RequestPacer`: 10 per second, shared by all threads and hosts (the card file download is one request and is not paced
`[CONFIRM]`). Connect and read timeouts (15 s and 60 s) now exist on file downloads. HTTP 408, 429, 5xx and network
errors mean
"retry later": the file stays stale and the next launch tries again. 403 is treated the same way `[CONFIRM]` (a blocked
address answers 403; reading it as "not found" would keep stale data for good). Any other 4xx means the resource does
not
exist: for a file that is held, the stale mark is dropped and the local copy is kept; for a file that is not held, the
caller
is told (Konami ID completion records it as "not found"). A run stops after **5 failures in a row**; the files not tried
stay in the
stale list, which is saved, so the next launch continues (a success resets the count).

**A6, "not found" answers.** `not_found_cache.json` is now `{"<konamiId>": "<database_version>"}`: an answer holds while
the
ygoprodeck `database_version` is the one it was recorded under; a new version allows one more try; a manifest naming the
Konami ID (`data.card.<id>`, any value) clears it. No timer (`RETRY_DAYS` is gone). Without a known version nothing is
recorded. Entries
of the old format (timestamps) are not answers.

**A7.** A file that is held and not stale is used as it is and never requested again: `FileFetcher.fetchFile` returns
before
any request in that case (checked in the code, not changed), the ygoresources files are made stale only by a manifest
and the
ygoprodeck files only by A4.

**D1.** The compact OuicheList carries `#card data <date>` (`ouichelist.md`). The date is the `last_update` stored for
`cardinfo.json`; no line is written when it is not known.

## 10. Joins, facts, overlays and streaming (B4 to B9, implemented 20/12/2026)

Code: package `Model.Database.Source` (ported from the phone's `carddata/source/`), `StreamedCardFiles`, and the callers
`CardDatabaseManager`, `Database`, `CardInfoRefresher`, `DataBaseUpdate`.

**Decision of 20/12/2026 (confirmed by you).** `[S4-120]` Both `addresses.json` copies are identical and list the 8
languages (en, fr, ja, es, de, it, pt, ko) plus the two overlay files. The overlays (B7) are downloaded, validated,
merged
and tested, but no fact is kept in memory until the SQLite store writes `card_fact` (task C).

**B9, streaming.** `cardinfo.json` and the overlays are read with `JsonPullReader` (strict: a truncated file, a trailing
comma or text after the document is refused) and never built as a `JSONObject` tree. `FileFetcher` validates any
downloaded `.json` the same way (stricter on malformed JSON than before `[CONFIRM]`). A held card file that cannot be
read
is marked stale. A card file with no usable card is refused.

**B4 to B6, join (`CardIndexBuilder`).** Three phases, a Konami ID claimed twice stays with the first claimant:

1. `misc_info.konami_id` always wins (`KONAMI_FIELD`).
2. English name: exact, then normalised (`CardNameNormaliser`: HTML entities decoded, accents of Latin letters removed,
   case, punctuation and spaces dropped), the normalised form accepted only when exactly one English name has it
   (`EXACT_NAME`, `NORMALIZED_NAME`). Every Konami ID of the name goes to the card (B2).
3. For a card still unjoined, `card_sets[].set_code` through the print code table (`PRINT_CODE`; the table is read only
   when such a card exists). Which of a card's print codes identifies the card is `[S4-96]` `[CONFIRM]`.
   IDs `<= 0` are placeholders and are never claimed (the phone's Kotlin claimed negative name IDs: a deliberate
   difference
   `[CONFIRM]`). `BuildReport` counts each kind, lists the unjoined pass codes, the Konami IDs no card reaches, the
   conflicts, the cards where the field and the name disagree, the placeholders and the source cards skipped (no id,
   name or
   image); `CardDatabaseManager.logReport` writes it to the log at INFO. The network is asked only for the unreached IDs
   (B3); its answers are now kept in `konami_answer` (section 11).

**B8, facts.** `CardInfoReader` keeps, per card, every scalar field, the arrays joined with `|`, `banlist_info.*`, the
first
`misc_info` object as `misc_info.*`, `rarity_codes` and `cardmarket_price` (`[S4-99]`, `[S4-121]`); the daily counters
(`views`,
`viewsweek`, `upvotes`, `downvotes`) are dropped. `Database.applyFacts` fills a `Card` from them (same values as the
tree
version gave; `?` as attack gives 0; a card without `type` is skipped with a warning). The phone's `SourceReaders` must
read `rarity_codes` and `cardmarket_price` too.

**B7, overlays.** `cardinfo_genesys.json` (`format=genesys`) and `cardinfo_genesys_ocg.json` (`format=genesys%20ocg`)
are
two requests. `CardInfoOverlay.merge` never replaces a base value: a different value is kept as `<format>.<key>` and the
card gets `overlay.<format>=true`; `cardmarket_price` and `rarity_codes` of an overlay are ignored. The overlays are in
`DataBaseUpdate.VERSIONED_FILES` (one pair each in `versions.json`), are kept in the stale list like the card file, and
are fetched by `refetchOverlay`, which publishes nothing.

Known limits: the first
load can still download a stale file on the JavaFX thread (`Database` static initialisation); the print code table (4 to
21 s) may load on the building thread; the copy of this spec in the Android repository is out of date.

Not done here: C (SQLite), D3, D5.

## 11. The card store in the Desktop (task C, implemented 20/12/2026)

Code: package `Model.Database.Store` (`SqlExecutor`, `JdbcSqlExecutor`, `CardStoreSql`, `CardStore`, `SqlCardStore`,
`InMemoryCardStore`, `LanguageNames`, `PrintCodeTable`), and in `Model.Database`: `CardStores` (opens
`<databaseDir>/cards.sqlite`; a damaged file is moved aside to `cards.sqlite.damaged-<millis>` and recreated; a newer
schema is refused with a message that asks to update the program), `CardIndexSync`, `StateKeys`,
`PrintCodeImporter`. The schema text is the phone's `CardStoreSql` word for word; the test resource
`src/test/resources/card-store-schema-v1.sql` is generated from the phone's Kotlin and a test fails when the Java text
differs (`[S4-93]`). The dependency is `org.xerial:sqlite-jdbc:3.51.1.0`.

**Decisions of 20/12/2026 (confirmed by you).**
`[S4-121]` The `card_fact` keys of `[S4-99]` are `rarity_codes` (kept) and `cardmarket_price` (was proposed as
`price_cardmarket`); the table names stay those of the phone. You left the choice of the name to the author; say so if
you meant the table name `card_fact`. The phone's `SourceReaders` must read `cardmarket_price`.
`[S4-122]` The four states live in the store (`meta` keys `ygoprodeck.version.*`, `ygoresources.revision` and
`ygoresources.stale_paths`; `fetch_log`). The one-time import of the earlier files was removed under `[S4-141]`: the
files left on disk are not read. `KonamiIdToNames` and `PrintCodeToKonamiId` are fed by the store.
`[S4-123]` D3 (`20xnull` in the compact key) is deferred: it comes mostly from old saves with a code that was changed
later, nothing is done for now. D5 needs nothing.

**Cleanup of the old code (`[S4-143]`, confirmed by you, 25/12/2026).** Old code is removed as long as everything it
allowed stays possible: the JSON files that YGOPRODeck and YGOResources publish with new cards are still read and their
data stored, and each card name is identified with its language. In the code: `CardDatabaseManager`'s maps come only
from the card loading (`CardIndexSync`, store or card file); the accessors load the cards when needed.
`KonamiIdToNames.getNames(language)` gives the names of one language.

**What is in the store.** The index (cards, artworks, Konami IDs in claim order, names per language, set codes, facts
including `rarity_codes` and `misc_info.konami_id`), the Konami answers of B3 (`konami_answer`), the "not found" answers
(`fetch_log`, epoch = `database_version`), the print code table (`print_code`, one set file replaces its own rows when
it is downloaded), the versions and the revision (`meta`).

**Start.** `CardIndexSync.prepare` compares the signature of the held files (`cardinfo.json` and the 8 name indexes:
name, size, date, plus a build number) with `meta.index_signature`. When equal, the cards and the maps are read from the
store and neither the card file nor a name index is parsed. Otherwise the join is run and the index saved in one
transaction. The name index files are no longer parsed at class initialisation (they are only downloaded).

**Names (`[S4-144]`, confirmed by you, 25/12/2026).** The English name of a card is the one of the card file
(YGOPRODeck). The English name index is used only when the card file gives none: it can list several names for one
Konami ID. Empty rarity codes of the card file are ignored. The phone applies the earlier rule (read in `CardIndex.kt`,
25/12/2026); it is still to change.

**Name and print code (`[S4-145]`).** When the scanner reads a card name, the print code is looked up among the print
codes of all the Konami IDs of that card. Several Konami IDs make a name ambiguous only when they belong to different
cards.

**To confirm `[CONFIRM]`.** (a) Names are kept per card, not per Konami ID: a card takes, in each language other than
English, the name of
the first of its Konami IDs that the language's index knows, so the per-Konami-ID name maps of `KonamiIdToNames` can
differ slightly for a card whose IDs have different localised names. (b) Each English name maps to the first Konami ID
of its card. (c) `cardPasscodesList` follows the store order (pass code order) instead of the card file order. (d) The
index is not rebuilt when only a print code file changes (the print code join runs at the next rebuild). (e) The
overlays are still not merged in the production load. (f) `[S4-96]` is unchanged.

## 12. Real database suite (task 1 of Desktop 4, implemented 20/12/2026)

**What it is.** An opt-in suite run on the owner's machine, because nobody else has the real files
(`RealDatabaseAcceptanceTest`, with the helpers `RealDatabaseFigures`, `RealDatabaseFiles`, `RealDatabaseRestart` and
`RealDatabaseOpenPoints`, and `CompactKeyCheck` in `Model.CardsLists`). It checks section 6 and the "Start" rule of
section 11
on the real data. Run it with `-Dpogm.realDatabaseTests=true` (Maven: `mvn test -Dpogm.realDatabaseTests=true`;
IntelliJ: VM
options). Without the flag every test of the suite is skipped.

**Decisions (owner, 20/12/2026, defaults confirmed).**

- `[S4-124]` The suite only reads. The files of the database folder are read from disk (`ygoprodeck/cardinfo.json`,
  `ygoresources/name/<language>.json`), never downloaded (`Database.openJson` would fetch, and the start of the class
  `Database` downloads, so neither is used). The card store is used through a copy in a temporary folder. The Konami IDs
  that
  no card reaches are counted, not asked of the network. Nothing is written to the real files.
- `[S4-125]` Figures. What holds on any data is always imposed: every card is in one kind of join or unjoined (joined +
  unjoined = cards), a Konami ID belongs to one card only, the Konami ID map agrees with the cards, the index read from
  the
  store equals the index built, the second start reads the store. The exact figures of section 6 are imposed only when
  the
  folder is given with `-Dpogm.realDatabaseDir=<folder>` (a frozen copy of the files of 12/12/2026), because the files
  of
  the application are updated every day. Otherwise a table of expected, obtained and difference is written to
  `target/real-database-report.txt`.
- `[S4-126]` A real pass code is one to eight digits. The longer identifiers that some applications give before the real
  code
  is known are checked apart and reported, and do not count in "no card lost in the compact key".
- `[S4-127]` The open points (a), (b) and (c) of section 11 are measured on the real data and written in the report.
  Nothing is
  decided or promoted by the suite.
- `[S4-128]` `DatabaseTest` and `PrintCodeToKonamiIdTest` need the real files: they run only with the same flag
  (`assumeTrue`, assertions unchanged).

**What is checked, and how.**

| Rule                         | Check                                                                                                                                                                                          |
|------------------------------|------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Section 6 figures            | `RealDatabaseFigures.compute` runs `CardIndexBuilder.build` and reads the print code table of the store copy; table in the report; exact figures only on a frozen copy                         |
| Section 4 joins              | partition and one card for each Konami ID (`invariantProblems`)                                                                                                                                |
| D3, compact key              | for each real pass code, `OuicheList.cardKey` exists, `toShoppingLine` starts with the pass code, and neither contains the text `null` (`CompactKeyCheck`)                                     |
| Section 11 Start             | `RealDatabaseRestart`: first start builds and saves in a SQLite file, a second connection to the same file plays the next start with a card file and name indexes that fail the test if parsed |
| Section 11 Start, real store | the copy of the real `cards.sqlite`, when its signature is the one of the files held now, is read without parsing a file (skipped otherwise: start the application once)                       |

Not covered: the overlays (`[CONFIRM]` (e)), the choice of the PrintCode that identifies a card (`[S4-96]`).
