"""Builds the manual print code files from the results of the audit and of Yugipedia (card-database.md section 7
point 5, [S4-138]).

`export` writes target/print-code-review.csv: only the print codes that need a decision (the two sources differ, the
page states no Konami ID, Yugipedia has no page for a candidate, one print code may name two cards). The owner fills
the column "decision": y (the value of Yugipedia), c (the candidate), a Konami ID, several separated by |, or nothing
(the code is left out). A new export keeps the decisions already entered.

`apply` writes Database/printcode_manual/<set>-<region>.json from the values that need no decision and from the
decisions. An invalid decision stops it before anything is written.

    python python/print_code_review.py export
    python python/print_code_review.py apply
"""
import argparse
import csv
import json
import re
import sqlite3
import sys
import urllib.parse
from collections import defaultdict
from pathlib import Path

from print_code_audit import PRINT_CODE, read_set_files

WIKI_URL = "https://yugipedia.com/wiki/"
ACCEPTED_STATUSES = ("confirmed by the earlier candidate", "found", "found by name", "found, not in the card store")
COLUMNS = ["print_code", "reason", "link", "yugipedia_page", "yugipedia_id", "candidate_id", "candidate_name", "origin",
           "decision"]

PREVIOUS_DIFFERENCE = re.compile(r"^\s+(\S+): previous (\d+), current (\d+)\s*$", re.MULTILINE)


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


def read_previous_differences(audit_file):
    """Returns the codes that the earlier copies give to another card, as collision rows (from print-code-audit.txt)."""
    if not audit_file.is_file():
        return []
    text = audit_file.read_text(encoding="utf-8", errors="replace")
    return [{"print_code": print_code, "konami_ids": f"{current}|{previous}", "english_names": "earlier copy differs"}
            for print_code, previous, current in PREVIOUS_DIFFERENCE.findall(text)]


def review_rows(report, cache, candidates, collisions, prefilled, held):
    """Returns {print code: row} of the codes that need a decision."""
    rows = {}

    def add(print_code, reason, candidate_id):
        answer = cache.get(print_code) or {}
        title = answer.get("title", "")
        rows[print_code] = {
            "print_code": print_code, "reason": reason,
            "link": WIKI_URL + urllib.parse.quote((title or print_code).replace(" ", "_")),
            "yugipedia_page": title, "yugipedia_id": str(answer.get("database_id") or ""),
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
    for row in collisions:
        konami_ids = [konami_id for konami_id in row["konami_ids"].split("|") if konami_id]
        first = str(held.get(row["print_code"], ""))
        # The card of the set files comes first in a list ([S4-131]).
        konami_ids.sort(key=lambda konami_id: konami_id != first)
        add(row["print_code"], "may name two cards: " + row["english_names"], "|".join(konami_ids))
    return rows


def parse_decision(row):
    """Returns the Konami ID, the list of Konami IDs or None of one reviewed row; raises ValueError when invalid."""
    decision = (row.get("decision") or "").strip()
    if not decision:
        return None
    if decision.lower() in ("y", "c"):
        decision = (row.get("yugipedia_id" if decision.lower() == "y" else "candidate_id") or "").strip()
    konami_ids = [int(part) for part in decision.split("|")]
    if not PRINT_CODE.match(row["print_code"]):
        raise ValueError("not a print code, maybe changed by the spreadsheet")
    return konami_ids[0] if len(konami_ids) == 1 else konami_ids


def collect_values(report, review):
    """Returns (values needing no decision, decided values, error messages)."""
    in_review = {row["print_code"] for row in review}
    accepted = {row["print_code"]: int(row["konami_id"]) for row in report
                if row["status"] in ACCEPTED_STATUSES and row["print_code"] not in in_review}
    decided, errors = {}, []
    for line, row in enumerate(review, start=2):
        try:
            value = parse_decision(row)
        except ValueError as error:
            errors.append(f"line {line}, {row['print_code']}, decision '{row.get('decision')}': {error}")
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


def export(arguments):
    report = read_csv(arguments.output / "yugipedia-report.csv")
    if not report:
        sys.exit("No yugipedia-report.csv: run print_code_yugipedia.py first.")
    cache_file = arguments.output / "yugipedia_cache" / "codes.json"
    cache = json.loads(cache_file.read_text(encoding="utf-8")) if cache_file.is_file() else {}
    candidates = {row["print_code"]: row for row in read_csv(arguments.output / "print-code-candidates.csv")}
    held = read_set_files(arguments.database / "ygoresources" / "printcode")
    collisions = read_previous_differences(arguments.output / "print-code-audit.txt")
    collisions += read_csv(arguments.output / "print-code-collisions.csv")
    rows = review_rows(report, cache, candidates, collisions,
                       read_json_folder(arguments.output / "printcode_prefill"), held)
    review_file = arguments.output / "print-code-review.csv"
    for previous in read_csv(review_file):
        if previous.get("decision") and previous["print_code"] in rows:
            rows[previous["print_code"]]["decision"] = previous["decision"]
    names = read_names(arguments.database / "cards.sqlite")
    for row in rows.values():
        row["candidate_name"] = " | ".join(names.get(konami_id, "") for konami_id in row["candidate_id"].split("|"))
    with open(review_file, "w", newline="", encoding="utf-8-sig") as handle:
        writer = csv.DictWriter(handle, COLUMNS, delimiter=";")
        writer.writeheader()
        writer.writerows(sorted(rows.values(), key=lambda row: (row["reason"], row["origin"], row["print_code"])))
    print(f"{len(rows)} print codes to review in {review_file}")


def apply(arguments):
    report = read_csv(arguments.output / "yugipedia-report.csv")
    review = read_csv(arguments.output / "print-code-review.csv")
    if not report or not review:
        sys.exit("Run export first.")
    if not arguments.manual.is_dir():
        sys.exit(f"{arguments.manual} does not exist: add the submodule first.")
    accepted, decided, errors = collect_values(report, review)
    if errors:
        sys.exit("Nothing written.\n" + "\n".join(errors))
    file_count = write_manual_files(arguments.manual, accepted, decided)
    print(f"{len(accepted)} values without decision, {len(decided)} decided, {file_count} files in {arguments.manual}")


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("step", choices=("export", "apply"))
    parser.add_argument("--database", type=Path, default=Path("Database"))
    parser.add_argument("--manual", type=Path, default=Path("Database/printcode_manual"))
    parser.add_argument("--output", type=Path, default=Path("target"))
    arguments = parser.parse_args()
    (export if arguments.step == "export" else apply)(arguments)


if __name__ == "__main__":
    main()
