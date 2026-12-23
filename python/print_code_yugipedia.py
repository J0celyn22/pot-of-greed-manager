"""Reads Yugipedia to prefill the manual print code files (card-database.md section 7 point 5, [S4-132]).

Yugipedia redirects a card number (for example OPTP-FR002) to the page of its card, and that page states the Konami ID
of the card. The tool asks for the missing print codes of the audit by groups of 50 and writes the answers in
printcode_prefill/<set>.json (full print code: Konami ID). The result of every code is in yugipedia-report.csv; the
owner checks it by hand before moving a file to printcode_manual/.

Each run first asks for a few codes that the set files already hold: when none gives back the Konami ID of the set
files, the run stops before asking for anything else.

Requests are made one at a time, 0.5 s plus a random 0 to 4.5 s apart, and every answer is kept in a cache file, so a
code is never asked twice. The tool stops when the site asks it to slow down more than it can.

    python python/print_code_yugipedia.py --contact <address> [--sets CORI-FR,SD3-FR] [--all-origins] [--limit 3]
"""

import argparse
import csv
import json
import random
import re
import sqlite3
import time
import urllib.error
import urllib.parse
import urllib.request
from collections import defaultdict
from pathlib import Path

from print_code_audit import PRINT_CODE, read_set_files, write_prefilled_files

API_URL = "https://yugipedia.com/api.php"
MINIMUM_DELAY_SECONDS = 0.5
RANDOM_DELAY_SECONDS = 4.5
DEFAULT_RETRY_SECONDS = 60
MAXIMUM_RETRIES = 3
CODES_PER_REQUEST = 50
CONTROL_CODES = 5
DATABASE_ID = re.compile(r"^\|\s*database_id\s*=\s*(\d+)\s*$", re.MULTILINE)


class StopRun(Exception):
    """The run cannot go on: the request limit, a slow down request or an unexpected answer."""


def normalize_name(name):
    """Returns a name without case, accents of quotes or punctuation, to compare two spellings of a card name."""
    name = name.replace("\u2019", "'").replace("\u2018", "'").replace("&amp;", "&").casefold()
    return " ".join(re.sub(r"[^0-9a-z]+", " ", name).split())


def read_konami_ids(store_file):
    """Returns the Konami IDs of the card store."""
    connection = sqlite3.connect(store_file.resolve().as_uri() + "?mode=ro", uri=True)
    try:
        return {konami_id for konami_id, in connection.execute("SELECT konami_id FROM konami")}
    finally:
        connection.close()


def read_name_index(store_file):
    """Returns {normalized English name: set of Konami IDs} (one Konami ID per card, the lowest)."""
    connection = sqlite3.connect(store_file.resolve().as_uri() + "?mode=ro", uri=True)
    try:
        konami_id_by_pass_code = {}
        for konami_id, pass_code in connection.execute("SELECT konami_id, passcode FROM konami ORDER BY konami_id"):
            konami_id_by_pass_code.setdefault(pass_code, konami_id)
        index = defaultdict(set)
        for pass_code, name in connection.execute("SELECT passcode, name_en FROM card"):
            if name and pass_code in konami_id_by_pass_code:
                index[normalize_name(name)].add(konami_id_by_pass_code[pass_code])
    finally:
        connection.close()
    return index


class Fetcher:
    """Reads the API of Yugipedia slowly, one request at a time, with a cache."""

    def __init__(self, cache_folder, contact, sleep=time.sleep, opener=urllib.request.urlopen, limit=200):
        self.cache_folder = cache_folder
        self.user_agent = f"PotOfGreedManager-print-code-tool/1.0 ({contact})"
        self.sleep = sleep
        self.opener = opener
        self.requests_left = limit
        self.cache_folder.mkdir(parents=True, exist_ok=True)

    def _cache_file(self, kind, key):
        return self.cache_folder / (kind + "_" + re.sub(r"[^A-Za-z0-9._-]+", "_", key)[:150] + ".json")

    def _get(self, parameters):
        parameters = {**parameters, "format": "json", "formatversion": "2", "maxlag": "5"}
        url = API_URL + "?" + urllib.parse.urlencode(parameters)
        for attempt in range(MAXIMUM_RETRIES + 1):
            if self.requests_left <= 0:
                raise StopRun("request limit of this run reached (--limit)")
            self.requests_left -= 1
            self.sleep(MINIMUM_DELAY_SECONDS + random.random() * RANDOM_DELAY_SECONDS)
            request = urllib.request.Request(url, headers={"User-Agent": self.user_agent})
            try:
                with self.opener(request, timeout=60) as response:
                    content = json.loads(response.read().decode("utf-8"))
            except urllib.error.HTTPError as error:
                if error.code not in (429, 503):
                    raise
                wait = int(
                    error.headers.get("Retry-After", DEFAULT_RETRY_SECONDS)) if error.headers else DEFAULT_RETRY_SECONDS
                content = {"error": {"code": "slow-down", "wait": wait}}
            if "error" in content and content["error"].get("code") in ("maxlag", "slow-down"):
                if attempt == MAXIMUM_RETRIES:
                    raise StopRun("the site keeps asking to slow down")
                self.sleep(content["error"].get("wait", DEFAULT_RETRY_SECONDS) * (attempt + 1))
                continue
            return content
        raise StopRun("no answer")

    def resolve(self, print_codes):
        """Returns {print code: {"title", "database_id"}, or None when Yugipedia has no page for it}."""
        parameters = {"action": "query", "titles": "|".join(print_codes), "redirects": "1", "prop": "revisions",
                      "rvprop": "content", "rvslots": "main"}
        targets, texts, missing, continuation = {}, {}, set(), {}
        while continuation is not None:
            content = self._get({**parameters, **continuation})
            if "query" not in content:
                raise StopRun(f"unexpected answer of the site: {json.dumps(content.get('error', content))[:300]}")
            query = content["query"]
            for entry in query.get("normalized", []) + query.get("redirects", []):
                targets[entry["from"]] = entry["to"]
            for page in query.get("pages", []):
                if page.get("missing") or page.get("invalid"):
                    missing.add(page["title"])
                for revision in page.get("revisions", []):
                    texts[page["title"]] = revision["slots"]["main"]["content"]
            continuation = content.get("continue")
        answers = {}
        for print_code in print_codes:
            title, followed = print_code, set()
            while title in targets and title not in followed:
                followed.add(title)
                title = targets[title]
            if title in missing:
                answers[print_code] = None
                continue
            match = DATABASE_ID.search(texts.get(title, ""))
            answers[print_code] = {"title": title, "database_id": int(match.group(1)) if match else None}
        return answers


def identify(answer, name_index, known_konami_ids):
    """Returns (status, Konami ID or None) for one answer of Fetcher.resolve."""
    if answer is None:
        return "no page on Yugipedia", None
    konami_id = answer["database_id"]
    if konami_id is not None:
        return ("found" if konami_id in known_konami_ids else "found, not in the card store"), konami_id
    konami_ids = name_index.get(normalize_name(re.sub(r"\s*\([^()]*\)$", "", answer["title"])), set())
    if len(konami_ids) == 1:
        return "found by name", next(iter(konami_ids))
    if konami_ids:
        return "name shared by several cards", None
    return "page without a Konami ID or a known card name", None


def compare_with_prefilled(status, konami_id, earlier):
    """Returns (status, Konami ID) once the earlier candidate of the prefilled files is taken into account."""
    if earlier is None:
        return status, konami_id
    if konami_id is None:
        return status, earlier
    if earlier == konami_id:
        return "confirmed by the earlier candidate", konami_id
    return f"conflict with the earlier candidate {earlier}", earlier


def choose_control_codes(held):
    """Returns a few English print codes of the set files, spread over the sets."""
    english = sorted(code for code in held if re.fullmatch(r"[A-Z0-9]+-EN\d+", code))
    step = max(1, len(english) // CONTROL_CODES)
    return english[::step][:CONTROL_CODES]


def check_control(fetcher, held, name_index, known_konami_ids):
    """Returns (number of control codes giving the Konami ID of the set files, number asked)."""
    codes = choose_control_codes(held)
    if not codes:
        return 0, 0
    answers = fetcher.resolve(codes)
    agreeing = sum(identify(answers[code], name_index, known_konami_ids)[1] == held[code] for code in codes)
    return agreeing, len(codes)


def read_cache(cache_file):
    return json.loads(cache_file.read_text(encoding="utf-8")) if cache_file.is_file() else {}


def write_cache(cache_file, cache):
    temporary = cache_file.with_suffix(".tmp")
    temporary.write_text(json.dumps(cache), encoding="utf-8")
    temporary.replace(cache_file)


def read_prefilled(folder):
    prefilled = {}
    if folder.is_dir():
        for path in folder.glob("*.json"):
            for print_code, konami_id in json.loads(path.read_text(encoding="utf-8")).items():
                if konami_id is not None:
                    prefilled[print_code.upper()] = konami_id
    return prefilled


def select_codes(arguments, held):
    """Returns the print codes to ask for: those of the sets named by --sets, else those still to verify."""
    wanted = {name.strip().upper() for name in arguments.sets.split(",") if name.strip()}
    codes = set()
    with open(arguments.candidates, newline="", encoding="utf-8") as handle:
        for row in csv.DictReader(handle):
            match = PRINT_CODE.match(row["print_code"])
            if not match or row["print_code"] in held:
                continue
            if wanted:
                if f"{match.group(1)}-{match.group(2)}" not in wanted:
                    continue
            elif not (arguments.all_origins or row["candidate_origin"].startswith(("no candidate", "other language"))):
                continue
            codes.add(row["print_code"])
    return sorted(codes)


def check_set_files(codes, cache, held, name_index, known_konami_ids):
    """Returns the summary lines comparing the answers of Yugipedia with the set files."""
    counts = defaultdict(int)
    for print_code in codes:
        if print_code not in cache:
            continue
        konami_id = identify(cache[print_code], name_index, known_konami_ids)[1]
        if konami_id is None:
            counts["not identified by Yugipedia"] += 1
        else:
            counts["same card" if konami_id == held[print_code] else "different Konami ID"] += 1
    return [f"  {outcome}: {count}" for outcome, count in sorted(counts.items())]


def select_set_file_codes(arguments, held):
    """Returns the print codes of the set files, those of the sets named by --sets only when it is given."""
    wanted = {name.strip().upper() for name in arguments.sets.split(",") if name.strip()}
    codes = []
    for print_code in sorted(held):
        match = PRINT_CODE.match(print_code)
        if match and (not wanted or f"{match.group(1)}-{match.group(2)}" in wanted):
            codes.append(print_code)
    return codes


def write_summary(folder, name, summary, stopped):
    if stopped:
        summary.append(f"Stopped early: {stopped}. Run again: the cache keeps what was read.")
    folder.mkdir(parents=True, exist_ok=True)
    (folder / name).write_text("\n".join(summary) + "\n", encoding="utf-8")
    print("\n".join(summary))


def parse_arguments():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--contact", required=True, help="an address or a page, written in the User-Agent")
    parser.add_argument("--database", type=Path, default=Path("Database"))
    parser.add_argument("--manual", type=Path, default=Path("Database/printcode_manual"))
    parser.add_argument("--output", type=Path, default=Path("target"))
    parser.add_argument("--candidates", type=Path, default=Path("target/print-code-candidates.csv"))
    parser.add_argument("--sets", default="", help="for example CORI-FR,SD3-FR; else the sets of the audit")
    parser.add_argument("--all-origins", action="store_true",
                        help="also the codes that have a candidate from an earlier copy or YGOPRODeck")
    parser.add_argument("--verify-sets", action="store_true",
                        help="ask for the codes that the set files already hold, to compare them (only fills the cache; "
                             "--sets narrows it); print_code_review.py export then lists the differences")
    parser.add_argument("--limit", type=int, default=200, help="maximum number of requests of this run")
    return parser.parse_args()


def main():
    arguments = parse_arguments()
    held = {**read_set_files(arguments.database / "ygoresources" / "printcode"), **read_set_files(arguments.manual)}
    name_index = read_name_index(arguments.database / "cards.sqlite")
    known_konami_ids = read_konami_ids(arguments.database / "cards.sqlite")
    prefill_folder = arguments.output / "printcode_prefill"
    prefilled = read_prefilled(prefill_folder)
    cache_folder = arguments.output / "yugipedia_cache"
    fetcher = Fetcher(cache_folder, arguments.contact, limit=arguments.limit)
    cache_file = cache_folder / "codes.json"
    cache = read_cache(cache_file)
    codes = select_set_file_codes(arguments, held) if arguments.verify_sets else select_codes(arguments, held)
    pending = [code for code in codes if code not in cache]

    summary = [f"Print codes to ask: {len(codes)}, already in the cache: {len(codes) - len(pending)}"]
    stopped = ""
    try:
        if pending:
            agreeing, asked = check_control(fetcher, held, name_index, known_konami_ids)
            summary.append(f"Control: {agreeing} of {asked} codes of the set files give the same Konami ID")
            if not agreeing:
                raise StopRun("the control codes do not give the Konami IDs of the set files")
        for start in range(0, len(pending), CODES_PER_REQUEST):
            cache.update(fetcher.resolve(pending[start:start + CODES_PER_REQUEST]))
            write_cache(cache_file, cache)
            print(f"{min(start + CODES_PER_REQUEST, len(pending))} / {len(pending)}", flush=True)
    except StopRun as reason:
        stopped = str(reason)

    if arguments.verify_sets:
        summary += check_set_files(codes, cache, held, name_index, known_konami_ids)
        write_summary(arguments.output, "yugipedia-set-check.txt", summary, stopped)
        return

    report_rows, completed = [], {}
    statuses = defaultdict(int)
    for print_code in codes:
        if print_code not in cache:
            continue
        status, konami_id = identify(cache[print_code], name_index, known_konami_ids)
        status, konami_id = compare_with_prefilled(status, konami_id, prefilled.get(print_code))
        title = cache[print_code]["title"] if cache[print_code] else ""
        report_rows.append([print_code, title, status, konami_id or ""])
        statuses[status.split(" candidate ")[0] + " candidate" if status.startswith("conflict") else status] += 1
        if cache[print_code] and konami_id is not None:
            completed[print_code] = konami_id

    arguments.output.mkdir(parents=True, exist_ok=True)
    with open(arguments.output / "yugipedia-report.csv", "w", newline="", encoding="utf-8") as handle:
        writer = csv.writer(handle)
        writer.writerow(["print_code", "page", "status", "konami_id"])
        writer.writerows(report_rows)
    file_count = write_prefilled_files(prefill_folder, completed) if completed else 0
    summary += [f"  {status}: {count}" for status, count in sorted(statuses.items())]
    summary.append(f"Prefilled files written: {file_count}")
    write_summary(arguments.output, "yugipedia-summary.txt", summary, stopped)


if __name__ == "__main__":
    main()
