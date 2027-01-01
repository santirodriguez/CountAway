#!/usr/bin/env python3
"""Pure-Python tests for schema-8 through schema-11 signed-upgrade evidence comparison."""
from __future__ import annotations

import copy
import importlib.util
import json
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest

SCRIPT = Path(__file__).with_name("upgrade-v124-fixture.py")
SPEC = importlib.util.spec_from_file_location("upgrade_v124_fixture", SCRIPT)
if SPEC is None or SPEC.loader is None:
    raise RuntimeError("Missing fixture validator")
fixture = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(fixture)


class UpgradeV124FixtureTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        self.before = self.root / "before.json"
        self.after = self.root / "after.json"
        self.original = fixture.expected_payload()
        self.write_pair(self.original, self.original)

    def write_pair(self, before, after):
        self.before.write_text(json.dumps(before))
        self.after.write_text(json.dumps(after))

    def test_four_realistic_schema8_event_kinds(self):
        events = self.original["events"]
        self.assertEqual(4, len(events))
        self.assertEqual(4, len({event["id"] for event in events}))
        self.assertNotIn("eventTime", events[0])
        self.assertNotIn("eventZone", events[0])
        self.assertEqual(("23:05", "America/Argentina/Buenos_Aires"),
                         (events[1]["eventTime"], events[1]["eventZone"]))
        self.assertEqual(("weekly", "00:05", "Europe/Madrid"),
                         (events[2]["repeatRule"], events[2]["eventTime"], events[2]["eventZone"]))
        self.assertEqual(("count_up", "none"),
                         (events[3]["countMode"], events[3]["repeatRule"]))

    def test_same_stored_events_in_different_order_pass(self):
        swapped = copy.deepcopy(self.original)
        swapped["events"].reverse()
        self.write_pair(self.original, swapped)
        fixture.verify(self.before, self.after)

    def test_generator_and_cli_verifier(self):
        generated = self.root / "generated.json"
        run = subprocess.run([sys.executable, str(SCRIPT), "generate", str(generated)],
                             capture_output=True, text=True)
        self.assertEqual(0, run.returncode, run.stderr)
        self.assertEqual(self.original, json.loads(generated.read_text()))
        run = subprocess.run([sys.executable, str(SCRIPT), "verify",
                              str(self.before), str(generated)], capture_output=True, text=True)
        self.assertEqual(0, run.returncode, run.stderr)
        self.assertIn("ids_and_values=preserved", run.stdout)
        self.assertIn("predecessor=1.3.1", run.stdout)
        current = subprocess.run([sys.executable, str(SCRIPT), "verify",
                                  str(self.before), str(generated), "--predecessor", "1.2.5"],
                                 capture_output=True, text=True)
        self.assertEqual(0, current.returncode, current.stderr)
        self.assertIn("predecessor=1.2.5", current.stdout)

    def test_progress_upgrade_and_schema_isolation(self):
        payload = fixture.expected_payload(9)
        self.assertEqual(8, len(payload["events"]))
        self.assertEqual({"none", "weekly", "monthly", "yearly"},
                         {e["repeatRule"] for e in payload["events"]})
        self.assertTrue(any(e["reminderKey"] != "off" for e in payload["events"]))
        self.write_pair(payload, payload)
        fixture.verify(self.before, self.after, 9)
        with self.assertRaisesRegex(ValueError, "schema"):
            fixture.verify(self.before, self.after, 8)
        for field, value in (("goalDays", 364), ("recording", 1), ("history", [])):
            changed = copy.deepcopy(payload)
            changed["events"][-1]["progress"][field] = value
            self.write_pair(payload, changed)
            with self.assertRaisesRegex(ValueError, "altered stored values"):
                fixture.verify(self.before, self.after, 9)

    def test_schema9_cli(self):
        generated = self.root / "progress.json"
        subprocess.run([sys.executable, str(SCRIPT), "generate", str(generated),
                        "--schema", "9"], check=True, capture_output=True)
        self.assertEqual(fixture.expected_payload(9), json.loads(generated.read_text()))
        result = subprocess.run([sys.executable, str(SCRIPT), "verify", str(generated),
                                 str(generated), "--schema", "9", "--predecessor", "1.2.9"],
                                check=True, capture_output=True, text=True)
        self.assertIn("predecessor=1.2.9 schema=9 events=8", result.stdout)

    def test_schema10_catalog_and_organization_survive_both_exports(self):
        original = fixture.expected_payload(10)
        self.write_pair(original, original)
        fixture.verify(self.before, self.after, 10)
        for mutate in (
            lambda doc: doc.pop("tags"),
            lambda doc: doc["tags"].pop(),
            lambda doc: doc["tags"][0].update(color="#FFFFFF"),
            lambda doc: doc["events"][0].pop("note"),
            lambda doc: doc["events"][0].update(tagIds=["family"]),
            lambda doc: doc["events"][4].pop("skippedReminderDate"),
            lambda doc: doc["events"][6].update(archived=1),
        ):
            changed = copy.deepcopy(original)
            mutate(changed)
            for pair in ((changed, original), (original, changed), (changed, changed)):
                self.write_pair(*pair)
                with self.assertRaises(ValueError):
                    fixture.verify(self.before, self.after, 10)

    def test_schema11_preserves_timed_history_even_after_removing_time(self):
        original = fixture.expected_payload(11)
        timed, archived = (original["events"][i] for i in (3, 7))
        self.assertEqual("America/New_York", timed["eventZone"])
        self.assertEqual("02:30", timed["eventTime"])
        self.assertTrue(archived["archived"])
        self.assertNotIn("eventTime", archived)
        self.assertNotIn("eventZone", archived)
        self.assertEqual("2026-10-05T18:47-03:00", archived["progress"]["history"][0]["startAt"])
        self.write_pair(original, original)
        fixture.verify(self.before, self.after, 11)
        for mutate in (
            lambda e: e[3].update(eventZone="UTC"),
            lambda e: e[3]["progress"].update(goalDays=365.0),
            lambda e: e[3]["progress"].update(recording=1),
            lambda e: e[3]["progress"]["history"][0].update(endAt="2025-11-02T02:30-04:00"),
            lambda e: e[7]["progress"]["history"][0].pop("startAt"),
            lambda e: e[7]["progress"]["history"].reverse(),
            lambda e: e[7].update(eventTime=None),
            lambda e: e[7].update(id=e[3]["id"]),
            lambda e: e[7].pop("archived"),
            lambda e: e[7].pop("tagIds"),
            lambda e: e[7].pop("note"),
            lambda e: e[4].pop("skippedReminderDate"),
        ):
            changed = copy.deepcopy(original)
            mutate(changed["events"])
            for pair in ((changed, original), (original, changed), (changed, changed)):
                self.write_pair(*pair)
                with self.assertRaises(ValueError):
                    fixture.verify(self.before, self.after, 11)

    def test_duplicate_fields_cannot_hide_corruption(self):
        self.before.write_text(self.before.read_text().replace('"id":', '"id":"wrong","id":', 1))
        with self.assertRaisesRegex(ValueError, "Duplicate"):
            fixture.verify(self.before, self.after)

    def test_identity_changes_fail_closed(self):
        for damage in ("missing", "different", "duplicated"):
            with self.subTest(damage=damage):
                modified = copy.deepcopy(self.original)
                if damage == "missing":
                    modified["events"].pop()
                elif damage == "different":
                    modified["events"][0]["id"] = "different-uuid"
                else:
                    modified["events"][0]["id"] = modified["events"][1]["id"]
                self.write_pair(self.original, modified)
                with self.assertRaisesRegex(ValueError, "events|IDs"):
                    fixture.verify(self.before, self.after)

    def test_schema_mismatch_fails_closed(self):
        corrupted = copy.deepcopy(self.original)
        corrupted["schemaVersion"] = 7
        self.write_pair(self.original, corrupted)
        with self.assertRaisesRegex(ValueError, "schema"):
            fixture.verify(self.before, self.after)

    def test_any_preserved_field_change_fails(self):
        for index, field, value in (
            (0, "date", "2027-06-18"),
            (1, "eventTime", "23:06"),
            (1, "eventZone", "Europe/Madrid"),
            (2, "repeatRule", "none"),
            (3, "countMode", "count_down"),
            (0, "title", "Wrong title"),
        ):
            with self.subTest(field=field, index=index):
                altered = copy.deepcopy(self.original)
                altered["events"][index][field] = value
                self.write_pair(self.original, altered)
                with self.assertRaisesRegex(ValueError, "altered stored values"):
                    fixture.verify(self.before, self.after)

    def test_corrupt_or_missing_evidence_is_rejected(self):
        self.after.write_text("{invalid", encoding="utf-8")
        with self.assertRaises(json.JSONDecodeError):
            fixture.verify(self.before, self.after)
        self.after.unlink()
        with self.assertRaises(OSError):
            fixture.verify(self.before, self.after)

    def test_false_success_from_a_title_only_probe_is_impossible(self):
        incomplete = {"schemaVersion": 8, "events": [
            {"title": event["title"]} for event in fixture.EVENTS]}
        self.write_pair(self.original, incomplete)
        with self.assertRaisesRegex(ValueError, "identity"):
            fixture.verify(self.before, self.after)


if __name__ == "__main__":
    unittest.main()
