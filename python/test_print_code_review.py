"""Tests of print_code_review.py: run `python -m unittest python/test_print_code_review.py -v` from the root."""
import json
import sys
import tempfile
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent))
import print_code_review as tool  # noqa: E402


def report_row(print_code, status, konami_id=""):
    return {"print_code": print_code, "page": "", "status": status, "konami_id": konami_id}


REPORT = [report_row("A-EN001", "found", "1"),
          report_row("A-EN002", "conflict with the earlier candidate 2", "2"),
          report_row("A-EN003", "page without a Konami ID or a known card name"),
          report_row("A-EN004", "no page on Yugipedia", "4"),
          report_row("A-EN005", "no page on Yugipedia")]


class ReviewTest(unittest.TestCase):
    def rows(self):
        collisions = [{"print_code": "DL1-001", "konami_ids": "4740|4205", "english_names": "TER|Penguin"}]
        return tool.review_rows(REPORT, {"A-EN002": {"title": "Mask Token", "database_id": 9}}, {}, collisions, {},
                                {"DL1-001": 4205})

    def test_only_the_codes_needing_a_decision_are_listed(self):
        rows = self.rows()
        self.assertEqual(sorted(rows), ["A-EN002", "A-EN003", "A-EN004", "DL1-001"])
        self.assertEqual((rows["A-EN002"]["yugipedia_id"], rows["A-EN002"]["candidate_id"]), ("9", "2"))
        self.assertEqual(rows["A-EN002"]["link"], "https://yugipedia.com/wiki/Mask_Token")
        self.assertEqual(rows["DL1-001"]["candidate_id"], "4205|4740")

    def test_decisions(self):
        rows = self.rows()
        rows["A-EN002"]["decision"] = "y"
        rows["A-EN004"]["decision"] = "c"
        rows["DL1-001"]["decision"] = "c"
        accepted, decided, errors = tool.collect_values(REPORT, list(rows.values()))
        self.assertEqual(accepted, {"A-EN001": 1})
        self.assertEqual(decided, {"A-EN002": 9, "A-EN004": 4, "DL1-001": [4205, 4740]})
        self.assertEqual(errors, [])

    def test_invalid_decision_is_reported(self):
        rows = self.rows()
        rows["A-EN003"]["decision"] = "y"
        self.assertEqual(len(tool.collect_values(REPORT, list(rows.values()))[2]), 1)

    def test_an_existing_value_is_only_replaced_by_a_decision(self):
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / "A-EN.json"
            path.write_text(json.dumps({"A-EN001": 100, "A-EN002": 200}), encoding="utf-8")
            tool.write_manual_files(Path(folder), {"A-EN001": 1}, {"A-EN002": 9})
            self.assertEqual(json.loads(path.read_text(encoding="utf-8")), {"A-EN001": 100, "A-EN002": 9})

    def test_reads_the_differences_with_the_earlier_copies(self):
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / "print-code-audit.txt"
            path.write_text("Codes with another Konami ID: 1\r\n  DL1-002: previous 4310, current 4983\r\n",
                            encoding="utf-8")
            self.assertEqual([(row["print_code"], row["konami_ids"]) for row in tool.read_previous_differences(path)],
                             [("DL1-002", "4983|4310")])

    def test_reads_a_file_saved_with_semicolons_or_commas(self):
        with tempfile.TemporaryDirectory() as folder:
            for delimiter in ";,":
                path = Path(folder) / "review.csv"
                path.write_text(f"print_code{delimiter}decision\nA-EN001{delimiter}12\n", encoding="utf-8-sig")
                self.assertEqual(tool.read_csv(path), [{"print_code": "A-EN001", "decision": "12"}])


if __name__ == "__main__":
    unittest.main()
