"""Runs the four steps that complete Database/printcode_manual (card-database.md section 7 point 5).

Audit, Yugipedia, export, then, once the CSV files are reviewed, apply. Everything is kept in print_code_work/
(cache, decisions, reports), which `mvn clean` does not delete. Each run also keeps a dated copy of the downloaded
set files, so that a code that later disappears from them is found again.

Logs: put the console output of the application in print_code_work/logs/*.txt; its "print code not in database"
lines are added to the codes to look for.
"""

import datetime
import os
import shutil
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
TOOLS = ROOT / "python"
DATABASE = ROOT / "Database"
MANUAL = DATABASE / "printcode_manual"
SET_FILES = DATABASE / "ygoresources" / "printcode"
WORK = ROOT / "print_code_work"


def run(tool, *arguments):
    print(f"\n=== {tool} {arguments[0] if tool == 'print_code_review.py' else ''}", flush=True)
    subprocess.run([sys.executable, str(TOOLS / tool), *map(str, arguments)], cwd=ROOT, check=True)


def prepare():
    if not (DATABASE / "cards.sqlite").is_file():
        sys.exit("Database/cards.sqlite is missing: start the application once.")
    if not any(MANUAL.glob("*.json")):
        print("The manual database is empty, getting it...")
        subprocess.run(["git", "submodule", "update", "--init", "Database/printcode_manual"], cwd=ROOT, check=True)
    (WORK / "logs").mkdir(parents=True, exist_ok=True)
    # Answers and decisions of an earlier run made by hand, which wrote in target/.
    earlier = ROOT / "target"
    for name in ("yugipedia_cache", "print-code-review.csv", "print-code-conflicts.csv", "print-code-widths.csv"):
        source, copy = earlier / name, WORK / name
        if source.exists() and not copy.exists():
            shutil.copytree(source, copy) if source.is_dir() else shutil.copy2(source, copy)


def read_contact():
    file = WORK / "contact.txt"
    if file.is_file() and file.read_text(encoding="utf-8").strip():
        return file.read_text(encoding="utf-8").strip()
    contact = input("E-mail or web page sent to Yugipedia to identify the tool: ").strip()
    if not contact:
        sys.exit("A contact is required.")
    file.write_text(contact, encoding="utf-8")
    return contact


def open_file(path):
    if hasattr(os, "startfile") and path.is_file():
        os.startfile(path)


def main():
    prepare()
    contact = read_contact()
    backups = WORK / "set_files_backups"
    audit = ["--database", DATABASE, "--manual", MANUAL, "--output", WORK]
    for folder in sorted(backups.glob("*")):
        audit += ["--previous", folder]
    for log in sorted((WORK / "logs").glob("*.txt")):
        audit += ["--log", log]
    run("print_code_audit.py", *audit)
    if SET_FILES.is_dir():
        shutil.copytree(SET_FILES, backups / datetime.datetime.now().strftime("%Y%m%d-%H%M%S"), dirs_exist_ok=True)

    common = ["--database", DATABASE, "--manual", MANUAL, "--output", WORK]
    run("print_code_yugipedia.py", *common, "--candidates", WORK / "print-code-candidates.csv",
        "--contact", contact, "--all-origins", "--limit", "1000")
    run("print_code_review.py", "export", *common)
    run("print_code_review.py", "widths", *common)

    for name in ("print-code-conflicts.csv", "print-code-review.csv", "print-code-widths.csv"):
        open_file(WORK / name)
    print(f"\nFill the column 'decision' of the CSV files in {WORK} (empty = nothing written).")
    if input("Save and close them, then type y to write the manual database: ").strip().lower() != "y":
        print("Nothing written. Your decisions are kept for the next run.")
        return
    run("print_code_review.py", "apply", *common)
    print("\nDone. Restart the application. To publish the changes:")
    print('  cd Database\\printcode_manual\n  git add -A\n  git commit -m "Update print codes"\n'
          "  git push origin HEAD:main")


if __name__ == "__main__":
    try:
        main()
    except subprocess.CalledProcessError:
        sys.exit("\nA step failed, see the message above.")
