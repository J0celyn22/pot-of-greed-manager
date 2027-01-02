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
        return tool.review_rows(REPORT, {"A-EN002": {"title": "Mask Token", "database_id": 9}}, {}, {}, {}, set(),
                                {"A-EN002": [9]})

    def test_only_the_codes_needing_a_decision_are_listed(self):
        rows = self.rows()
        self.assertEqual(sorted(rows), ["A-EN002", "A-EN003", "A-EN004"])
        self.assertEqual((rows["A-EN002"]["yugipedia_id"], rows["A-EN002"]["candidate_id"]), ("9", "2"))
        self.assertEqual(rows["A-EN002"]["link"], "https://yugipedia.com/wiki/Mask_Token")

    def test_decisions(self):
        rows = self.rows()
        rows["A-EN002"]["decision"] = "y"
        rows["A-EN004"]["decision"] = "c"
        accepted, decided, errors = tool.collect_values(REPORT, list(rows.values()))
        self.assertEqual(accepted, {"A-EN001": 1})
        self.assertEqual(decided, {"A-EN002": 9, "A-EN004": 4})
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

    def test_reads_a_file_saved_with_semicolons_or_commas(self):
        with tempfile.TemporaryDirectory() as folder:
            for delimiter in ";,":
                path = Path(folder) / "review.csv"
                path.write_text(f"print_code{delimiter}decision\nA-EN001{delimiter}12\n", encoding="utf-8-sig")
                self.assertEqual(tool.read_csv(path), [{"print_code": "A-EN001", "decision": "12"}])


def sources(**values):
    return {**{name: {} for name in tool.SOURCES if name != "other_language"}, **values}


class ConflictTest(unittest.TestCase):
    def test_a_difference_with_the_set_files_is_a_conflict(self):
        found = tool.find_conflicts(sources(set_files={"A-EN001": [1], "A-EN002": [2]},
                                            previous_copy={"A-EN001": [9]}, yugipedia={"A-EN002": [2]}), {})
        self.assertEqual(found, {"A-EN001": {"set_files": [1], "previous_copy": [9]}})

    def test_two_konami_ids_of_one_card_are_no_conflict(self):
        self.assertEqual(tool.find_conflicts(sources(set_files={"A-EN001": [1]}, yugipedia={"A-EN001": [2]}),
                                             {1: 100, 2: 100}), {})

    def test_other_languages_are_compared_for_a_code_that_the_set_files_lack(self):
        found = tool.find_conflicts(sources(set_files={"A-EN001": [1], "A-DE001": [2]},
                                            previous_copy={"A-FR001": [1]}), {})
        self.assertEqual(found, {"A-FR001": {"previous_copy": [1], "other_language": [1, 2]}})

    def test_one_source_naming_several_cards_is_a_conflict(self):
        found = tool.find_conflicts(sources(ygoprodeck={"A-EN001": [1, 2]}), {})
        self.assertEqual(found, {"A-EN001": {"ygoprodeck": [1, 2]}})

    def test_decision_names_a_source_or_konami_ids(self):
        rows = [tool.conflict_row(code, {"set_files": [1], "yugipedia": [9]}, "", {})
                for code in ("A-EN001", "A-EN002", "A-EN003")]
        rows[0]["decision"], rows[1]["decision"] = "yugipedia", "1|9"
        report = [report_row("A-EN003", "found", "9")]
        self.assertEqual(tool.collect_values(report, [], rows), ({}, {"A-EN001": 9, "A-EN002": [1, 9]}, []))

    def test_a_source_without_value_is_an_invalid_decision(self):
        row = tool.conflict_row("A-EN001", {"set_files": [1], "yugipedia": [9]}, "", {})
        row["decision"] = "ygoprodeck"
        self.assertEqual(len(tool.collect_values([], [], [row])[2]), 1)

    def test_a_decision_of_the_review_file_moves_to_the_conflict(self):
        conflicts = {"A-EN001": tool.conflict_row("A-EN001", {"set_files": [1]}, "", {})}
        tool.carry_review_decisions(conflicts, [{"print_code": "A-EN001", "decision": "y", "yugipedia_id": "9"}])
        self.assertEqual(conflicts["A-EN001"]["decision"], "9")

    def test_lists_only_the_outliers_of_a_series(self):
        codes = [f"A-DE{number:03d}" for number in range(1, 9)] + ["A-DE09", "A-ENSE1", "A-JP000", "A-JPY00",
                                                                   "A-JPY01", "A-JPY02", "A-JPP02", "B-EN001"] + [
                    f"B-EN{number:02d}" for number in range(2, 11)]
        rows = tool.width_rows({"set_files": {code: [9] for code in codes}})
        self.assertEqual(list(rows), ["A-DE09"])
        self.assertEqual(rows["A-DE09"]["expected_code"], "A-DE009")
        rows["A-DE09"]["decision"] = "y"
        self.assertEqual(tool.width_decisions(list(rows.values())), ({"A-DE009": 9}, []))


class LedgerTest(unittest.TestCase):
    @staticmethod
    def rows(*codes, manual=""):
        return {code: {"print_code": code, "decision": "", "manual": manual} for code in codes}

    def test_a_decision_comes_back_after_its_row_left_the_file(self):
        ledger = {}
        tool.absorb(ledger, "review", [{"print_code": "A-EN001", "decision": "y"}])
        ledger[("review", "A-EN001")]["reviewed"] = "y"
        row = tool.restore(ledger, "review", self.rows("A-EN001"))[0]
        self.assertEqual((row["decision"], row["status"]), ("y", "decided"))

    def test_new_rows_come_first_and_stay_new_until_applied(self):
        ledger = {("review", "A-EN001"): {"decision": "", "reviewed": "y"}}
        for _ in range(2):
            listed = tool.restore(ledger, "review", self.rows("A-EN001", "B-EN001"))
            self.assertEqual([(row["print_code"], row["status"]) for row in listed],
                             [("B-EN001", "new"), ("A-EN001", "left empty")])

    def test_a_conflict_answered_by_the_manual_files_is_decided(self):
        row = tool.restore({}, "conflicts", self.rows("A-EN001", manual="5"))[0]
        self.assertEqual((row["decision"], row["status"]), ("manual", "decided"))

    def test_an_emptied_cell_removes_the_decision(self):
        ledger = {("review", "A-EN001"): {"decision": "y", "reviewed": "y"}}
        tool.absorb(ledger, "review", [{"print_code": "A-EN001", "decision": ""}])
        self.assertEqual(ledger[("review", "A-EN001")]["decision"], "")


if __name__ == "__main__":
    unittest.main()
