"""Tests of print_code_yugipedia.py, without network: run `python -m unittest python/test_print_code_yugipedia.py -v`
from the repository root, or `python -m unittest test_print_code_yugipedia -v` from this folder."""

import io
import json
import sys
import tempfile
import unittest
import urllib.error
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent))
import print_code_yugipedia as tool  # noqa: E402


def page(title, database_id=None, **flags):
    result = {"title": title, **flags}
    if database_id is not None:
        text = f"{{{{CardTable2\n| password = 1\n| database_id = {database_id}\n}}}}"
        result["revisions"] = [{"slots": {"main": {"content": text}}}]
    return result


REPLY = {
    "query": {"redirects": [{"from": "SD3-FR001", "to": "Great Angus"}, {"from": "SD3-FR002", "to": "Twin (card)"}],
              "pages": [page("Great Angus", 20), page("Twin (card)"), page("SD3-FR003", missing=True)]}}


class FakeResponse(io.BytesIO):
    def __enter__(self):
        return self

    def __exit__(self, *arguments):
        return False


def answer(content):
    return FakeResponse(json.dumps(content).encode("utf-8"))


class IdentifyTest(unittest.TestCase):
    index = {tool.normalize_name("Twin"): {40}, tool.normalize_name("Pot of Greed"): {30, 31}}

    def test_names_compare_without_punctuation(self):
        self.assertEqual(tool.normalize_name("Dark Magician\u2019s  \"Girl\""),
                         tool.normalize_name("dark magician's girl"))

    def test_statuses(self):
        def of(title, database_id):
            return tool.identify({"title": title, "database_id": database_id}, self.index, {20})

        self.assertEqual(of("Great Angus", 20), ("found", 20))
        self.assertEqual(of("New card", 99), ("found, not in the card store", 99))
        self.assertEqual(of("Twin (card)", None), ("found by name", 40))
        self.assertEqual(of("Pot of Greed", None), ("name shared by several cards", None))
        self.assertIsNone(of("DL1-001", None)[1])
        self.assertEqual(tool.identify(None, self.index, set()), ("no page on Yugipedia", None))

    def test_earlier_candidate_is_kept(self):
        self.assertEqual(tool.compare_with_prefilled("found", 20, 20), ("confirmed by the earlier candidate", 20))
        self.assertEqual(tool.compare_with_prefilled("found", 20, 99), ("conflict with the earlier candidate 99", 99))
        self.assertEqual(tool.compare_with_prefilled("no page on Yugipedia", None, 99), ("no page on Yugipedia", 99))


class FetcherTest(unittest.TestCase):
    def setUp(self):
        self.folder = tempfile.TemporaryDirectory()
        self.pauses = []
        self.requests = []

    def tearDown(self):
        self.folder.cleanup()

    def fetcher(self, replies, limit=200):
        replies = list(replies)

        def opener(request, timeout):
            self.requests.append(request)
            reply = replies.pop(0)
            if isinstance(reply, Exception):
                raise reply
            return answer(reply)

        return tool.Fetcher(Path(self.folder.name), "test@example.org", self.pauses.append, opener, limit)

    def test_waits_before_each_request_and_reads_redirects(self):
        fetcher = self.fetcher([REPLY])
        answers = fetcher.resolve(["SD3-FR001", "SD3-FR002", "SD3-FR003"])
        self.assertEqual(answers["SD3-FR001"], {"title": "Great Angus", "database_id": 20})
        self.assertEqual(answers["SD3-FR002"], {"title": "Twin (card)", "database_id": None})
        self.assertIsNone(answers["SD3-FR003"])
        self.assertEqual(len(self.pauses), 1)
        self.assertTrue(0.5 <= self.pauses[0] <= 5.0)
        self.assertIn("test@example.org", self.requests[0].get_header("User-agent"))

    def test_follows_the_continuation_of_an_answer(self):
        first = {"continue": {"rvcontinue": "x", "continue": "||"}, "query": {"pages": [{"title": "A-EN001"}]}}
        second = {"query": {"pages": [page("A-EN001", 7)]}}
        self.assertEqual(self.fetcher([first, second]).resolve(["A-EN001"])["A-EN001"]["database_id"], 7)

    def test_an_error_answer_stops_the_run(self):
        with self.assertRaises(tool.StopRun):
            self.fetcher([{"error": {"code": "badvalue"}}]).resolve(["A-EN001"])

    def test_control_counts_the_codes_that_agree(self):
        held = {"SD3-EN001": 20, "SD3-EN002": 5, "SD3-FR001": 1}
        reply = {"query": {"redirects": [{"from": "SD3-EN001", "to": "Great Angus"}],
                           "pages": [page("Great Angus", 20), page("SD3-EN002", missing=True)]}}
        self.assertEqual(tool.check_control(self.fetcher([reply]), held, {}, {20}), (1, 2))

    def test_slow_down_is_obeyed_then_the_run_stops(self):
        slow = urllib.error.HTTPError("u", 429, "slow", {"Retry-After": "7"}, None)
        fetcher = self.fetcher([slow, slow, slow, slow])
        with self.assertRaises(tool.StopRun):
            fetcher.resolve(["A"])
        self.assertIn(7, self.pauses)

    def test_request_limit(self):
        with self.assertRaises(tool.StopRun):
            self.fetcher([], limit=0).resolve(["A"])


class SetCheckTest(unittest.TestCase):
    def test_compares_the_answers_with_the_set_files(self):
        held = {"A-EN001": 1, "A-EN002": 2, "A-EN003": 3, "B-FR001": 4}
        arguments = type("Arguments", (), {"sets": "A-EN"})()
        codes = tool.select_set_file_codes(arguments, held)
        self.assertEqual(codes, ["A-EN001", "A-EN002", "A-EN003"])
        cache = {"A-EN001": {"title": "One", "database_id": 1}, "A-EN002": {"title": "Two", "database_id": 9},
                 "A-EN003": None}
        self.assertEqual(tool.check_set_files(codes, cache, held, {}, {1, 9}),
                         ["  different Konami ID: 1", "  not identified by Yugipedia: 1", "  same card: 1"])


if __name__ == "__main__":
    unittest.main()
