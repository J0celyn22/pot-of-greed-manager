"""Read-only measure of the print codes missing from the ygoresources set files.

Reads cards.sqlite (opened read-only), the set files, the manual set files and,
optionally, application logs. Writes only in --output: two report files and
printcode_prefill/<set>.json, one per set and language, to check by hand. Each
entry is "full print code": Konami ID, or null when there is no candidate. Values
already present in a prefilled file are kept. --previous gives an older copy of the
set files (a backup): its codes absent from the current files become candidates.

Run from the repository root:
    python python/print_code_audit.py --log path/to/app.log
"""

import argparse
import csv
import json
import re
import sqlite3
from collections import defaultdict
from pathlib import Path

PRINT_CODE = re.compile(r"^([A-Z0-9]+)-([A-Z]*)(\d+)$")
LOG_WARNING = re.compile(r"print code not in database: (\S+)")
EUROPEAN_REGIONS = ("EN", "FR", "DE", "IT", "SP", "PT")


def read_set_files(folder):
    """Returns {print code: Konami ID} for every <set code>.json file of a folder."""
    codes = {}
    if not folder.is_dir():
        return codes
    for path in sorted(folder.glob("*.json")):
        try:
            content = json.loads(path.read_text(encoding="utf-8"))
            for key, konami_id in content.items():
                if konami_id is not None:
                    full_code = key if "-" in key else path.stem + key
                    # A list names several cards under one print code; the first is the one compared here.
                    first_id = konami_id[0] if isinstance(konami_id, list) else konami_id
                    codes[full_code.upper()] = int(first_id)
        except (OSError, ValueError, TypeError, AttributeError) as error:
            print(f"Unreadable set file {path}: {error}")
    return codes


def read_store(store_file):
    """Returns ({Konami ID: pass code}, {YGOPRODeck print code: set of pass codes})."""
    connection = sqlite3.connect(store_file.resolve().as_uri() + "?mode=ro", uri=True)
    try:
        pass_code_by_konami_id = dict(connection.execute("SELECT konami_id, passcode FROM konami"))
        cards_by_print_code = defaultdict(set)
        for pass_code, print_code in connection.execute("SELECT passcode, set_code FROM card_set"):
            cards_by_print_code[print_code.strip().upper()].add(pass_code)
    finally:
        connection.close()
    return pass_code_by_konami_id, dict(cards_by_print_code)


def index_by_set(print_codes):
    """Returns {(set, region): {number: (print code, width)}} for the codes that have a number."""
    sets = defaultdict(dict)
    for print_code in print_codes:
        match = PRINT_CODE.match(print_code)
        if match:
            prefix, region, digits = match.groups()
            sets[(prefix, region)][int(digits)] = (print_code, len(digits))
    return sets


def find_holes(sets):
    """Returns the missing print codes between the first and the last number of each set."""
    holes = []
    for (prefix, region), numbers in sorted(sets.items()):
        width = min(width for _, width in numbers.values())
        for number in range(min(numbers), max(numbers) + 1):
            if number not in numbers:
                holes.append(f"{prefix}-{region}{number:0{width}d}")
    return holes


def cards_by_position(held_cards, ygoprodeck):
    """Returns {(set, number): {region: set of pass codes}} from the two sources."""
    positions = defaultdict(lambda: defaultdict(set))
    for source in (held_cards, ygoprodeck):
        for print_code, pass_codes in source.items():
            match = PRINT_CODE.match(print_code)
            if match:
                prefix, region, digits = match.groups()
                positions[(prefix, int(digits))][region].update(pass_codes)
    return positions


def compare_languages(positions):
    """Returns {(set, region): [identical, different]} against the English numbering."""
    results = defaultdict(lambda: [0, 0])
    for (prefix, _), regions in positions.items():
        if "EN" not in regions:
            continue
        for region, pass_codes in regions.items():
            if region != "EN" and region in EUROPEAN_REGIONS:
                index = 0 if pass_codes & regions["EN"] else 1
                results[(prefix, region)][index] += 1
    return results


def find_sibling_gaps(held, positions):
    """Returns the print codes that a language lacks while a sibling language, whose numbering matches, has them.

    Only a set that is already held in the target language is completed, so no language is invented for a set that was
    published in a single one. The numbering of two languages must agree on 95% of at least 5 common cards.
    """
    numbers_by_prefix = defaultdict(dict)
    for (prefix, number), regions in positions.items():
        numbers_by_prefix[prefix][number] = regions
    gaps = set()
    for (prefix, target), held_numbers in index_by_set(held).items():
        if target not in EUROPEAN_REGIONS:
            continue
        width = min(width for _, width in held_numbers.values())
        numbers = numbers_by_prefix[prefix]
        for sibling in EUROPEAN_REGIONS:
            if sibling == target:
                continue
            common = [regions for regions in numbers.values() if target in regions and sibling in regions]
            agreeing = [regions for regions in common if regions[target] & regions[sibling]]
            if len(common) < 5 or len(agreeing) < 0.95 * len(common):
                continue
            for number, regions in numbers.items():
                if sibling in regions and target not in regions:
                    gaps.add(f"{prefix}-{target}{number:0{width}d}")
    return gaps


def find_collisions(held_cards, ygoprodeck):
    """Returns [(print code, kind, pass codes)] where one print code may name two different cards."""
    collisions = []
    for print_code, pass_codes in sorted(ygoprodeck.items()):
        if len(pass_codes) > 1:
            collisions.append((print_code, "several cards in YGOPRODeck", pass_codes))
        elif print_code in held_cards and not (held_cards[print_code] & pass_codes):
            collisions.append((print_code, "set files and YGOPRODeck differ", held_cards[print_code] | pass_codes))
    return collisions


def classify(print_code, previous, ygoprodeck, positions):
    """Returns (origin of the candidate, pass codes, Konami ID of an older copy or None)."""
    if print_code in previous:
        return "previous copy", set(), previous[print_code]
    if print_code in ygoprodeck:
        return "ygoprodeck", ygoprodeck[print_code], None
    match = PRINT_CODE.match(print_code)
    if match:
        prefix, region, digits = match.groups()
        regions = positions.get((prefix, int(digits)), {})
        if region in EUROPEAN_REGIONS:
            for other_region in EUROPEAN_REGIONS:
                if other_region in regions:
                    return f"other language ({other_region}), to verify", regions[other_region], None
    return "no candidate", set(), None


def write_prefilled_files(folder, candidates):
    """Writes one file per set and language from {print code: Konami ID or None}."""
    files = defaultdict(dict)
    for print_code, konami_id in candidates.items():
        match = PRINT_CODE.match(print_code)
        if match:
            prefix, region, _ = match.groups()
            name = f"{prefix}-{region}" if region else prefix
        else:
            name = print_code.split("-")[0]
        files[name][print_code] = konami_id
    folder.mkdir(parents=True, exist_ok=True)
    for name, entries in files.items():
        path = folder / f"{name}.json"
        if path.is_file():
            previous = json.loads(path.read_text(encoding="utf-8"))
            entries.update({code: value for code, value in previous.items() if value is not None})
        path.write_text(json.dumps(dict(sorted(entries.items())), indent=2) + "\n", encoding="utf-8")
    return len(files)


def read_english_names(store_file):
    """Returns {pass code: English name}."""
    connection = sqlite3.connect(store_file.resolve().as_uri() + "?mode=ro", uri=True)
    try:
        return dict(connection.execute("SELECT passcode, name_en FROM card"))
    finally:
        connection.close()


def write_previous_values(path, previous):
    """Writes every value of the older copies, which the conflict file of print_code_review.py compares."""
    with open(path, "w", newline="", encoding="utf-8") as handle:
        writer = csv.writer(handle)
        writer.writerow(["print_code", "konami_id"])
        writer.writerows(sorted(previous.items()))


def parse_arguments():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--database", type=Path, default=Path("Database"))
    parser.add_argument("--manual", type=Path, default=Path("Database/printcode_manual"))
    parser.add_argument("--log", type=Path, action="append", default=[],
                        help="text file holding the console output of the application, which contains the lines "
                             "'print code not in database: <code>'; may be repeated")
    parser.add_argument("--previous", type=Path, action="append", default=[],
                        help="folder holding an older copy of the set files; may be repeated")
    parser.add_argument("--output", type=Path, default=Path("target"))
    return parser.parse_args()


def main():
    arguments = parse_arguments()
    store_file = arguments.database / "cards.sqlite"
    if not store_file.is_file():
        raise SystemExit(f"Card store not found: {store_file}. Use --database.")
    pass_code_by_konami_id, ygoprodeck = read_store(store_file)

    set_folder = arguments.database / "ygoresources" / "printcode"
    site = read_set_files(set_folder)
    if not site:
        raise SystemExit(f"No set file found in {set_folder}.")
    manual = read_set_files(arguments.manual)
    held = {**site, **manual}
    held_cards = {code: {pass_code_by_konami_id.get(konami_id, -konami_id)} for code, konami_id in held.items()}

    positions = cards_by_position(held_cards, ygoprodeck)
    holes = find_holes(index_by_set(held))
    absent = sorted(set(ygoprodeck) - set(held))
    logged = []
    for log_file in arguments.log:
        logged += LOG_WARNING.findall(log_file.read_text(encoding="utf-8", errors="replace"))
    logged = sorted({code.upper() for code in logged} - set(held))

    previous = {}
    for previous_folder in arguments.previous:
        previous.update(read_set_files(previous_folder))
    lost = sorted(set(previous) - set(held))
    changed = sorted(code for code in previous if code in held and previous[code] != held[code])

    sibling_gaps = sorted(find_sibling_gaps(held, positions) - set(held))
    collisions = find_collisions(held_cards, ygoprodeck)

    reasons = defaultdict(list)
    for print_code in sibling_gaps:
        reasons[print_code].append("sibling language")
    for print_code in lost:
        reasons[print_code].append("previous copy")
    for print_code in holes:
        reasons[print_code].append("hole")
    for print_code in absent:
        reasons[print_code].append("known by ygoprodeck")
    for print_code in logged:
        reasons[print_code].append("log")

    arguments.output.mkdir(parents=True, exist_ok=True)
    origins = defaultdict(int)
    names = read_english_names(store_file)
    konami_id_by_pass_code = {}
    for konami_id, pass_code in sorted(pass_code_by_konami_id.items()):
        konami_id_by_pass_code.setdefault(pass_code, konami_id)
    prefilled = {}
    with open(arguments.output / "print-code-candidates.csv", "w", newline="", encoding="utf-8") as handle:
        writer = csv.writer(handle)
        writer.writerow(["print_code", "found_by", "candidate_origin", "konami_ids", "english_names"])
        for print_code in sorted(reasons):
            origin, pass_codes, previous_konami_id = classify(print_code, previous, ygoprodeck, positions)
            origins[origin.split(" (")[0]] += 1
            # A pass code below zero stands for a Konami ID that the card store does not know.
            konami_ids = [konami_id_by_pass_code.get(pass_code, -pass_code if pass_code < 0 else None)
                          for pass_code in sorted(pass_codes)]
            konami_ids = [konami_id for konami_id in konami_ids if konami_id is not None]
            if previous_konami_id is not None:
                konami_ids = [previous_konami_id]
            prefilled[print_code] = konami_ids[0] if len(konami_ids) == 1 else None
            writer.writerow([print_code, "|".join(reasons[print_code]), origin,
                             "|".join(str(konami_id) for konami_id in konami_ids),
                             "|".join(names.get(pass_code, "") for pass_code in sorted(pass_codes))])
    write_previous_values(arguments.output / "print-code-previous.csv", previous)
    with open(arguments.output / "print-code-collisions.csv", "w", newline="", encoding="utf-8") as handle:
        writer = csv.writer(handle)
        writer.writerow(["print_code", "kind", "konami_ids", "english_names"])
        for print_code, kind, pass_codes in collisions:
            konami_ids = [konami_id_by_pass_code.get(pass_code, "") for pass_code in sorted(pass_codes)]
            writer.writerow([print_code, kind, "|".join(str(konami_id) for konami_id in konami_ids),
                             "|".join(names.get(pass_code, "") for pass_code in sorted(pass_codes))])
    file_count = write_prefilled_files(arguments.output / "printcode_prefill", prefilled)

    languages = compare_languages(positions)
    contradictions = {key: counts for key, counts in languages.items() if counts[1]}
    conflicts = [code for code, konami_id in manual.items() if code in site and site[code] != konami_id]
    redundant = [code for code, konami_id in manual.items() if site.get(code) == konami_id]

    lines = [
        f"Set file codes: {len(site)}",
        f"Manual codes: {len(manual)} (redundant: {len(redundant)}, different from the site: {len(conflicts)})",
        f"YGOPRODeck codes: {len(ygoprodeck)}",
        f"Holes inside a set: {len(holes)}",
        f"YGOPRODeck codes absent from the set files: {len(absent)}",
        f"Log codes absent from the set files: {len(logged)}",
        f"Codes of the previous copies absent from the set files: {len(lost)}",
        f"Codes missing in a language whose numbering matches a sibling language: {len(sibling_gaps)}",
        f"Print codes that may name two cards (print-code-collisions.csv): {len(collisions)}",
        f"Codes with another Konami ID in the previous copies: {len(changed)}",
        *[f"  {code}: previous {previous[code]}, current {held[code]}" for code in changed[:50]],
        "Candidates by origin:",
        *[f"  {origin}: {count}" for origin, count in sorted(origins.items())],
        f"Sets and languages compared with English: {len(languages)}, with a different card: {len(contradictions)}",
        *[f"  {prefix}-{region}: {counts[1]} different, {counts[0]} identical"
          for (prefix, region), counts in sorted(contradictions.items())],
        "Manual codes different from the site:",
        *[f"  {code}: manual {manual[code]}, site {site[code]}" for code in sorted(conflicts)],
    ]
    report = arguments.output / "print-code-audit.txt"
    report.write_text("\n".join(lines) + "\n", encoding="utf-8")
    print(f"Written: {report} and {arguments.output / 'print-code-candidates.csv'}")
    print(f"Prefilled files: {file_count} in {arguments.output / 'printcode_prefill'}")


if __name__ == "__main__":
    main()
