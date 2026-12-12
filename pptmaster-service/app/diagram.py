"""Sanitize a model-authored SVG fragment for the diagram slot.

The fragment uses a local 0 0 760 500 canvas. Only basic shapes and text survive;
anything else (script, image, style, class, href, event handlers) is dropped.
"""
from __future__ import annotations

import re
from xml.etree import ElementTree as ET

SVG_NS = "http://www.w3.org/2000/svg"
CANVAS_W, CANVAS_H = 760, 500
PALETTE = {"#6F9BCC", "#24476F", "#1F2933", "#5B6B7F", "#EEF3F9", "#DCE7F3", "#FFFFFF"}
DEFAULT_COLOR = "#24476F"
ALLOWED_TAGS = {"g", "rect", "circle", "ellipse", "line", "polyline", "polygon", "path", "text", "tspan"}
ALLOWED_ATTRS = {
    "x", "y", "x1", "y1", "x2", "y2", "cx", "cy", "r", "rx", "ry", "width", "height", "points", "d",
    "dx", "dy", "fill", "stroke", "stroke-width", "stroke-dasharray", "stroke-linecap", "stroke-linejoin",
    "opacity", "fill-opacity", "stroke-opacity", "font-size", "font-weight", "text-anchor", "transform",
}
COLOR_ATTRS = {"fill", "stroke"}
NUMERIC_ATTRS = {"x", "y", "x1", "y1", "x2", "y2", "cx", "cy"}
_TRANSFORM_RE = re.compile(r"^\s*((translate|rotate|scale)\(\s*-?[\d.]+(\s*[ ,]\s*-?[\d.]+){0,2}\s*\)\s*)+$")
_HEX_RE = re.compile(r"^#([0-9a-fA-F]{3}|[0-9a-fA-F]{6})$")


class DiagramError(ValueError):
    pass


def _local(tag: str) -> str:
    return tag.split("}", 1)[-1]


def _color(value: str) -> str | None:
    v = value.strip()
    if v.lower() == "none":
        return "none"
    if _HEX_RE.match(v):
        if len(v) == 4:
            v = "#" + "".join(c * 2 for c in v[1:])
        return v.upper()
    return None


def sanitize(fragment: str) -> tuple[str, list[str]]:
    """Return (clean inner SVG markup, warnings). Raises DiagramError when unusable."""
    warnings: list[str] = []
    text = (fragment or "").strip()
    if not text:
        raise DiagramError("diagram SVG is empty")
    text = re.sub(r"<\?xml[^>]*\?>", "", text)
    try:
        root = ET.fromstring(f'<svg xmlns="{SVG_NS}">{text}</svg>')
    except ET.ParseError:
        try:  # a full <svg> document
            root = ET.fromstring(text)
        except ET.ParseError as exc:
            raise DiagramError(f"diagram SVG is not well-formed XML: {exc}") from exc
    while len(root) == 1 and _local(root[0].tag) == "svg":
        root = root[0]

    dropped: set[str] = set()
    off_palette: set[str] = set()
    out_of_canvas = False

    def clean(el: ET.Element) -> ET.Element | None:
        nonlocal out_of_canvas
        tag = _local(el.tag)
        if tag not in ALLOWED_TAGS:
            dropped.add(tag)
            return None
        new = ET.Element(tag)
        for key, value in el.attrib.items():
            name = _local(key)
            if name not in ALLOWED_ATTRS:
                dropped.add(f"@{name}")
                continue
            if name in COLOR_ATTRS:
                color = _color(value)
                if color is None or (color != "none" and color not in PALETTE):
                    off_palette.add(value)
                    color = DEFAULT_COLOR
                value = color
            elif name == "transform" and not _TRANSFORM_RE.match(value):
                dropped.add("@transform")
                continue
            elif name in NUMERIC_ATTRS:
                try:
                    num = float(value)
                except ValueError:
                    dropped.add(f"@{name}")
                    continue
                limit = CANVAS_H if "y" in name else CANVAS_W
                if num < 0 or num > limit:
                    out_of_canvas = True
            new.set(name, value)
        if tag in ("text", "tspan"):
            new.text = el.text
        for child in el:
            c = clean(child)
            if c is not None:
                new.append(c)
            if tag in ("text", "tspan") and child.tail:
                (c if c is not None else new).tail = child.tail
        return new

    kept = [c for c in (clean(child) for child in root) if c is not None]
    if not kept:
        raise DiagramError("diagram SVG has no drawable elements")
    if dropped:
        warnings.append("diagram: removed unsupported " + ", ".join(sorted(dropped)))
    if off_palette:
        warnings.append("diagram: colours outside the template palette replaced: " + ", ".join(sorted(off_palette)[:5]))
    if out_of_canvas:
        warnings.append("diagram: some coordinates fall outside the 760x500 canvas")
    ET.register_namespace("", SVG_NS)
    markup = "".join(ET.tostring(el, encoding="unicode") for el in kept)
    markup = markup.replace(f' xmlns="{SVG_NS}"', "").replace(f"xmlns:ns0=\"{SVG_NS}\"", "")
    return markup, warnings


def diagram_group(markup: str, bounds: tuple[float, float, float, float]) -> str:
    x, y, w, h = bounds
    return (f'<g id="diagram-art" data-pptx-bounds="{x:g} {y:g} {w:g} {h:g}" '
            f'transform="translate({x:g},{y:g})" font-family="Calibri, Arial, sans-serif">{markup}</g>')


_TRANSLATE_RE = re.compile(r"translate\(\s*(-?[\d.]+)(?:\s*[ ,]\s*(-?[\d.]+))?\s*\)")
DEFAULT_FONT_SIZE = 16.0
MIN_OVERLAP = 2.0  # px in both directions; touching boxes are fine


def _num(value, default: float) -> float:
    try:
        return float(value)
    except (TypeError, ValueError):
        return default


def _label_boxes(markup: str) -> list[tuple[str, tuple[float, float, float, float]]]:
    """Approximate (text, (left, top, right, bottom)) for every text line in the fragment.
    Subtrees with rotate/scale transforms are skipped: their boxes are not axis-aligned."""
    from .textfit import measure  # local import: textfit loads font metrics

    root = ET.fromstring(f"<svg>{markup}</svg>")
    boxes = []

    def line_box(text, x, y, size, anchor, bold):
        text = (text or "").strip()
        if not text:
            return
        width = measure(text, size, bold)
        left = x - width / 2 if anchor == "middle" else x - width if anchor == "end" else x
        boxes.append((text, (left, y - size * 0.75, left + width, y + size * 0.25)))

    def walk(el, dx, dy, size, anchor, bold):
        transform = el.get("transform", "")
        if transform:
            if "rotate" in transform or "scale" in transform:
                return
            for m in _TRANSLATE_RE.finditer(transform):
                dx += float(m.group(1))
                dy += float(m.group(2) or 0)
        size = _num(el.get("font-size"), size)
        anchor = el.get("text-anchor", anchor)
        bold = el.get("font-weight", "bold" if bold else "normal") in ("bold", "600", "700", "800", "900")
        if el.tag != "text":
            for child in el:
                walk(child, dx, dy, size, anchor, bold)
            return
        x, y = _num(el.get("x"), 0.0), _num(el.get("y"), 0.0)
        line_box(el.text, x + dx, y + dy, size, anchor, bold)
        for span in el:
            if span.tag != "tspan":
                continue
            x = _num(span.get("x"), x)
            y = _num(span.get("y"), y + _num(span.get("dy"), 0.0))
            span_bold = span.get("font-weight", "bold" if bold else "normal") in ("bold", "600", "700")
            line_box(span.text, x + dx, y + dy, _num(span.get("font-size"), size),
                     span.get("text-anchor", anchor), span_bold)

    for child in root:
        walk(child, 0.0, 0.0, DEFAULT_FONT_SIZE, "start", False)
    return boxes


def text_overlaps(markup: str) -> list[str]:
    """Pairs of diagram labels whose estimated boxes overlap (rendered text would collide)."""
    boxes = _label_boxes(markup)
    found = []
    for i, (a_text, a) in enumerate(boxes):
        for b_text, b in boxes[i + 1:]:
            if min(a[2], b[2]) - max(a[0], b[0]) > MIN_OVERLAP and min(a[3], b[3]) - max(a[1], b[1]) > MIN_OVERLAP:
                found.append(f"{a_text!r} overlaps {b_text!r}")
    return found
