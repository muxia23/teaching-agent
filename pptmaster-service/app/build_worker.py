"""Subprocess entry point: <workdir>/deck.json -> <workdir>/deck.pptx + <workdir>/svg/*.svg.

Run as `python -m app.build_worker <workdir>` so a hung conversion can be killed.
"""
from __future__ import annotations

import json
import sys
from pathlib import Path

from .compose import compose_slide
from .vendor import SCRIPTS_DIR

BODY_PX = 28.0
CANVAS = "0 0 1280 720"


def compose_deck(deck: dict, svg_dir: Path) -> tuple[list[Path], dict[str, str], list[str]]:
    svg_dir.mkdir(parents=True, exist_ok=True)
    files, notes, warnings = [], {}, []
    footer = str(deck.get("footer") or deck.get("title") or "")
    template = str(deck.get("template") or "maynooth-light").split("@", 1)[0]
    for position, slide in enumerate(deck.get("slides") or [], 1):
        composed = compose_slide(slide, template=template, footer=footer, page_number=position)
        if not composed.svg:
            raise ValueError(f"slide {position}: " + "; ".join(i["message"] for i in composed.issues))
        for item in composed.issues:
            warnings.append(f"slide {position} {item['slot']}: {item['message']}")
        path = svg_dir / f"{position:02d}.svg"
        path.write_text(composed.svg, encoding="utf-8")
        files.append(path)
        if str(slide.get("notes") or "").strip():
            notes[path.stem] = str(slide["notes"]).strip()
    if not files:
        raise ValueError("deck has no slides")
    return files, notes, warnings


def build(workdir: Path) -> None:
    deck = json.loads((workdir / "deck.json").read_text(encoding="utf-8"))
    files, notes, warnings = compose_deck(deck, workdir / "svg")
    (workdir / "warnings.json").write_text(json.dumps(warnings), encoding="utf-8")

    sys.path.insert(0, str(SCRIPTS_DIR))
    from attribution_guard import require_skill_integrity  # noqa: E402
    require_skill_integrity()
    from svg_to_pptx.drawingml.theme_fonts import MasterTextStyleSpec, infer_master_text_style_spec  # noqa: E402
    from svg_to_pptx.pptx_package.builder import create_pptx_with_native_svg  # noqa: E402

    inferred, _title_px, body_px = infer_master_text_style_spec(files)
    style = MasterTextStyleSpec(title_hpt=inferred.title_hpt,
                                body_hpt=int(round(inferred.body_hpt * BODY_PX / body_px)))
    output = workdir / "deck.pptx"
    ok = create_pptx_with_native_svg(
        svg_files=files, output_path=output, resource_root=workdir, canvas_format=None,
        expected_viewbox=CANVAS, verbose=False, transition=None, notes=notes, enable_notes=True,
        animation=None, image_optimize=False, native_objects=False, pptx_structure="structured",
        use_layout_placeholder_frames=True, master_text_style_spec=style,
        structure_name="maynooth-teaching",
    )
    if not ok or not output.is_file():
        raise RuntimeError("ppt-master did not produce a PPTX")
    fix_paragraph_bullets(output)


TEXT_BODY_TYPES = {"BODY", "OBJECT"}
SUB_LEVEL_INDENT_EMU = 36 * 9525


def fix_paragraph_bullets(path: Path) -> None:
    """Body placeholders inherit the master's bullet style. The converter writes
    an explicit bullet only for "• " lines, so mark every other paragraph as
    bullet-free and push smaller (sub-item) bullets one level in. Body
    placeholders are also top-anchored."""
    from pptx import Presentation
    from pptx.oxml.ns import qn

    pres = Presentation(str(path))
    for layout in pres.slide_layouts:
        for shape in layout.placeholders:
            if _is_text_body(shape):
                _anchor_top(shape)
    for slide in pres.slides:
        for shape in slide.placeholders:
            if not _is_text_body(shape):
                continue
            _anchor_top(shape)
            bullet_sizes = []
            paragraphs = shape.text_frame.paragraphs
            for para in paragraphs:
                ppr = para._p.get_or_add_pPr()
                if ppr.find(qn("a:buChar")) is not None:
                    bullet_sizes.append(_size(para))
            top = max((s for s in bullet_sizes if s), default=None)
            for para in paragraphs:
                ppr = para._p.get_or_add_pPr()
                if ppr.find(qn("a:buChar")) is None:
                    if ppr.find(qn("a:buNone")) is None:
                        bu_none = ppr.makeelement(qn("a:buNone"), {})
                        # schema order: ... bullet choice, tabLst, defRPr, extLst
                        later = [ppr.find(qn(t)) for t in ("a:tabLst", "a:defRPr", "a:extLst")]
                        later = [e for e in later if e is not None]
                        if later:
                            later[0].addprevious(bu_none)
                        else:
                            ppr.append(bu_none)
                    ppr.set("marL", "0")
                    ppr.set("indent", "0")
                elif top and _size(para) and _size(para) < top:
                    ppr.set("marL", str(int(ppr.get("marL", "0")) + SUB_LEVEL_INDENT_EMU))
    pres.save(str(path))


def _is_text_body(shape) -> bool:
    kind = shape.placeholder_format.type
    return kind is not None and kind.name in TEXT_BODY_TYPES and shape.has_text_frame


def _anchor_top(shape) -> None:
    # The converter centres a placeholder whose text nearly fills the slot; PowerPoint's
    # line heights then leave the block visibly lower than the title. Body text is top-aligned.
    shape.text_frame._txBody.bodyPr.set("anchor", "t")


def _size(para) -> int | None:
    for run in para.runs:
        if run.font.size:
            return run.font.size
    return None


def main(argv: list[str]) -> int:
    if len(argv) != 2:
        print("usage: python -m app.build_worker <workdir>", file=sys.stderr)
        return 2
    try:
        build(Path(argv[1]).resolve())
    except Exception as exc:  # reported to the parent through stderr
        print(f"build failed: {type(exc).__name__}: {exc}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main(sys.argv))
