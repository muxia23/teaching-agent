"""Layout table for the maynooth-light template.

Slot geometry (bounds, carrier position, font size, colour) is read from the
template SVGs, so the only hand-written facts here are which file backs each
layout and which {{MARKER}} each slot fills.
"""
from __future__ import annotations

import re
from dataclasses import dataclass
from functools import lru_cache
from pathlib import Path

TEMPLATES_ROOT = Path(__file__).resolve().parent.parent / "templates"
DEFAULT_TEMPLATE = "maynooth-light"

# layout -> (file, {slot: marker}, required slots)
_LAYOUTS: dict[str, tuple[str, dict[str, str], set[str]]] = {
    "cover": ("01_cover.svg", {"title": "TITLE", "subtitle": "SUBTITLE", "author": "AUTHOR", "date": "DATE"}, {"title"}),
    "agenda": ("02_toc.svg", {"title": "PAGE_TITLE", "items": "TOC_ITEM_1_TITLE"}, {"title", "items"}),
    "section": ("03_chapter.svg", {"number": "CHAPTER_NUM", "title": "CHAPTER_TITLE", "description": "CHAPTER_DESC"}, {"title"}),
    "content": ("04_content.svg", {"title": "PAGE_TITLE", "body": "CONTENT_AREA"}, {"title", "body"}),
    "two_column": ("05_two_column.svg", {"title": "PAGE_TITLE", "left": "LEFT_CONTENT", "right": "RIGHT_CONTENT"}, {"title", "left", "right"}),
    "diagram": ("06_diagram.svg", {"title": "PAGE_TITLE", "diagram": "DIAGRAM_AREA", "caption": "CAPTION"}, {"title", "diagram"}),
    "exercise": ("07_exercise.svg", {"title": "PAGE_TITLE", "body": "EXERCISE_CONTENT"}, {"title", "body"}),
    "summary": ("08_summary.svg", {"title": "PAGE_TITLE", "body": "KEY_MESSAGE"}, {"title", "body"}),
    "closing": ("09_ending.svg", {"title": "THANK_YOU", "subtitle": "ENDING_SUBTITLE", "contact": "CONTACT_INFO"}, {"title"}),
}
SYSTEM_MARKERS = {"COURSE_FOOTER", "PAGE_NUM"}
DIAGRAM_SLOT = "diagram"

_CARRIER_RE = re.compile(
    r'<g id="(?P<gid>[^"]+)"(?P<gattrs>[^>]*)data-pptx-bounds="(?P<bounds>[\d. ]+)"[^>]*>\s*'
    r'(?P<carrier><text(?P<tattrs>[^>]*data-pptx-carrier="true"[^>]*)>\{\{(?P<marker>[A-Z0-9_]+)\}\}</text>)'
)


@dataclass(frozen=True)
class Slot:
    name: str
    marker: str
    x: float
    y: float  # first baseline
    size: float
    fill: str
    bold: bool
    anchor: str
    bounds: tuple[float, float, float, float]  # x, y, w, h
    carrier: str  # original carrier element text, used for replacement


@dataclass(frozen=True)
class Layout:
    key: str
    file: str
    svg: str
    slots: dict[str, Slot]  # content slots by slot name
    system: dict[str, Slot]  # COURSE_FOOTER / PAGE_NUM by marker
    required: frozenset[str]


def _attr(attrs: str, name: str, default: str | None = None) -> str | None:
    m = re.search(rf'\b{name}="([^"]*)"', attrs)
    return m.group(1) if m else default


@lru_cache(maxsize=8)
def load_template(template: str = DEFAULT_TEMPLATE) -> dict[str, Layout]:
    root = TEMPLATES_ROOT / template / "templates"
    if not root.is_dir():
        raise KeyError(f"unknown template: {template}")
    layouts: dict[str, Layout] = {}
    for key, (file, slot_markers, required) in _LAYOUTS.items():
        svg = (root / file).read_text(encoding="utf-8")
        by_marker: dict[str, Slot] = {}
        for m in _CARRIER_RE.finditer(svg):
            t = m.group("tattrs")
            bx, by, bw, bh = (float(v) for v in m.group("bounds").split())
            marker = m.group("marker")
            by_marker[marker] = Slot(
                name=marker, marker=marker,
                x=float(_attr(t, "x", "0")), y=float(_attr(t, "y", "0")),
                size=float(_attr(t, "font-size", "28")), fill=_attr(t, "fill", "#1F2933"),
                bold=_attr(t, "font-weight") == "bold", anchor=_attr(t, "text-anchor", "start"),
                bounds=(bx, by, bw, bh), carrier=m.group("carrier"),
            )
        slots = {}
        for slot_name, marker in slot_markers.items():
            if marker not in by_marker:
                raise ValueError(f"{file}: marker {{{{{marker}}}}} not found")
            s = by_marker[marker]
            slots[slot_name] = Slot(**{**s.__dict__, "name": slot_name})
        system = {mk: by_marker[mk] for mk in SYSTEM_MARKERS if mk in by_marker}
        layouts[key] = Layout(key, file, svg, slots, system, frozenset(required))
    return layouts


def available_templates() -> list[str]:
    return sorted(p.name for p in TEMPLATES_ROOT.iterdir() if (p / "templates").is_dir())
