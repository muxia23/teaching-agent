import json
from pathlib import Path
import sys
import tempfile
import unittest
from unittest.mock import patch
import zipfile

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "scripts"))

from common import model_path
from import_assets import ARCHIVE_ROOT, import_assets


class PackagingTests(unittest.TestCase):
    def test_checkpoint_resolution_and_environment_override(self):
        with patch.dict("os.environ", {"V2_BASE_MODEL": ""}):
            self.assertEqual(model_path("base"), str(ROOT / "models/Qwen3-32B"))
            self.assertEqual(model_path("base", "models/custom"), str(ROOT / "models/custom"))
        with patch.dict("os.environ", {"V2_BASE_MODEL": "/models/deployed"}):
            self.assertEqual(model_path("base", "models/custom"), "/models/deployed")

    def archive(self, folder, files):
        path = Path(folder) / "delivery.zip"
        with zipfile.ZipFile(path, "w") as stream:
            for name, content in files.items():
                stream.writestr(ARCHIVE_ROOT + name, content)
        return path

    def test_import_selects_resources_and_keeps_source_code(self):
        with tempfile.TemporaryDirectory() as folder:
            archive = self.archive(folder, {
                "rag/chunks.jsonl": '{"chunk_id":"example"}\n',
                "scripts/common.py": "unexpected replacement",
                "data/full_scale/train.jsonl": "training rows",
            })
            destination = Path(folder) / "service"
            preview = import_assets(archive, destination, dry_run=True)
            self.assertEqual(preview["files"], ["rag/chunks.jsonl"])
            self.assertFalse(destination.exists())
            result = import_assets(archive, destination)
            self.assertEqual(json.loads((destination / "rag/chunks.jsonl").read_text()),
                             {"chunk_id": "example"})
            self.assertFalse((destination / "scripts").exists())
            self.assertFalse((destination / "data").exists())
            self.assertFalse(result["dry_run"])
            with self.assertRaises(FileExistsError):
                import_assets(archive, destination)

    def test_invalid_paths_are_rejected_before_any_extraction(self):
        with tempfile.TemporaryDirectory() as folder:
            archive = self.archive(folder, {
                "rag/chunks.jsonl": "valid",
                "rag/../../outside.txt": "invalid",
            })
            destination = Path(folder) / "service"
            with self.assertRaises(ValueError):
                import_assets(archive, destination)
            self.assertFalse(destination.exists())

    def test_missing_resource_group_reports_error(self):
        with tempfile.TemporaryDirectory() as folder:
            archive = self.archive(folder, {"scripts/common.py": "source"})
            with self.assertRaisesRegex(ValueError, "no resources"):
                import_assets(archive, Path(folder) / "service")


if __name__ == "__main__":
    unittest.main()

