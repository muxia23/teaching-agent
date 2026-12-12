"""Measure, wrap and lay out slot text as SVG <tspan> lines.

Calibri widths come from Carlito (metric-compatible, OFL). Consolas is
monospace; its advance is 0.55 em.
"""
from __future__ import annotations

from dataclasses import dataclass, field
from functools import lru_cache
from pathlib import Path

import unicodedata

from fontTools.ttLib import TTFont

FONT_DIR = Path(__file__).resolve().parent / "fonts"
LINE_HEIGHT = 1.25
BLOCK_GAP = 0.4
# Widths come from Calibri metrics, but a browser without Calibri (the app's slide previews) draws the
# text in Arial, about 10% wider; wrapping against the wider font keeps those lines on the slide.
SAFETY = 1.12
MONO_ADVANCE = 0.55
DEEP = "#24476F"
CODE_SIZE = 20
SUB_INDENT = 36  # PowerPoint has no per-paragraph x in one frame; sub-items only narrow the wrap width
BULLET = "• "
SUB_BULLET = "• "  # same marker; the PPTX post-process indents smaller bullets one level
ASCENT = 0.75
DESCENT = 0.25
ERROR_OVERFLOW = 0.05


class _Metrics:
    def __init__(self, path: Path):
        font = TTFont(str(path))
        self.upm = font["head"].unitsPerEm
        self.cmap = font.getBestCmap()
        self.hmtx = font["hmtx"].metrics

    def width(self, text: str, size: float) -> float:
        total = 0
        for ch in text:
            glyph = self.cmap.get(ord(ch))
            if glyph in self.hmtx and unicodedata.east_asian_width(ch) not in ("W", "F"):
                total += self.hmtx[glyph][0]
            else:
                # CJK and other glyphs Calibri lacks render from a fallback font at full width
                total += self.upm
        return total * size / self.upm * SAFETY


@lru_cache(maxsize=2)
def _metrics(bold: bool) -> _Metrics:
    return _Metrics(FONT_DIR / ("Carlito-Bold.ttf" if bold else "Carlito-Regular.ttf"))


def measure(text: str, size: float, bold: bool = False, mono: bool = False) -> float:
    if mono:
        return len(text) * size * MONO_ADVANCE
    return _metrics(bold).width(text, size)


def wrap(text: str, size: float, width: float, bold: bool = False) -> list[str]:
    """Greedy word wrap. Words longer than the width are split by character."""
    words = text.split()
    if not words:
        return [""]
    lines: list[str] = []
    current = ""
    for word in words:
        candidate = f"{current} {word}" if current else word
        if measure(candidate, size, bold) <= width:
            current = candidate
            continue
        if current:
            lines.append(current)
            current = ""
        while measure(word, size, bold) > width:
            cut = len(word)
            while cut > 1 and measure(word[:cut], size, bold) > width:
                cut -= 1
            lines.append(word[:cut])
            word = word[cut:]
        current = word
    lines.append(current)
    return lines


@dataclass
class Line:
    text: str
    x: float
    dy: float  # distance from the previous baseline (0 for the first line)
    size: float
    bold: bool = False
    fill: str | None = None
    mono: bool = False
    soft: bool = False  # continuation of the previous line's paragraph (word wrap)


@dataclass
class Fitted:
    lines: list[Line] = field(default_factory=list)
    height: float = 0.0  # first-line top to last-line bottom
    overflow: float = 0.0  # fraction of available height exceeded (0 when it fits)
    width_overflow: bool = False


def normalize_blocks(value) -> list[dict]:
    """Accept a plain string, a list of strings or {blocks:[...]}."""
    if value is None:
        return []
    if isinstance(value, str):
        return [{"type": "paragraph", "text": value}] if value.strip() else []
    if isinstance(value, list):
        return [{"type": "bullets", "items": value}]
    if isinstance(value, dict):
        blocks = value.get("blocks")
        if isinstance(blocks, list):
            return [b for b in blocks if isinstance(b, dict)]
        if "text" in value:
            return [{"type": "paragraph", "text": str(value["text"])}]
    return []


def layout_blocks(blocks: list[dict], *, x: float, width: float, size: float, bold: bool,
                  available_height: float) -> Fitted:
    out = Fitted()
    lh = size * LINE_HEIGHT
    pending_gap = 0.0

    def add(text: str, lsize: float, lbold=False, fill=None, mono=False, soft=False):
        nonlocal pending_gap
        dy = 0.0 if not out.lines else lsize * LINE_HEIGHT + pending_gap
        pending_gap = 0.0
        out.lines.append(Line(text, x, dy, lsize, lbold, fill, mono, soft))

    for block in blocks:
        kind = block.get("type", "paragraph")
        if out.lines:
            pending_gap = size * BLOCK_GAP
        if kind in ("heading", "paragraph"):
            is_heading = kind == "heading"
            for n, line in enumerate(wrap(str(block.get("text", "")), size, width, bold or is_heading)):
                add(line, size, bold or is_heading, DEEP if is_heading else None, soft=n > 0)
        elif kind == "bullets":
            for item in block.get("items") or []:
                subs = []
                if isinstance(item, dict):
                    subs = item.get("items") or []
                    item = item.get("text", "")
                _bullet(add, str(item), width, size, bold, BULLET)
                sub_size = max(size - 4, 16)
                for sub in subs:
                    _bullet(add, str(sub), width - SUB_INDENT, sub_size, bold, SUB_BULLET)
        elif kind == "code":
            max_chars = max(int(width // (CODE_SIZE * MONO_ADVANCE)), 1)
            for raw in str(block.get("code", block.get("text", ""))).splitlines() or [""]:
                raw = raw.rstrip().replace("\t", "    ")
                if len(raw) > max_chars:
                    out.width_overflow = True
                while len(raw) > max_chars:
                    add(raw[:max_chars], CODE_SIZE, fill=DEEP, mono=True)
                    raw = "  " + raw[max_chars:]
                add(raw if raw.strip() else " ", CODE_SIZE, fill=DEEP, mono=True)
        # unknown block types are ignored by design; compose reports them
    if out.lines:
        first, last = out.lines[0], out.lines[-1]
        baseline_span = sum(line.dy for line in out.lines[1:])
        out.height = first.size * ASCENT + baseline_span + last.size * DESCENT
        if available_height > 0 and out.height > available_height:
            out.overflow = (out.height - available_height) / available_height
    return out


def _bullet(add, text: str, width: float, size: float, bold: bool, marker: str):
    # PowerPoint renders the marker as a native bullet with a hanging indent of
    # about one em, so wrap the item text against the narrower width.
    indent = max(size * 0.95, 12.0)
    lines = wrap(text, size, width - indent, bold)
    add(marker + lines[0], size, bold)
    for cont in lines[1:]:
        add(cont, size, bold, soft=True)
