"""Run ppt-master's svg_quality_checker on composed pages."""
from __future__ import annotations

import json
import subprocess
import sys
import tempfile
from pathlib import Path

from .vendor import CHECKER

TIMEOUT_S = 60


def check_pages(pages: dict[str, str]) -> dict[str, list[dict]]:
    """pages: {file stem: svg}. Returns {stem: [issue, ...]} using checker errors/warnings."""
    with tempfile.TemporaryDirectory(prefix="pm-check-") as tmp:
        root = Path(tmp)
        for stem, svg in pages.items():
            (root / f"{stem}.svg").write_text(svg, encoding="utf-8")
        proc = subprocess.run([sys.executable, str(CHECKER), str(root), "--json"],
                              capture_output=True, text=True, timeout=TIMEOUT_S, cwd=tmp)
        report_path = root / "svg_quality_report.json"
        if not report_path.is_file():
            tail = "\n".join((proc.stderr or proc.stdout).splitlines()[-20:])
            raise RuntimeError(f"svg_quality_checker produced no report: {tail}")
        report = json.loads(report_path.read_text(encoding="utf-8"))
    result: dict[str, list[dict]] = {stem: [] for stem in pages}
    for entry in report.get("files", []):
        stem = Path(entry.get("file", "")).stem
        bucket = result.setdefault(stem, [])
        for message in entry.get("errors", []):
            bucket.append({"severity": "error", "slot": "page", "message": _text(message)})
        for message in entry.get("warnings", []):
            bucket.append({"severity": "warning", "slot": "page", "message": _text(message)})
    return result


def _text(message) -> str:
    if isinstance(message, dict):
        return str(message.get("message") or message)
    return str(message)
