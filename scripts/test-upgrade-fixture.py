#!/usr/bin/env python3
"""Execute the release workflow's UI driver against deterministic ADB fixtures.

These tests exercise command ordering, hint handling and failure boundaries.
They do not replace the emulator's real data-bearing signed upgrade gate.
"""
from pathlib import Path
import json
import os
import subprocess
import tempfile
import textwrap
import unittest

ROOT = Path(__file__).resolve().parents[1]
WORKFLOW = ROOT / '.github/workflows/release.yml'

FAKE_ADB = r'''
from pathlib import Path
import json
import sys
import xml.etree.ElementTree as ET

path = Path('state.json')
s = json.loads(path.read_text())
a = sys.argv[1:]
s.setdefault('commands', []).append(a)
if a[:2] == ['shell', 'uiautomator']:
    if s.get('dump_error'):
        s['dump_error_count'] = s.get('dump_error_count', 0) + 1
        path.write_text(json.dumps(s))
        raise SystemExit(1)
elif a[0] == 'pull':
    root = ET.Element('hierarchy')
    if s.get('picker_mode'):
        if s.get('picker_confirm'):
            ET.SubElement(root, 'node', {'package': 'app',
                'resource-id': 'android:id/button1', 'enabled': 'true',
                'bounds': '[850,1300][1030,1400]'})
        else:
            if s.get('has_document', True):
                ET.SubElement(root, 'node', {'text': 'CountAway-upgrade-v124.json',
                    'resource-id': 'android:id/title', 'enabled': 'true',
                    'bounds': '[189,515][761,572]'})
            if s.get('drawer_open'):
                ET.SubElement(root, 'node', {'text': 'Open from', 'enabled': 'true',
                    'bounds': '[42,83][340,168]'})
                if s.get('has_downloads', True):
                    ET.SubElement(root, 'node', {'text': 'Downloads', 'enabled': 'true',
                        'bounds': '[168,405][714,456]'})
    elif s.get('saved'):
        ET.SubElement(root, 'node', {'text': s['actual'], 'resource-id': 'app:id/eventTitle'})
    else:
        ET.SubElement(root, 'node', {'text': s.get('actual') or 'Trip',
            'resource-id': 'app:id/titleInput', 'focused': 'true',
            'enabled': 'false' if s.get('disabled') else 'true',
            'bounds': '[10,20][300,80]'})
        ET.SubElement(root, 'node', {'text': '', 'package': 'app', 'scrollable': 'true',
            'bounds': '[0,0][320,600]'})
        if not s.get('hidden_save') or s.get('scrolled'):
            ET.SubElement(root, 'node', {'text': 'Save', 'resource-id': 'app:id/saveButton',
                'enabled': 'true', 'bounds': '[10,500][300,560]'})
    ET.ElementTree(root).write(a[2], encoding='unicode')
elif a[:3] == ['shell', 'input', 'keyevent']:
    for key in a[3:]:
        if s.get('picker_mode') and key == 'KEYCODE_BACK':
            s['drawer_open'] = False
        elif key == 'KEYCODE_DEL':
            s['actual'] = s.get('actual', '')[:-1]
        elif key != 'KEYCODE_MOVE_END':
            raise SystemExit('Unexpected key event')
elif a[:3] == ['shell', 'input', 'text']:
    s['typed'] = s.get('typed', 0) + 1
    if s.get('input_error'):
        path.write_text(json.dumps(s))
        raise SystemExit(1)
    prefix = 'Y' if s.get('always_wrong') or (s.get('first_wrong') and s['typed'] == 1) else ''
    s['actual'] = s.get('actual', '') + prefix + a[3]
elif a[:3] == ['shell', 'input', 'swipe']:
    s['scrolled'] = True
elif a[:3] == ['shell', 'input', 'tap']:
    if s.get('picker_mode'):
        x, y = int(a[3]), int(a[4])
        if s.get('drawer_open'):
            if s.get('has_downloads', True) and 350 <= y <= 505 and x <= 735:
                s['drawer_open'] = False
                s['drawer_navigation_count'] = s.get('drawer_navigation_count', 0) + 1
            else:
                s['occluded_taps'] = s.get('occluded_taps', 0) + 1
        elif s.get('has_document', True) and 480 <= y <= 650:
            s['file_taps'] = s.get('file_taps', 0) + 1
            if not s.get('ignore_file_tap'):
                s['picker_confirm'] = True
    elif int(a[4]) > 400:
        s['saved'] = True
        s['save_count'] = s.get('save_count', 0) + 1
else:
    raise SystemExit('Unexpected ADB operation: ' + repr(a))
path.write_text(json.dumps(s))
'''


def driver_parts(source: str) -> tuple[str, str]:
    """Read only the existing helper heredoc/functions, without executing CI."""
    python_part = source.split("<<'PYUI'\n", 1)[1].split('\n          PYUI', 1)[0]
    shell_part = source.split('          dump_ui() {', 1)[1].split('          capture_runtime_state() {', 1)[0]
    return textwrap.dedent(python_part), textwrap.dedent('          dump_ui() {' + shell_part)


class UpgradeFixtureDriverTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls) -> None:
        cls.source = WORKFLOW.read_text()
        cls.parser, cls.driver = driver_parts(cls.source)
        compile(cls.parser, 'workflow-ui-helper', 'exec')

    def run_fixture(self, initial: dict, extra: str = '') -> tuple[subprocess.CompletedProcess, dict, str]:
        with tempfile.TemporaryDirectory() as directory:
            work = Path(directory)
            (work / 'state.json').write_text(json.dumps(initial))
            (work / 'fake_adb.py').write_text(FAKE_ADB)
            (work / 'countaway-ui.py').write_text(self.parser)
            (work / 'predecessor-home.xml').write_text(
                '<hierarchy><node resource-id="app:id/aboutButton" enabled="true" '
                'bounds="[901,89][1027,215]" /></hierarchy>')
            (work / 'acceptance-evidence').mkdir()
            script = 'set -euo pipefail\n' + self.driver + r'''
python3() { command python3 -S "$@"; }
adb() { python3 fake_adb.py "$@"; }
timeout() { shift; "$@"; }
sleep() { :; }
replace_fixture_title UpgradeProbe123
tap_fixture_save
wait_for_text UpgradeProbe123 acceptance-evidence/saved.xml
''' + extra
            syntax = subprocess.run(['bash', '-n'], input=script, text=True, capture_output=True)
            self.assertEqual(0, syntax.returncode, syntax.stderr)
            result = subprocess.run(['bash', '-c', script], cwd=work,
                env={**os.environ, 'RUNNER_TEMP': directory, 'PACKAGE_ID': 'app', 'API_LEVEL': '33'},
                text=True, capture_output=True, timeout=15)
            state = json.loads((work / 'state.json').read_text())
            receipt = work / 'acceptance-evidence/upgrade-input-api-33.txt'
            return result, state, receipt.read_text() if receipt.exists() else ''

    def assert_success(self, initial: dict, attempts: int = 1) -> None:
        result, state, receipt = self.run_fixture(initial)
        self.assertEqual(0, result.returncode, result.stderr)
        self.assertEqual('UpgradeProbe123', state['actual'])
        self.assertEqual(1, state['save_count'])
        self.assertEqual(attempts, state['typed'])
        self.assertIn('exact_input_verified=true', receipt)

    def test_empty_field_exposes_hint_instead_of_empty_xml_text(self):
        self.assert_success({'actual': ''})

    def test_existing_title_is_replaced_not_appended(self):
        self.assert_success({'actual': 'Existing title'})

    def test_hint_and_identically_named_real_title_both_work(self):
        self.assert_success({'actual': 'Trip'})

    def test_malformed_first_entry_is_replaced_before_single_save(self):
        self.assert_success({'actual': '', 'first_wrong': True}, attempts=2)

    def test_persistently_wrong_text_fails_without_saving(self):
        result, state, receipt = self.run_fixture({'actual': '', 'always_wrong': True})
        self.assertNotEqual(0, result.returncode)
        self.assertEqual(3, state['typed'])
        self.assertNotIn('saved', state)
        self.assertEqual('', receipt)

    def test_save_is_found_by_scrolling_once_not_blind_repeated_taps(self):
        self.assert_success({'actual': '', 'hidden_save': True})

    def test_each_ui_query_uses_a_new_device_path(self):
        result, state, _ = self.run_fixture({'actual': 'Previous title'})
        self.assertEqual(0, result.returncode, result.stderr)
        dumps = [a[3] for a in state['commands']
                 if a[:3] == ['shell', 'uiautomator', 'dump']]
        pulls = [a[1] for a in state['commands'] if a[:1] == ['pull']]
        self.assertGreaterEqual(len(dumps), 3)
        self.assertEqual(len(dumps), len(set(dumps)))
        self.assertEqual(dumps, pulls)
        self.assertTrue(all(p.startswith('/sdcard/countaway-ui-33-') for p in dumps))

    def test_dump_failure_stops_after_two_attempts(self):
        result, state, receipt = self.run_fixture({'actual': '', 'dump_error': True})
        self.assertNotEqual(0, result.returncode)
        self.assertEqual(2, state['dump_error_count'])
        self.assertIn('stage_exit=dump:', result.stderr)
        self.assertNotIn('typed', state)
        self.assertEqual('', receipt)

    def test_post_upgrade_about_tap_uses_observed_predecessor_button(self):
        result, state, _ = self.run_fixture({'actual': ''},
            'tap_predecessor_about predecessor-home.xml\n')
        self.assertEqual(0, result.returncode, result.stderr)
        self.assertIn(['shell', 'input', 'tap', '964', '152'], state['commands'])

    def test_post_upgrade_about_fails_closed_without_observed_button(self):
        result, state, _ = self.run_fixture({'actual': ''},
            'tap_predecessor_about missing-home.xml\n')
        self.assertNotEqual(0, result.returncode)
        self.assertNotIn(['shell', 'input', 'tap', '964', '152'], state['commands'])

    def run_picker_fixture(self, setup: str) -> tuple[subprocess.CompletedProcess, dict]:
        extra = """python3 - <<'PY'
import json
from pathlib import Path
p = Path('state.json')
state = json.loads(p.read_text())
state.update({"picker_mode": True, "drawer_open": True, """ + setup + """})
p.write_text(json.dumps(state))
PY
tap_document_file CountAway-upgrade-v124.json
"""
        result, state, _ = self.run_fixture({'actual': ''}, extra)
        return result, state

    def test_picker_closes_open_drawer_before_tapping_visible_file_label(self):
        result, state = self.run_picker_fixture('"has_downloads": True')
        self.assertEqual(0, result.returncode, result.stderr)
        self.assertTrue(state.get('picker_confirm'))
        self.assertEqual(1, state.get('drawer_navigation_count'))
        self.assertEqual(1, state.get('file_taps'))
        self.assertEqual(0, state.get('occluded_taps', 0))

    def test_picker_closes_unroutable_drawer_before_tapping_file(self):
        result, state = self.run_picker_fixture('"has_downloads": False')
        self.assertEqual(0, result.returncode, result.stderr)
        self.assertTrue(state.get('picker_confirm'))
        self.assertEqual(1, state.get('file_taps'))
        self.assertIn(['shell', 'input', 'keyevent', 'KEYCODE_BACK'], state['commands'])

    def test_signed_predecessor_matches_public_release(self):
        for key, value, count in (
            ("PREVIOUS_PUBLIC_VERSION", "1.3.1", 2),
            ("PREVIOUS_PUBLIC_APK_BYTES", "982166", 2),
            ("PREVIOUS_PUBLIC_VERSION_CODE", "20", 1),
            ("PREVIOUS_PUBLIC_APK_SHA256", "bbcebbbf4ea3518a84288606793f8f8a3ba978f9d3b2e2df65f0fb1b652d5457", 1),
        ):
            self.assertEqual(count, self.source.count(f'{key}: "{value}"'))

    def test_signed_upgrade_keeps_four_independent_evidence_sets(self):
        driver = self.source.split('          run_upgrade_case() {', 1)[1].split(
            '          if [[ "${API_LEVEL}" == "33" ]]; then', 1)[0]
        calls = [line.strip() for line in self.source.splitlines()
                 if line.strip().startswith('run_upgrade_case ')]
        self.assertEqual(['run_upgrade_case 11', 'run_upgrade_case 10', 'run_upgrade_case 9', 'run_upgrade_case 8'], calls)
        harness = r"""
set -euo pipefail
mkdir -p candidate acceptance-evidence
API_LEVEL=33
RUNNER_TEMP=.
PREVIOUS_PUBLIC_VERSION=1.3.1
PREVIOUS_PUBLIC_VERSION_CODE=20
VERSION=1.3.2
VERSION_CODE=21
PACKAGE_ID=app
PREVIOUS_APK=old.apk
CANDIDATE_APK=new.apk
UPGRADE_PROBE_TITLE=Probe
echo 'print("42 42")' > countaway-ui.py
adb() {
    case "$1 $2" in
        "install old.apk") test ! -e installed && echo old > installed ;;
        "install -r") test "$(cat installed)" = old && echo new > installed ;;
        "shell dumpsys")
            if [[ "$(cat installed)" == old ]]; then
                printf '  versionName=1.3.1\n  versionCode=20 minSdk=26\n'
            else
                printf '  versionName=1.3.2\n  versionCode=21 minSdk=26\n'
            fi ;;
        "shell pidof") echo 4242 ;;
        "uninstall app") rm installed ;;
    esac
}
for name in tap_resource replace_fixture_title tap_fixture_save wait_for_text tap_document_file dump_ui await_backup_idle tap_predecessor_about; do
    eval "$name() { :; }"
done
export_upgrade_snapshot() {
    local out="acceptance-evidence/upgrade-$1-data-api-33.json"
    cp "candidate/$document" "$out"
    if [[ "$1" == after && "$schema" == "$DAMAGE" ]]; then echo '{}' > "$out"; fi
}
run_upgrade_case() {
""" + driver + '\n'.join(calls)
        for damage in ('none', '11', '10', '9', '8', 'old-version', 'candidate-code'):
            with self.subTest(damage=damage), tempfile.TemporaryDirectory() as folder:
                root = Path(folder)
                (root / 'scripts').symlink_to(ROOT / 'scripts', target_is_directory=True)
                script = harness
                if damage == 'old-version':
                    script = script.replace('versionName=1.3.1', 'versionName=1.3.10')
                elif damage == 'candidate-code':
                    script = script.replace('versionCode=21 minSdk', 'versionCode=210 minSdk')
                result = subprocess.run(['bash', '-c', script], cwd=root, capture_output=True,
                                        text=True, env={**os.environ, 'DAMAGE': damage})
                if damage != 'none':
                    self.assertNotEqual(0, result.returncode)
                    if damage in ('old-version', 'candidate-code'):
                        self.assertNotIn('Checking public upgrade with schema 10', result.stdout)
                        self.assertFalse((root / 'acceptance-evidence/schema-11/verified.txt').exists())
                        continue
                    self.assertIn('upgrade_fixture=BLOCKED', result.stderr)
                    if damage == '9':
                        self.assertNotIn('Checking public upgrade with schema 8', result.stdout)
                    continue
                self.assertEqual(0, result.returncode, result.stderr)
                for version in (8, 9, 10, 11):
                    evidence = root / 'acceptance-evidence' / f'schema-{version}'
                    self.assertIn(f'predecessor=1.3.1 schema={version} ', (evidence / 'verified.txt').read_text())
                    for stage in ('before', 'after'):
                        data = json.loads((evidence / f'upgrade-{stage}-data-api-33.json').read_text())
                        self.assertEqual(version, data['schemaVersion'])

    def test_signed_upgrade_still_requires_version_and_exact_data_verification(self):
        after_install = self.source.split('            adb install -r "${CANDIDATE_APK}"', 1)[1]
        self.assertIn('tap_predecessor_about "acceptance-evidence/upgrade-created-api-${API_LEVEL}.xml"', after_install)
        self.assertIn('wait_for_text "v${VERSION}"', after_install)
        self.assertIn('scripts/upgrade-v124-fixture.py verify', after_install)
        self.assertIn('upgrade-after-data-api-${API_LEVEL}.json', after_install)

    def test_disabled_field_never_receives_text_or_saves(self):
        result, state, _ = self.run_fixture({'actual': '', 'disabled': True})
        self.assertNotEqual(0, result.returncode)
        self.assertNotIn('typed', state)
        self.assertNotIn('saved', state)

    def test_failed_adb_input_is_not_accepted(self):
        result, state, receipt = self.run_fixture({'actual': '', 'input_error': True})
        self.assertNotEqual(0, result.returncode)
        self.assertNotIn('saved', state)
        self.assertEqual('', receipt)


if __name__ == '__main__':
    unittest.main()
