# Friend's Collection and Shop's Collection tabs

Status: draft. `[CONFIRM]` = deduced from code, not yet confirmed by the owner.

---

## Friend's Collection tab

### Role

Compare the OuicheList with a list of cards a third party (friend) can provide, and export the cards of the OuicheList
that this person can supply. Per the owner: the first visit to this tab (or to the OuicheList tab) loads a first
OuicheList, which is then kept up to date; it is only reloaded through the **Load** button. Since 12/12/2026
(`ouichelist.md`, `[S4-79]`) the first visit to the OuicheList tab loads the saved `OuicheListDetailed.txt` when it is
current;
the third-party **Load** reads the compact file too (`Nx` copies prefix, `[S4-80]`).

Intended (confirmed by you): compare a friend's available cards with your OuicheList **and the reverse** (what you could
give the friend from your collection, from their OuicheList). The feature was never finalized nor tested; its current
state is what this document describes. Only the friend → OuicheList direction is described below.

### Header controls

| Control                                      | Behavior (current code)                                                                                                   |
|----------------------------------------------|---------------------------------------------------------------------------------------------------------------------------|
| 3rd Party Available Cards field + **Browse** | Path read-only, set via a `.txt` file chooser.                                                                            |
| **Load** (3rd party)                         | Imports the file as a list of `CardElement`s.                                                                             |
| OuicheList field + **Browse** + **Load**     | Imports a saved OuicheList file and **replaces the global OuicheList state** (also read by the OuicheList and Shop tabs). |
| **Generate list**                            | Computes the cards of the OuicheList that the third party has.                                                            |
| **Save**                                     | Writes the result to `<Output>/3rdPartyList.txt`.                                                                         |

### Third-party file format

Plain text, one card per line, same card syntax as collection files (`printCode[,flags][|cond|rarity|tags]`). Lines
starting with `=`, `-`, `#` and empty lines are skipped. Condition and rarity are parsed but ignored by the matching.
`[S4-4]` The lines are tested without trimming and `!` lines are not skipped (My Collection's reader trims, then skips
empty, `#` and `!` lines). **Target (to validate):** one single reader for the collection format, which also keeps the
friend's Box and Category lines (needed for the "by Box" grouping); `[S4-45]` **Confirmed by you:** the friend's list
has the **same structure** as the user's, so the existing code is **reused**: most likely a **new instance of the same
object as `OwnedCardsCollection`** (or of the OuicheList / available-cards list objects); final choice at implementation
(Trello `ZztO1NSJ`).

### Generate list rules

1. Match by print code first, then the remaining cards by Konami ID.
2. One-to-one: each match consumes one element on each side, so quantities are respected.
3. Cards without Konami ID are skipped.
4. Condition and rarity are not considered. **Confirmed target: they still do not constrain the match** (a card matches
   by identity only). But when the friend's copy has a condition or rarity that is **insufficient** for the OuicheList
   slot, or **unknown**, the result card carries an **uncertainty marking**. Not implemented today. `[S4-25]` **Look and
   hover text of the marking: undecided, to be defined at implementation (confirmed by you).** `[CONFIRM]`
   "insufficient" for unset values follows the same "unset = Good" rule as the OuicheList (follows from your principle,
   not checked in code).
5. The result contains the **OuicheList's elements** (not the friend's lines).
6. Works only from a loaded OuicheList file, not from the app's own computed OuicheList. **Confirmed target: the default
   source is the app's live OuicheList** (see `ouichelist.md`, point 4: first visit generates it, then kept up to date);
   a loaded OuicheList file remains possible through the Load button. Today: file only (code differs).

### Display

**Current code:** nothing is displayed in the middle pane: no result list, no confirmation. Feedback is only logged.
**Confirmed target:** the result of "Generate list" (OuicheList cards the friend has) is shown as a list of cards in the
middle pane. **Confirmed target:** two groupings are available: **by Deck/Collection of origin** (the structure of Decks
and Collections, **the default**) and **by Box of origin**. Hovering a card shows its position in the other grouping.
**Confirmed:** "Box of origin" is the **friend's Box (and Category)** as written in the friend's file (the OuicheList's
cards are not owned, so it cannot be one of your Boxes). Today the friend-file reader skips the `=== Box ===` and
`--- Category ---` lines, so no Box information reaches the result: the reader must keep them. `[S4-28]` **Switch (
confirmed by you):** a **toggle button in the tab header**, like Compact/Detailed on the OuicheList. The empty-state
text is **not decided, to be defined at implementation** (confirmed by you, `[S4-50]`).

### Interactions

No tab-specific menu, shortcut or scanner. Shared FilterPane and right pane are present. Ctrl+S does nothing on this
tab. **Confirmed target:** Ctrl+S saves the result (same action as the Save button). If no output file has been chosen
yet, a save popup opens first for the first save (default path as described in `my-collection.md`, "Where the path comes
from"). **Confirmed:** Save or Ctrl+S with **no generated result** shows an **information message** (nothing to save),
instead of failing silently (an NPE is logged today, see defect 2).

### Known defects (candidate Kanban tickets)

1. Generate with no third-party file chosen throws an NPE (logged only). Two `//TODO fenêtre erreur` mark the missing
   error dialogs.
2. Save before Generate throws an NPE (logged only).
3. The Save button is not stored in the `saveButton` field. `[S4-5]` Implementation detail, not a user-visible defect:
   the `SharedCollectionTab` field is what lets the Ctrl+S wiring reach the button; to be handled with the Ctrl+S target
   (card `baj9T6iK`), no ticket of its own.
4. `importOuicheList` problems: the `---Collection` header check never matches the written header; the "Decks" section
   branch is unreachable; empty lines become empty `CardElement`s. `[S4-6]` Detail: the writer pads the header
   (`---Collection----------`) while the reader tests `equals("---Collection")`; the `===Decks===…` header is caught by
   the first `startsWith("===")` branch, so standalone decks come back as a fake Collection (Trello `9jhuzwhI`; the
   standalone-deck part is also in `3l9QfyN6`).
5. Indented comment lines in the third-party file are parsed as cards. `[S4-7]` Root cause: a dedicated reader with
   rules different from My Collection's (no trim, `!` lines not skipped, whitespace-only lines kept); see the file
   format section (Trello `ZztO1NSJ`).
6. Result not displayed anywhere.

---

## Shop's Collection tab

### Role

Search two online shops for cards of the OuicheList that are below a maximum price, and list the offers.

### Header controls

| Control                          | Behavior (current code)                                                                              |
|----------------------------------|------------------------------------------------------------------------------------------------------|
| **Max price (€)**                | Default `0.30`. Accepts `,` or `.`. Invalid or non-positive value: red border and message.           |
| **UltraJeux**                    | Scrapes ultrajeux.com.                                                                               |
| **CardMarket** + seller dropdown | Scrapes the offers of one CardMarket seller. The dropdown holds one hard-coded seller ("DateACard"). |

Before scraping, My Collection and the Decks directory are loaded if needed and the OuicheList is computed. If it is
empty: "The OuicheList is empty — nothing to scrape against."

### UltraJeux

- Plain HTTP scraping (Jsoup), edition by edition, 1 s + 0–2 s delay per request, price cap applied client-side.
- Matching: print code → Konami ID, then normalized EN/FR name. Not per condition.
- Output file `<Output>/ListeUltraJeux.txt`; results sorted by price, same-card copies grouped.

### CardMarket

- Uses a Python sidecar (`python/cardmarket_bridge.py`, SeleniumBase UC mode, **visible Chrome**) over line-delimited
  JSON.
- Walks the seller's Singles offers. If the list reaches the "300+ results" cap, it splits by expansion, then rarity,
  then A–Z/Z–A sweeps.
- Random polite delay before each fetch (0.5 s + 0–4.5 s). A full run on a large OuicheList can take hours.
- Cloudflare challenge: dialog "Cloudflare needs manual verification" with Retry / Stop (Stop aborts the run).
- Matching: **name only** (normalized EN/FR), price re-checked client-side. **Confirmed: name-only matching stays** for
  CardMarket, because the CardMarket page only exposes the card name (so the rule legitimately differs from UltraJeux).
  `[S4-31]` **Confirmed by you: no disambiguation.** Every offer matching the price criteria is displayed, whatever
  their number; expansion and rarity are not used to match.
- Output file `<Output>/ListeCardMarket_DateACard.txt`, plus debug dumps.
- Requires Python on PATH as `python`, the `seleniumbase` package, Chrome. No requirements file. `[S4-34]` **Confirmed
  by you:** a **single `python/requirements.txt`** will cover both Python scripts (`cardmarket_bridge.py`:
  `seleniumbase`; `card_scanner_bridge.py`: `cv2` and `rapidocr`). **Versions: to be defined later** (the tested
  versions work; newer ones may bring security or performance gains but must be tested first, and the code may need
  updating). Trello `drtjTQ6R`.

### Display

A list of results under "N result(s) — same-card copies are grouped together". Each row: image, name (FR, else EN),
price, "(copy N)", "× N wanted". Click opens the offer in the system browser.

### Known defects (candidate Kanban tickets)

1. Scraping runs on the UI thread: the app freezes, and the "Scraping…" label never repaints. CardMarket can freeze it
   for hours. **Confirmed target:** scraping runs in the background with a progress bar and a Cancel button; no action
   blocks the UI (see shared-layout.md). The Cloudflare dialog must then be shown without blocking the scrape thread
   logic.
2. If the Python process cannot start, the UI shows "0 results" with no error.
3. Seller list hard-coded to one entry. `[S4-29]` **Confirmed target:** the seller list is **user-editable** (add and
   remove sellers); where it is stored is not decided `[CONFIRM]`.
4. Matching rules differ between the two shops.
5. UltraJeux price cap hard-coded in the URL (`prix_ref_max=30`), independent of the field (Trello `Lf2Udgsb`).
6. **Confirmed target:** the Max price field drives the **server-side** price filter in the URL as well, for both shops
   (UltraJeux `prix_ref_max`, CardMarket `maxPrice`), in addition to the client-side re-check. `[S4-8]` **Corrected:**
   CardMarket already does it (`CardMarketOffersUrl` / `buildBaseQueryString(maxPrice)` take the field value; there is
   no hard-coded `maxPrice=0.30`). Only UltraJeux is hard-coded (defect 5).
7. Dead code: direct-Selenium path in the CardMarket scraper, duplicate `ShopResultEntry`, deprecated
   `normalizeForCompare`. `[S4-35]` **Rule confirmed by you:** dead and useless code is **removed**; the only exception
   is code that may be reused by a planned feature, in which case the useful part is kept as a `TODO` comment with an
   explanation (Trello `y7tbbMLc`).
8. The shop result rows are not cards: no selection, drag or context menu. `[S4-30]` **Confirmed by you: the current
   list display stays unchanged** (result rows, click opens the offer); this is therefore **not a defect to fix**.

## Points to validate

1. Friend tab: live OuicheList as source, condition/rarity in matching, result display. (Ctrl+S: resolved, see
   "Interactions" above.)
2. Shop tab: result display: current list kept (confirmed, defect 8); **offers per condition** (`[S4-32]` confirmed by
   you: **show the offer's condition, without filtering**; today neither scraper reads a condition, no condition field
   in `ShopResultEntry`; `[CONFIRM]` that the shop pages expose it); background execution with a progress bar and cancel
   (confirmed, defect 1).
3. Seller list: user-editable (confirmed by you, see defect 3).
4. Max price: **global, one field** (`[S4-33]` confirmed by you, as today).
5. **Friend's tab, reverse direction** (confirmed by you, `[S4-26]`): the user loads the **friend's OuicheList**; the
   result is **your owned copies (My Collection) that match it**. Not described nor identified in the code inventory
   (not implemented today). `[CONFIRM]` file format of the friend's OuicheList (assumed: the OuicheList file read by
   `importOuicheList`), the UI (second Generate button or a mode), and whether condition/rarity uncertainty marking
   applies the same way.
6. **Friend's tab, list exchange** (confirmed by you, `[S4-27]`): **manual file hand-over for now**, and **most likely a
   server later** (you own a server). Open questions for that step, none decided: a dedicated transfer application, or
   running PotOfGreed Manager on the server as a web app; the mobile version would almost certainly be a simplified app
   (scanner only) with the card database and the lists updated by hand or through the server; and **security**
   (identifiers, certificates). Trello backlog: "Gestion OuicheListes amis : serveur ?".
