import copy
import json
from pathlib import Path
import sys
import tempfile
import unittest

from jsonschema import validate

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "scripts"))

from common import apply_patch, digest
from teaching_runtime import SCHEMA, PreferenceStore, effective_preferences


class ContractTests(unittest.TestCase):
    def setUp(self):
        self.deck = json.loads((ROOT / "examples/lesson.json").read_text())
        self.patch = json.loads((ROOT / "examples/patch.json").read_text())

    def test_example_patch_changes_only_authorized_content(self):
        validate(self.deck, SCHEMA["SlideSpec.v1"])
        validate(self.patch, SCHEMA["Patch.v1"])
        before = copy.deepcopy(self.deck)
        changed = apply_patch(self.deck, self.patch, [["E:example", "content"]], [])
        validate(changed, SCHEMA["SlideSpec.v1"])
        self.assertEqual(self.deck, before)
        self.assertEqual(changed["version"], before["version"] + 1)
        changed["version"] = before["version"]
        changed["slides"][0]["elements"][1]["content"] = before["slides"][0]["elements"][1]["content"]
        self.assertEqual(changed, before)

    def test_locked_stale_and_out_of_scope_edits_are_rejected(self):
        for key, value, expected in [
            ("lock", ["E:example"], "locked"),
            ("allowed", [], "outside_allowed_fields"),
            ("version", 0, "stale_version"),
            ("hash", digest("different content"), "stale_value"),
        ]:
            proposal = copy.deepcopy(self.patch)
            allowed = [["E:example", "content"]]
            locked = []
            if key == "lock": locked = value
            elif key == "allowed": allowed = value
            elif key == "version": proposal["base_version"] = value
            else: proposal["operations"][0]["old_value_hash"] = value
            with self.subTest(case=key), self.assertRaisesRegex(ValueError, expected):
                apply_patch(self.deck, proposal, allowed, locked)

    def test_preference_scope_and_temporary_override(self):
        rules = json.loads((ROOT / "examples/preferences.json").read_text())
        self.assertEqual(effective_preferences(rules, "algorithms_programming")["font_size"], 24)
        self.assertEqual(effective_preferences(rules, "database_foundations")["font_size"], 22)
        self.assertEqual(effective_preferences(rules, "algorithms_programming", {"font_size": 28})["font_size"], 28)
        self.assertEqual(effective_preferences(rules, "algorithms_programming")["font_size"], 24)

    def test_unconfirmed_write_fails_and_confirmation_persists(self):
        rule = {"rule_id": "P:order", "scope": "algorithms_programming",
                "key": "explanation_order", "value": "example_first"}
        action = {"schema_version": "PreferenceAction.v1", "action": "propose",
                  "proposal": rule, "memory_writes": [{"op": "upsert", "rule": rule}],
                  "effective_preferences": {}, "review_updates": []}
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / "preferences.json"
            store = PreferenceStore(path, [])
            with self.assertRaisesRegex(ValueError, "unconfirmed"):
                store.commit_model(action)
            self.assertFalse(path.exists())
            action["action"] = "confirm"
            store.commit_model(action)
            self.assertEqual(PreferenceStore(path, []).memory, [rule])


if __name__ == "__main__":
    unittest.main()
