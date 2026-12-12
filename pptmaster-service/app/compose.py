"""Compose one SlideContent into a full template page SVG."""
from __future__ import annotations

import re
from dataclasses import dataclass, field

from . import diagram as diagram_mod
from .layouts import DEFAULT_TEMPLATE, DIAGRAM_SLOT, Layout, Slot, load_template
from .textfit import ASCENT, ERROR_OVERFLOW, Line, layout_blocks, normalize_blocks

_CONTROL_RE = re.compile(r"[\x00-\x08\x0b\x0c\x0e-\x1f]")
# Text slots whose font grows when the content is short, so a four-bullet slide does not leave the
# lower half of the page empty. The font grows while the text fills at most GROW_FILL of the slot.
GROW_SLOTS = {"body", "left", "right", "items"}
GROW_MAX = 36
GROW_STEP = 2
GROW_FILL = 0.7
MONO_FAMILY = "Consolas, &quot;Courier New&quot;, monospace"


@dataclass
class Composed:
    svg: str
    issues: list[dict] = field(default_factory=list)

    @property
    def errors(self) -> list[dict]:
        return [i for i in self.issues if i["severity"] == "error"]


def issue(severity: str, slot: str, message: str) -> dict:
    return {"severity": severity, "slot": slot, "message": message}


def escape(text: str) -> str:
    text = _CONTROL_RE.sub("", text)
    return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace('"', "&quot;")


def _render_lines(slot: Slot, lines: list[Line]) -> str:
    parts = []
    for i, line in enumerate(lines):
        attrs = [f'x="{line.x:g}"']
        if i:
            attrs.append(f'dy="{line.dy:g}"')
            attrs.append(f'data-paragraph-soft-break="{1 if line.soft else 0}"')
        if line.size != slot.size:
            attrs.append(f'font-size="{line.size:g}"')
        if line.bold and not slot.bold:
            attrs.append('font-weight="bold"')
        if line.fill and line.fill != slot.fill:
            attrs.append(f'fill="{line.fill}"')
        if line.mono:
            attrs.append(f'font-family="{MONO_FAMILY}"')
        text = escape(line.text) if line.text.strip() else " "
        if line.mono and line.text.strip():
            # the PPTX converter drops leading ASCII spaces; NBSP keeps code indentation
            indent = len(text) - len(text.lstrip(" "))
            text = " " * indent + text[indent:]
        parts.append(f"<tspan {' '.join(attrs)}>{text}</tspan>")
    return "".join(parts)


def _replace_carrier(svg: str, slot: Slot, inner: str) -> str:
    new_carrier = slot.carrier.replace("{{" + slot.marker + "}}", inner)
    return svg.replace(slot.carrier, new_carrier, 1)


def _space(slot: Slot) -> tuple[float, float]:
    """Available height and width for the slot's text."""
    bx, by, bw, bh = slot.bounds
    return by + bh - (slot.y - slot.size * ASCENT), bx + bw - slot.x


def _grown_size(slot: Slot, blocks: list[dict]) -> float:
    """The largest font size up to GROW_MAX at which the text still fills at most GROW_FILL of the slot."""
    available, width = _space(slot)
    best = slot.size
    size = slot.size + GROW_STEP
    while size <= GROW_MAX:
        fitted = layout_blocks(blocks, x=slot.x, width=width, size=size, bold=slot.bold,
                               available_height=available)
        if fitted.height > available * GROW_FILL:
            break
        best = size
        size += GROW_STEP
    return best


def _fit_slot(slot: Slot, blocks: list[dict], name: str, issues: list[dict], size: float | None = None) -> str:
    available, width = _space(slot)
    fitted = layout_blocks(blocks, x=slot.x, width=width, size=size or slot.size, bold=slot.bold,
                           available_height=available)
    if fitted.overflow > ERROR_OVERFLOW:
        issues.append(issue("error", name, f"text overflows the {name} slot by {fitted.overflow:.0%}; "
                                           f"shorten it (about {len(fitted.lines)} lines now)"))
    elif fitted.overflow > 0:
        issues.append(issue("warning", name, f"text slightly exceeds the {name} slot ({fitted.overflow:.0%})"))
    if fitted.width_overflow:
        issues.append(issue("warning", name, f"code lines in {name} were wrapped; keep code lines short"))
    return _render_lines(slot, fitted.lines)


def compose_slide(slide: dict, *, template: str = DEFAULT_TEMPLATE, footer: str = "",
                  page_number: int | None = None) -> Composed:
    issues: list[dict] = []
    layouts = load_template(template)
    key = str(slide.get("layout", ""))
    layout: Layout | None = layouts.get(key)
    if layout is None:
        return Composed("", [issue("error", "layout", f"unknown layout {key!r}; use one of {sorted(layouts)}")])

    slots_in = slide.get("slots") or {}
    if not isinstance(slots_in, dict):
        slots_in = {}
    unknown = sorted(set(slots_in) - set(layout.slots))
    if unknown:
        issues.append(issue("warning", "slots", f"layout {key} has no slot(s) {unknown}; ignored"))

    svg = layout.svg
    extra = ""
    sizes = {name: _grown_size(slot, normalize_blocks(slots_in.get(name)))
             for name, slot in layout.slots.items() if name in GROW_SLOTS and normalize_blocks(slots_in.get(name))}
    if sizes and key == "two_column":
        # both columns use one size so the slide reads as a pair
        shared = min(sizes.values())
        sizes = {name: shared for name in sizes}
    for name, slot in layout.slots.items():
        if name == "title":
            value = slide.get("title") or slots_in.get("title")
        else:
            value = slots_in.get(name)
        if name == DIAGRAM_SLOT:
            fragment = _diagram_fragment(value)
            if not fragment:
                issues.append(issue("error", name, "diagram slot needs an svg block"))
                svg = _replace_carrier(svg, slot, " ")
                continue
            try:
                markup, warns = diagram_mod.sanitize(fragment)
            except diagram_mod.DiagramError as exc:
                issues.append(issue("error", name, str(exc)))
                svg = _replace_carrier(svg, slot, " ")
                continue
            issues.extend(issue("warning", name, w) for w in warns)
            overlaps = diagram_mod.text_overlaps(markup)
            if overlaps:
                issues.append(issue("error", name, "diagram labels overlap: " + "; ".join(overlaps[:3])
                                    + "; move them apart so every label has its own space"))
            svg = _replace_carrier(svg, slot, " ")
            extra = diagram_mod.diagram_group(markup, slot.bounds)
            continue
        blocks = normalize_blocks(value)
        bad = [b.get("type") for b in blocks if b.get("type") not in ("heading", "paragraph", "bullets", "code")]
        if bad:
            issues.append(issue("warning", name, f"unsupported block type(s) {bad} in {name}; ignored"))
        if not blocks:
            if name in layout.required:
                issues.append(issue("error", name, f"{name} is required for layout {key}"))
            svg = _replace_carrier(svg, slot, " ")
            continue
        svg = _replace_carrier(svg, slot, _fit_slot(slot, blocks, name, issues, sizes.get(name)))

    for marker, slot in layout.system.items():
        text = footer if marker == "COURSE_FOOTER" else (str(page_number) if page_number else " ")
        svg = _replace_carrier(svg, slot, escape(text) if text.strip() else " ")
    if extra:
        svg = svg.replace("</svg>", extra + "\n</svg>")
    return Composed(svg, issues)


def _diagram_fragment(value) -> str:
    if isinstance(value, str):
        return value
    if isinstance(value, dict):
        for block in value.get("blocks") or []:
            if isinstance(block, dict) and block.get("type") == "svg":
                return str(block.get("svg") or block.get("text") or "")
        if "svg" in value:
            return str(value["svg"])
    return ""
