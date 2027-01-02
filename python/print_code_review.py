"""Builds the manual print code files from the results of the audit and of Yugipedia (card-database.md section 7
point 5, [S4-138], [S4-139]).

`export` writes two files in target/:
- print-code-conflicts.csv: the print codes for which the sources name different cards, or one source names several. One
  column per source. The column "decision" takes the name of a source column, a Konami ID, several separated by |, or
  nothing (nothing is written).
- print-code-review.csv: the other print codes that need a decision (the page states no Konami ID, Yugipedia has no page
  for a candidate). The column "decision" takes y (the value of Yugipedia), c (the candidate), a Konami ID, several
  separated by |, or nothing (the code is left out).
Decisions are kept in decisions.csv, in the manual folder, even for a code that leaves the CSV files. The column
"status" says "new" for a row that no `apply` has seen yet (new rows come first), else "decided" or "left empty".

`widths` writes target/print-code-widths.csv: the print codes whose number has fewer digits than at least
80 % of the codes of the same set and letters ([S4-142]), with the expected code. It rewrites no other file. The column "decision" takes y (write
the Konami ID of the column konami_id under the expected code), a Konami ID, several separated by |, or nothing.

`apply` writes Database/printcode_manual/<set>-<region>.json from the values that need no decision and from the
decisions of both files. An invalid decision stops it before anything is written.

    python python/print_code_audit.py --previous <older set files>
    python python/print_code_review.py export
    python python/print_code_review.py widths
    python python/print_code_review.py apply
"""
import argparse
import csv
import json
import sqlite3
import sys
import urllib.parse
from collections import defaultdict
from pathlib import Path

from print_code_audit import EUROPEAN_REGIONS, PRINT_CODE, read_set_files
from print_code_yugipedia import identify, read_name_index

WIKI_URL = "https://yugipedia.com/wiki/"
ACCEPTED_STATUSES = ("confirmed by the earlier candidate", "found", "found by name", "found, not in the card store")
LEDGER_NAME = "decisions.csv"
LEDGER_COLUMNS = ["file", "print_code", "decision", "reviewed"]
COLUMNS = ["status", "print_code", "reason", "link", "yugipedia_page", "yugipedia_id", "candidate_id", "candidate_name",
           "origin",
           "decision"]
SOURCES = ["set_files", "manual", "previous_copy", "ygoprodeck", "other_language", "yugipedia"]
SERIES_SHARE = 0.8
WIDTH_COLUMNS = ["status", "print_code", "expected_code", "konami_id", "card_name", "expected_known", "decision"]
CONFLICT_COLUMNS = ["status", "print_code", "link", *SOURCES, "card_names", "decision"]

def read_csv(path):
    """Returns the rows of a CSV file written by these tools, or saved again by a spreadsheet with ; or ,."""
    if not path.is_file():
        return []
    text = path.read_text(encoding="utf-8-sig", errors="replace")
    header = text.split("\n", 1)[0]
    delimiter = ";" if header.count(";") > header.count(",") else ","
    return list(csv.DictReader(text.splitlines(), delimiter=delimiter))


def read_json_folder(folder):
    content = {}
    if folder.is_dir():
        for path in sorted(folder.glob("*.json")):
            content.update(json.loads(path.read_text(encoding="utf-8")))
    return content


def read_names(store_file):
    """Returns {Konami ID as text: English name}."""
    if not store_file.is_file():
        return {}
    connection = sqlite3.connect(store_file.resolve().as_uri() + "?mode=ro", uri=True)
    try:
        rows = connection.execute("SELECT konami.konami_id, card.name_en FROM konami "
                                  "JOIN card ON card.passcode = konami.passcode")
        return {str(konami_id): name for konami_id, name in rows}
    finally:
        connection.close()


def read_card_store(store_file):
    """Returns ({Konami ID: pass code}, {print code: Konami IDs of YGOPRODeck})."""
    if not store_file.is_file():
        return {}, {}
    connection = sqlite3.connect(store_file.resolve().as_uri() + "?mode=ro", uri=True)
    try:
        pass_codes, konami_id_by_pass_code = {}, {}
        for konami_id, pass_code in connection.execute("SELECT konami_id, passcode FROM konami ORDER BY konami_id"):
            pass_codes[konami_id] = pass_code
            konami_id_by_pass_code.setdefault(pass_code, konami_id)
        ygoprodeck = defaultdict(set)
        for pass_code, print_code in connection.execute("SELECT passcode, set_code FROM card_set"):
            if pass_code in konami_id_by_pass_code:
                ygoprodeck[print_code.strip().upper()].add(konami_id_by_pass_code[pass_code])
    finally:
        connection.close()
    return pass_codes, {print_code: sorted(konami_ids) for print_code, konami_ids in ygoprodeck.items()}


def read_values(folder):
    """Returns {print code: list of Konami IDs} of the set files of a folder, lists kept whole."""
    values = {}
    if folder.is_dir():
        for path in sorted(folder.glob("*.json")):
            try:
                for key, value in json.loads(path.read_text(encoding="utf-8")).items():
                    if value is not None:
                        print_code = (key if "-" in key else path.stem + key).upper()
                        values[print_code] = [int(part) for part in (value if isinstance(value, list) else [value])]
            except (OSError, ValueError, TypeError, AttributeError) as error:
                print(f"Unreadable set file {path}: {error}")
    return values


def other_language_values(print_codes, sources):
    """Returns {print code: Konami IDs of the same number in the other European languages}, for the codes that neither
    the set files nor the manual files hold."""
    positions = defaultdict(lambda: defaultdict(set))
    for source in (sources["set_files"], sources["ygoprodeck"]):
        for print_code, konami_ids in source.items():
            match = PRINT_CODE.match(print_code)
            if match and match.group(2) in EUROPEAN_REGIONS:
                prefix, region, digits = match.groups()
                positions[(prefix, int(digits))][region].update(konami_ids)
    values = {}
    for print_code in print_codes:
        match = PRINT_CODE.match(print_code)
        if not match or match.group(2) not in EUROPEAN_REGIONS:
            continue
        if print_code in sources["set_files"] or print_code in sources["manual"]:
            continue
        prefix, region, digits = match.groups()
        konami_ids = set()
        for other_region, other_ids in positions.get((prefix, int(digits)), {}).items():
            if other_region != region:
                konami_ids.update(other_ids)
        if konami_ids:
            values[print_code] = sorted(konami_ids)
    return values


def find_conflicts(sources, pass_codes, extra_codes=()):
    """Returns {print code: {source: Konami IDs}} where the sources name different cards, or one names several.

    Two Konami IDs of the same pass code are the same card.
    """
    print_codes = set(extra_codes)
    for name, values in sources.items():
        # A print code held by the set files alone cannot conflict.
        if name != "set_files":
            print_codes.update(values)
    print_codes.update(code for code, konami_ids in sources["set_files"].items() if len(konami_ids) > 1)
    sources = {**sources, "other_language": other_language_values(print_codes, sources)}
    conflicts = {}
    for print_code in print_codes:
        values = {name: sources[name][print_code] for name in SOURCES if print_code in sources.get(name, {})}
        cards = {frozenset(pass_codes.get(konami_id, -konami_id) for konami_id in konami_ids)
                 for konami_ids in values.values()}
        if len(cards) > 1 or any(len(card) > 1 for card in cards):
            conflicts[print_code] = values
    return conflicts


def width_rows(sources):
    """Returns {print code: row} of the outliers of a series: the codes whose number is not as wide as nearly all the
    numbers of the same set and the same letters ([S4-142]). The letters separate the special cards from the others."""
    values = defaultdict(dict)
    for name, source in sources.items():
        for print_code, konami_ids in source.items():
            values[print_code][name] = konami_ids
    widths = defaultdict(lambda: defaultdict(int))
    for print_code in values:
        match = PRINT_CODE.match(print_code)
        if match:
            widths[match.group(1, 2)][len(match.group(3))] += 1
    rows = {}
    for print_code, held in values.items():
        match = PRINT_CODE.match(print_code)
        if not match:
            continue
        prefix, region, digits = match.groups()
        counts = widths[(prefix, region)]
        width = max(counts, key=lambda size: (counts[size], size))
        expected = f"{prefix}-{region}{int(digits):0{width}d}"
        if len(digits) >= width or counts[width] < SERIES_SHARE * sum(counts.values()):
            continue
        rows[print_code] = {"print_code": print_code, "expected_code": expected,
                            "konami_id": joined_ids(held.values()), "card_name": "",
                            "expected_known": joined_ids(values.get(expected, {}).values()), "decision": ""}
    return rows


def joined_ids(id_lists):
    return "|".join(str(konami_id) for konami_id in dict.fromkeys(i for ids in id_lists for i in ids))


def width_decisions(rows):
    """Returns ({expected print code: value}, errors) of the decisions of the width file."""
    decided, errors = {}, []
    for line, row in enumerate(rows, start=2):
        decision = (row.get("decision") or "").strip()
        if not decision:
            continue
        try:
            if decision.lower() == "y":
                decision = row["konami_id"]
            decided[row["expected_code"]] = to_value({"print_code": row["expected_code"]}, decision)
        except ValueError as error:
            errors.append(f"widths line {line}, {row['print_code']}, decision '{row['decision']}': {error}")
    return decided, errors


def conflict_row(print_code, values, title, names):
    konami_ids = dict.fromkeys(konami_id for name in SOURCES for konami_id in values.get(name, []))
    row = {name: "|".join(str(konami_id) for konami_id in values.get(name, [])) for name in SOURCES}
    row.update(print_code=print_code, link=WIKI_URL + urllib.parse.quote((title or print_code).replace(" ", "_")),
               card_names=" | ".join(f"{konami_id} = {names.get(str(konami_id), '?')}" for konami_id in konami_ids),
               decision="")
    return row


def review_rows(report, cache, candidates, prefilled, held, settled, yugipedia):
    """Returns {print code: row} of the codes that need a decision and are not in the conflict file."""
    rows = {}

    def add(print_code, reason, candidate_id):
        if print_code in settled:
            return
        title = (cache.get(print_code) or {}).get("title", "")
        rows[print_code] = {
            "print_code": print_code, "reason": reason,
            "link": WIKI_URL + urllib.parse.quote((title or print_code).replace(" ", "_")),
            "yugipedia_page": title, "yugipedia_id": "|".join(str(i) for i in yugipedia.get(print_code, [])),
            "candidate_id": candidate_id, "origin": candidates.get(print_code, {}).get("candidate_origin", ""),
            "decision": ""}

    for row in report:
        status = row["status"]
        if status.startswith("conflict"):
            add(row["print_code"], "the two sources differ", row["konami_id"])
        elif status in ("page without a Konami ID or a known card name", "name shared by several cards"):
            add(row["print_code"], "page without Konami ID", row["konami_id"])
        elif status == "no page on Yugipedia" and row["konami_id"]:
            add(row["print_code"], "no page on Yugipedia", row["konami_id"])
    asked = {row["print_code"] for row in report}
    for print_code, konami_id in prefilled.items():
        if konami_id is not None and print_code not in asked and print_code not in held and PRINT_CODE.match(
                print_code):
            add(print_code, "not asked to Yugipedia", str(konami_id))
    return rows


def parse_conflict_decision(row):
    """Returns the Konami ID, the list of Konami IDs or None of one conflict row; raises ValueError when invalid."""
    decision = (row.get("decision") or "").strip()
    if not decision:
        return None
    if decision.lower() in SOURCES:
        decision = (row.get(decision.lower()) or "").strip()
        if not decision:
            raise ValueError("this source has no value")
    return to_value(row, decision)


def to_value(row, decision):
    konami_ids = [int(part) for part in decision.split("|")]
    if not PRINT_CODE.match(row["print_code"]):
        raise ValueError("not a print code, maybe changed by the spreadsheet")
    return konami_ids[0] if len(konami_ids) == 1 else konami_ids


def parse_decision(row):
    """Returns the Konami ID, the list of Konami IDs or None of one reviewed row; raises ValueError when invalid."""
    decision = (row.get("decision") or "").strip()
    if not decision:
        return None
    if decision.lower() in ("y", "c"):
        decision = (row.get("yugipedia_id" if decision.lower() == "y" else "candidate_id") or "").strip()
    return to_value(row, decision)


def collect_values(report, review, conflicts=()):
    """Returns (values needing no decision, decided values, error messages)."""
    in_review = {row["print_code"] for row in [*review, *conflicts]}
    accepted = {row["print_code"]: int(row["konami_id"]) for row in report
                if row["status"] in ACCEPTED_STATUSES and row["print_code"] not in in_review}
    decided, errors = {}, []
    for file_name, rows, parse in (("review", review, parse_decision),
                                   ("conflicts", conflicts, parse_conflict_decision)):
        for line, row in enumerate(rows, start=2):
            try:
                value = parse(row)
            except ValueError as error:
                errors.append(
                    f"{file_name} line {line}, {row['print_code']}, decision '{row.get('decision')}': {error}")
                continue
            if value is not None:
                decided[row["print_code"]] = value
    return accepted, decided, errors


def write_manual_files(folder, accepted, decided):
    """Adds the values to the manual files; a value already there is only replaced by a decision."""
    files = defaultdict(dict)
    for print_code in {**accepted, **decided}:
        match = PRINT_CODE.match(print_code)
        if not match:
            continue
        prefix, region, _ = match.groups()
        files[f"{prefix}-{region}" if region else prefix][print_code] = decided.get(print_code,
                                                                                    accepted.get(print_code))
    for name, values in files.items():
        path = folder / f"{name}.json"
        content = json.loads(path.read_text(encoding="utf-8")) if path.is_file() else {}
        for print_code, value in values.items():
            if print_code in decided or content.get(print_code) is None:
                content[print_code] = value
        path.write_text(json.dumps(dict(sorted(content.items())), indent=2) + "\n", encoding="utf-8")
    return len(files)


def keep_decisions(rows, previous_rows):
    for previous in previous_rows:
        if previous.get("decision") and previous["print_code"] in rows:
            rows[previous["print_code"]]["decision"] = previous["decision"]


def carry_review_decisions(conflicts, review_file_rows):
    """Moves to the conflict rows the decisions entered in the review file before the code became a conflict."""
    for previous in review_file_rows:
        row = conflicts.get(previous["print_code"])
        if row is None or row["decision"]:
            continue
        try:
            value = parse_decision(previous)
        except ValueError:
            continue
        if value is not None:
            row["decision"] = "|".join(str(i) for i in value) if isinstance(value, list) else str(value)


def write_rows(path, columns, rows):
    with open(path, "w", newline="", encoding="utf-8-sig") as handle:
        writer = csv.DictWriter(handle, columns, delimiter=";")
        writer.writeheader()
        writer.writerows(rows)


def read_ledger(folder):
    """Returns {(file, print code): row} of every code listed so far. It is kept with the manual files, so that it is
    versioned with them and does not depend on the reports."""
    return {(row["file"], row["print_code"]): row for row in read_csv(folder / LEDGER_NAME)}


def absorb(ledger, file_name, csv_rows):
    """Takes the decisions of a CSV file into the ledger; an emptied cell removes the decision."""
    for row in csv_rows:
        entry = ledger.setdefault((file_name, row["print_code"]),
                                  {"file": file_name, "print_code": row["print_code"], "reviewed": ""})
        entry["decision"] = (row.get("decision") or "").strip()


def restore(ledger, file_name, rows):
    """Puts back the earlier decisions in the new rows, marks each row and returns them, the new ones first.

    A row is "new" until a run of `apply` that listed it; then it is "decided" or "left empty"."""
    for print_code, row in rows.items():
        entry = ledger.setdefault((file_name, print_code), {"file": file_name, "print_code": print_code,
                                                            "decision": "", "reviewed": ""})
        row["decision"] = entry["decision"] or row["decision"]
        # A conflict the manual files already answer was decided before the ledger existed.
        if not row["decision"] and entry["reviewed"] != "y" and file_name == "conflicts" and row["manual"]:
            row["decision"] = "manual"
            entry["reviewed"] = "y"
        entry["decision"] = row["decision"]
        row["status"] = "new" if entry["reviewed"] != "y" else "decided" if row["decision"] else "left empty"
    return sorted(rows.values(), key=lambda row: (row["status"] != "new", row.get("reason", ""),
                                                  row.get("origin", ""), row["print_code"]))


def write_ledger(folder, ledger):
    write_rows(folder / LEDGER_NAME, LEDGER_COLUMNS, [ledger[key] for key in sorted(ledger)])


def export(arguments):
    report = read_csv(arguments.output / "yugipedia-report.csv")
    # An empty report is normal once there is nothing left to ask.
    if not (arguments.output / "yugipedia-report.csv").is_file():
        sys.exit("No yugipedia-report.csv: run print_code_yugipedia.py first.")
    previous_file = arguments.output / "print-code-previous.csv"
    if not previous_file.is_file():
        sys.exit("No print-code-previous.csv: run print_code_audit.py again, with --previous <older set files>.")
    store_file = arguments.database / "cards.sqlite"
    set_folder = arguments.database / "ygoresources" / "printcode"
    held = read_set_files(set_folder)
    if not store_file.is_file() or not held:
        sys.exit(f"Card store or set files not found in {arguments.database}. Use --database.")
    cache_file = arguments.output / "yugipedia_cache" / "codes.json"
    cache = json.loads(cache_file.read_text(encoding="utf-8")) if cache_file.is_file() else {}
    candidates = {row["print_code"]: row for row in read_csv(arguments.output / "print-code-candidates.csv")}
    pass_codes, ygoprodeck = read_card_store(store_file)
    name_index = read_name_index(store_file)
    yugipedia = {}
    for print_code, answer in cache.items():
        konami_id = identify(answer, name_index, set(pass_codes))[1]
        if konami_id is not None:
            yugipedia[print_code] = [konami_id]
    sources = {"set_files": read_values(set_folder), "manual": read_values(arguments.manual),
               "previous_copy": {row["print_code"]: [int(row["konami_id"])] for row in read_csv(previous_file)},
               "ygoprodeck": ygoprodeck, "yugipedia": yugipedia}
    names = read_names(store_file)
    conflicts = {print_code: conflict_row(print_code, values, (cache.get(print_code) or {}).get("title", ""), names)
                 for print_code, values in find_conflicts(sources, pass_codes, candidates).items()}
    rows = review_rows(report, cache, candidates, read_json_folder(arguments.output / "printcode_prefill"), held,
                       conflicts, yugipedia)
    review_file = arguments.output / "print-code-review.csv"
    conflict_file = arguments.output / "print-code-conflicts.csv"
    previous_review = read_csv(review_file)
    ledger = read_ledger(arguments.manual)
    absorb(ledger, "review", previous_review)
    absorb(ledger, "conflicts", read_csv(conflict_file))
    earlier_review = [entry for (file_name, _), entry in ledger.items() if file_name == "review"]
    keep_decisions(conflicts, read_csv(conflict_file))
    carry_review_decisions(conflicts, previous_review)
    keep_decisions(rows, earlier_review)
    for row in rows.values():
        row["candidate_name"] = " | ".join(names.get(konami_id, "") for konami_id in row["candidate_id"].split("|"))
    conflict_rows = restore(ledger, "conflicts", conflicts)
    new_rows = restore(ledger, "review", rows)
    write_rows(conflict_file, CONFLICT_COLUMNS, conflict_rows)
    write_rows(review_file, COLUMNS, new_rows)
    if arguments.manual.is_dir():
        write_ledger(arguments.manual, ledger)
    for name, values in sources.items():
        print(f"  {name}: {len(values)} print codes")
    for label, listed, file in (("conflicts", conflict_rows, conflict_file),
                                ("other print codes to review", new_rows, review_file)):
        print(f"{len(listed)} {label} ({sum(row['status'] == 'new' for row in listed)} new) in {file}")


def widths(arguments):
    store_file = arguments.database / "cards.sqlite"
    set_folder = arguments.database / "ygoresources" / "printcode"
    set_values = read_values(set_folder)
    if not store_file.is_file() or not set_values:
        sys.exit(f"Card store or set files not found in {arguments.database}. Use --database.")
    cache_file = arguments.output / "yugipedia_cache" / "codes.json"
    cache = json.loads(cache_file.read_text(encoding="utf-8")) if cache_file.is_file() else {}
    previous = read_csv(arguments.output / "print-code-previous.csv")
    rows = width_rows({
        "set_files": set_values, "manual": read_values(arguments.manual),
        "previous_copy": {row["print_code"]: [int(row["konami_id"])] for row in previous},
        "ygoprodeck": read_card_store(store_file)[1],
        "yugipedia": {code: [int(answer["database_id"])] for code, answer in cache.items()
                      if answer and answer.get("database_id")}})
    width_file = arguments.output / "print-code-widths.csv"
    ledger = read_ledger(arguments.manual)
    absorb(ledger, "widths", read_csv(width_file))
    names = read_names(store_file)
    for row in rows.values():
        row["card_name"] = " | ".join(names.get(i, "") for i in row["konami_id"].split("|"))
    write_rows(width_file, WIDTH_COLUMNS, restore(ledger, "widths", rows))
    if arguments.manual.is_dir():
        write_ledger(arguments.manual, ledger)
    unknown = sum(not row["expected_known"] for row in rows.values())
    print(f"{len(rows)} codes with another width in {width_file}, {unknown} whose expected code is unknown")


def apply(arguments):
    report = read_csv(arguments.output / "yugipedia-report.csv")
    review_file = arguments.output / "print-code-review.csv"
    conflict_file = arguments.output / "print-code-conflicts.csv"
    if not (
            arguments.output / "yugipedia-report.csv").is_file() or not review_file.is_file() or not conflict_file.is_file():
        sys.exit("Run export first.")
    if not arguments.manual.is_dir():
        sys.exit(f"{arguments.manual} does not exist: add the submodule first.")
    accepted, decided, errors = collect_values(report, read_csv(review_file), read_csv(conflict_file))
    width_values, width_errors = width_decisions(read_csv(arguments.output / "print-code-widths.csv"))
    decided.update(width_values)
    errors += width_errors
    if errors:
        sys.exit("Nothing written.\n" + "\n".join(errors))
    file_count = write_manual_files(arguments.manual, accepted, decided)
    ledger = read_ledger(arguments.manual)
    for file_name in ("review", "conflicts", "widths"):
        listed = read_csv(arguments.output / f"print-code-{file_name}.csv")
        absorb(ledger, file_name, listed)
        for row in listed:
            ledger[(file_name, row["print_code"])]["reviewed"] = "y"
    write_ledger(arguments.manual, ledger)
    print(f"{len(accepted)} values without decision, {len(decided)} decided, {file_count} files in {arguments.manual}")


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("step", choices=("export", "widths", "apply"))
    parser.add_argument("--database", type=Path, default=Path("Database"))
    parser.add_argument("--manual", type=Path, default=Path("Database/printcode_manual"))
    parser.add_argument("--output", type=Path, default=Path("target"))
    arguments = parser.parse_args()
    {"export": export, "widths": widths, "apply": apply}[arguments.step](arguments)


if __name__ == "__main__":
    main()
