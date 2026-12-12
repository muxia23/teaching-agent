"""Paths into the vendored ppt-master skill."""
from pathlib import Path

VENDOR_DIR = Path(__file__).resolve().parent.parent / "vendor" / "ppt-master"
SCRIPTS_DIR = VENDOR_DIR / "scripts"
CHECKER = SCRIPTS_DIR / "svg_quality_checker.py"
VERSION = "63a0367"
