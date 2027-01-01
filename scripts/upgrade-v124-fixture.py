#!/usr/bin/env python3
"""Deterministic schema-8 through schema-11 evidence for public APK upgrades.

The signed release-candidate workflow imports this fixture through CountAway's
public backup UI, then exports pre/post-upgrade backups. This tool compares
event identity AND all stored values; it does not simulate an APK upgrade.
"""
from __future__ import annotations

import argparse
import json
from pathlib import Path

PREVIOUS_PUBLIC_VERSION = "1.3.1"
SUPPORTED_SCHEMAS = (8, 9, 10, 11)
SCHEMA_VERSION = 8

EVENTS = (
    {
        "id": "a5167e10-0000-4000-8000-000000000001",
        "title": "UpgradeDate124",
        "date": "2027-06-17",
        "type": "event",
        "iconKey": "calendar",
        "reminderKey": "off",
        "repeatRule": "none",
        "countMode": "count_down",
        "createdAt": "2026-10-30T12:00:00Z",
    },
    {
        "id": "a5167e10-0000-4000-8000-000000000002",
        "title": "UpgradeTimed124",
        "date": "2027-05-15",
        "type": "event",
        "iconKey": "calendar",
        "reminderKey": "off",
        "repeatRule": "none",
        "countMode": "count_down",
        "createdAt": "2026-10-30T12:00:00Z",
        "eventTime": "23:05",
        "eventZone": "America/Argentina/Buenos_Aires",
    },
    {
        "id": "a5167e10-0000-4000-8000-000000000003",
        "title": "UpgradeWeekly124",
        "date": "2026-10-18",
        "type": "event",
        "iconKey": "calendar",
        "reminderKey": "off",
        "repeatRule": "weekly",
        "countMode": "count_down",
        "createdAt": "2026-10-30T12:00:00Z",
        "eventTime": "00:05",
        "eventZone": "Europe/Madrid",
    },
    {
        "id": "a5167e10-0000-4000-8000-000000000004",
        "title": "UpgradeUp124",
        "date": "2025-08-14",
        "type": "event",
        "iconKey": "calendar",
        "reminderKey": "off",
        "repeatRule": "none",
        "countMode": "count_up",
        "createdAt": "2026-10-30T12:00:00Z",
        "eventTime": "12:00",
        "eventZone": "America/New_York",
    },
)


def expected_payload(schema: int = SCHEMA_VERSION) -> dict:
    events = [dict(e) for e in EVENTS]
    if type(schema) is not int or schema not in SUPPORTED_SCHEMAS:
        raise ValueError("Only public schemas 8 through 11 are supported")
    if schema >= 9:
        def extra(index: int, title: str, date: str, **fields) -> dict:
            return {**EVENTS[0], "id": f"a5167e10-0000-4000-8000-{index:012d}",
                    "title": title, "date": date, **fields}

        events.extend([
            extra(5, "Fin de mes · 東京 · Barcelona · Buenos Aires " * 2 + "🌎",
                  "2024-01-31", repeatRule="monthly", reminderKey="one_day"),
            extra(6, "Leap day", "2024-02-29", repeatRule="yearly"),
            extra(7, "Past event", "2019-01-01"),
            extra(8, "Practice", "2026-10-20", countMode="count_up", progress={
                "goalDays": 365, "recording": True,
                "history": [{"start": "2026-10-05", "end": "2026-10-20"},
                            {"start": "2026-09-11", "end": "2026-10-05"}],
            }),
        ])
    payload = {"schemaVersion": schema, "events": events}
    if schema >= 10:
        payload["tags"] = [
            {"id": "travel", "name": "Viajes", "color": "#008C85"},
            {"id": "family", "name": "家族"},
            {"id": "unused", "name": "Sense ús", "color": "#000000"},
        ]
        events[0].update(tagIds=["family", "travel"], note="Café · 東京 🌎\nSegundo día")
        events[4].update(skippedReminderDate="2024-02-28")
        events[6].update(archived=True, tagIds=["travel"], note="Arxiu")
    if schema == 11:
        # One hour on the New York clock spans two elapsed hours across the fall transition.
        events[3].update(date="2025-11-02", eventTime="02:30", tagIds=["travel"],
                         note="First hour · segunda vuelta", progress={
            "recording": True, "goalDays": 365,
            "history": [{"start": "2025-11-02", "end": "2025-11-02",
                         "startAt": "2025-11-02T01:30-04:00", "endAt": "2025-11-02T02:30-05:00"}],
        })
        # Removing the current time must not erase an earlier timed interval.
        events[7].update(archived=True, tagIds=["family"], note="記録 · Arxiu")
        events[7]["progress"]["history"][0].update(
            startAt="2026-10-05T18:47-03:00", endAt="2026-10-20T08:05-03:00")
    return payload


def read_json(path: Path) -> dict:
    def unique_fields(pairs):
        result = {}
        for key, value in pairs:
            if key in result:
                raise ValueError(f"Duplicate backup field: {key}")
            result[key] = value
        return result

    data = json.loads(path.read_text(encoding="utf-8"), object_pairs_hook=unique_fields)
    if not isinstance(data, dict):
        raise ValueError("Backup root must be an object")
    return data


def assert_exact_events(payload: dict, label: str, schema: int = SCHEMA_VERSION) -> dict[str, dict]:
    if type(payload.get("schemaVersion")) is not int or payload["schemaVersion"] != schema:
        raise ValueError(f"{label}: incorrect schema version")
    baseline = expected_payload(schema)
    if set(payload) != set(baseline) or payload.get("tags") != baseline.get("tags"):
        raise ValueError(f"{label}: missing or altered catalog or document fields")
    reference = baseline["events"]
    records = payload.get("events")
    if not isinstance(records, list) or len(records) != len(reference):
        raise ValueError(f"{label}: missing or extra events")
    if any(not isinstance(event, dict) or not isinstance(event.get("id"), str)
           for event in records):
        raise ValueError(f"{label}: malformed event identity")
    by_id = {event["id"]: event for event in records}
    expected = {event["id"]: event for event in reference}
    if len(by_id) != len(reference) or set(by_id) != set(expected):
        raise ValueError(f"{label}: event IDs were changed, duplicated or lost")
    for event_id, event in expected.items():
        # JSON booleans must not compare equal to integers in progress fields.
        if json.dumps(by_id[event_id], sort_keys=True) != json.dumps(event, sort_keys=True):
            diffs = sorted(set(by_id[event_id]) | set(event))
            differing = [key for key in diffs if key not in by_id[event_id] or key not in event
                         or json.dumps(by_id[event_id][key], sort_keys=True) != json.dumps(event[key], sort_keys=True)]
            raise ValueError(f"{label}: altered stored values for {event['title']}: {differing}")
    return by_id


def verify(before: Path, after: Path, schema: int = SCHEMA_VERSION) -> None:
    previous = assert_exact_events(read_json(before), "before", schema)
    updated = assert_exact_events(read_json(after), "after", schema)
    if previous != updated:
        raise ValueError("Pre/post-upgrade event identities or values differ")


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    sub = parser.add_subparsers(dest="command", required=True)
    generate = sub.add_parser("generate")
    generate.add_argument("output", type=Path)
    check = sub.add_parser("verify")
    check.add_argument("before", type=Path)
    check.add_argument("after", type=Path)
    check.add_argument("--predecessor", default=PREVIOUS_PUBLIC_VERSION)
    for command in (generate, check):
        command.add_argument("--schema", type=int, choices=SUPPORTED_SCHEMAS, default=SCHEMA_VERSION)
    args = parser.parse_args()
    payload = expected_payload(args.schema)
    try:
        if args.command == "generate":
            with args.output.open("x", encoding="utf-8") as stream:
                json.dump(payload, stream, ensure_ascii=False, separators=(",", ":"))
                stream.write("\n")
            print(f"upgrade_fixture=generated schema={args.schema} events={len(payload['events'])}")
        else:
            verify(args.before, args.after, args.schema)
            print(f"upgrade_fixture=PASS predecessor={args.predecessor} "
                  f"schema={args.schema} events={len(payload['events'])} ids_and_values=preserved")
    except (ValueError, OSError, json.JSONDecodeError) as error:
        parser.exit(1, f"upgrade_fixture=BLOCKED: {error}\n")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
