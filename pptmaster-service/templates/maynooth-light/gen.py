"""Generate the Maynooth teaching deck template SVGs (ppt-master structured deck).

Usage: python gen.py [theme_id] [out_dir]   (default theme: navy, out: ./templates)
"""
import base64
import sys
from pathlib import Path

FONT = "Calibri, Arial, sans-serif"
# Official Maynooth University lockup (456x192), embedded so page SVGs stay self-contained.
LOGO = Path(__file__).parent / "assets" / "maynooth-logo.png"

# Each theme: brand pages (cover/section/closing) + content pages.
THEMES = {
    "navy": dict(name="Navy & Gold", brand_bg="#003771", brand_title="#FFFFFF", brand_sub="#C9D6E8",
                 accent="#F0AB00", band="#003771", band_title="#FFFFFF", band_rule="#F0AB00",
                 secondary="#006778", ink="#1D1D1F", muted="#5F6675", panel="#F2F5F9", rule="#D6DCE3",
                 content_bg="#FFFFFF", tag_text="#003771"),
    "ivory": dict(name="Ivory & Ink", brand_bg="#FAF7F2", brand_title="#0B2545", brand_sub="#5F6675",
                  accent="#B88A2E", band="#FAF7F2", band_title="#0B2545", band_rule="#B88A2E",
                  secondary="#006778", ink="#1F2328", muted="#6B6F76", panel="#F3EFE7", rule="#E2DCD0",
                  content_bg="#FFFFFF", tag_text="#FFFFFF"),
    "teal": dict(name="Deep Teal", brand_bg="#0F3D3E", brand_title="#F4EFE6", brand_sub="#A9C5C1",
                 accent="#E3B23C", band="#0F3D3E", band_title="#F4EFE6", band_rule="#E3B23C",
                 secondary="#2A7F78", ink="#1D2626", muted="#5E6B6A", panel="#EEF4F3", rule="#D3E0DE",
                 content_bg="#FFFFFF", tag_text="#0F3D3E"),
    "burgundy": dict(name="Heritage Burgundy", brand_bg="#822327", brand_title="#FFF8F0", brand_sub="#E9C9C3",
                     accent="#E8B04A", band="#F7F1EC", band_title="#822327", band_rule="#822327",
                     secondary="#3A5A6B", ink="#2A1F1F", muted="#6E6262", panel="#F7F1EC", rule="#E6DAD2",
                     content_bg="#FFFFFF", tag_text="#FFFFFF"),
    "graphite": dict(name="Graphite Modern", brand_bg="#1E2329", brand_title="#FFFFFF", brand_sub="#AEB6C2",
                     accent="#F0AB00", band="#FFFFFF", band_title="#1E2329", band_rule="#F0AB00",
                     secondary="#006778", ink="#1E2329", muted="#6A717C", panel="#F3F4F6", rule="#E1E4E8",
                     content_bg="#FFFFFF", tag_text="#1E2329"),
}


def build(t):
    def root(master, master_name, layout, layout_name, body):
        return (
            '<?xml version="1.0" encoding="UTF-8"?>\n'
            '<svg xmlns="http://www.w3.org/2000/svg" width="1280" height="720" viewBox="0 0 1280 720"\n'
            f'  data-pptx-master="{master}" data-pptx-master-name="{master_name}"\n'
            f'  data-pptx-layout="{layout}" data-pptx-layout-name="{layout_name}" font-family="{FONT}">\n'
            f"{body}</svg>\n"
        )

    def atom(tag, id_, layer, **attrs):
        a = " ".join(f'{k.replace("_", "-")}="{v}"' for k, v in attrs.items())
        return f'  <{tag} id="{id_}" {a} data-pptx-layer="{layer}" data-pptx-editable="false"/>\n'

    def text_atom(id_, layer, x, y, text, **attrs):
        a = " ".join(f'{k.replace("_", "-")}="{v}"' for k, v in attrs.items())
        return (f'  <text id="{id_}" x="{x}" y="{y}" {a} data-pptx-layer="{layer}" '
                f'data-pptx-editable="false">{text}</text>\n')

    def slot(id_, kind, bounds, x, y, size, fill, text, idx=None, weight=None, anchor=None):
        x0, y0, w, h = bounds
        idx_attr = f' data-pptx-idx="{idx}"' if idx is not None else ""
        extra = (f' font-weight="{weight}"' if weight else "") + (f' text-anchor="{anchor}"' if anchor else "")
        return (
            f'  <g id="{id_}-slot" data-pptx-placeholder="{kind}"{idx_attr} data-pptx-bounds="{x0} {y0} {w} {h}">\n'
            f'    <text id="{id_}-carrier" data-pptx-carrier="true" x="{x}" y="{y}" fill="{fill}" '
            f'font-size="{size}"{extra}>{text}</text>\n'
            "  </g>\n"
        )

    BRAND = ("maynooth_brand_master", "Maynooth Brand")
    CONTENT = ("maynooth_content_master", "Maynooth Content")
    ink, muted, accent, sec = t["ink"], t["muted"], t["accent"], t["secondary"]

    brand_master = (
        atom("rect", "brand-bg", "master", x=0, y=0, width=1280, height=720, fill=t["brand_bg"])
        + text_atom("brand-wordmark", "master", 72, 84, "MAYNOOTH UNIVERSITY",
                    fill=t["brand_title"], font_size=20, font_weight="bold", letter_spacing=3)
        + atom("rect", "brand-wordmark-rule", "master", x=72, y=100, width=48, height=3, fill=accent)
        + text_atom("brand-footer", "master", 72, 670,
                    "Maynooth International Engineering College · Fuzhou University",
                    fill=t["brand_sub"], font_size=16)
    )
    # A light header band gets a hairline under it instead of a heavy coloured block.
    band_is_light = t["band"].upper() in (t["content_bg"].upper(), "#FAF7F2", "#F7F1EC")
    content_master = (
        atom("rect", "content-bg", "master", x=0, y=0, width=1280, height=720, fill=t["content_bg"])
        + atom("rect", "content-header-band", "master", x=0, y=0, width=1280, height=104, fill=t["band"])
        + (atom("rect", "content-header-rule", "master", x=72, y=102, width=96, height=4, fill=t["band_rule"])
           if band_is_light else
           atom("rect", "content-header-rule", "master", x=0, y=104, width=1280, height=6, fill=t["band_rule"]))
        + atom("line", "content-footer-rule", "master", x1=72, y1=664, x2=1208, y2=664,
               stroke=t["rule"], stroke_width=1)
        + text_atom("content-footer-wordmark", "master", 640, 692, "MAYNOOTH UNIVERSITY",
                    fill=muted, font_size=13, font_weight="bold", letter_spacing=2, text_anchor="middle")
    )

    title = slot("content-title", "title", (72, 28, 1136, 60), 72, 72, 36, t["band_title"], "{{PAGE_TITLE}}", weight="bold")
    footer = slot("content-footer", "footer", (72, 674, 420, 28), 72, 692, 14, muted, "{{COURSE_FOOTER}}", idx=10)
    num = slot("content-num", "slide-number", (1088, 674, 120, 28), 1208, 692, 14, muted, "{{PAGE_NUM}}", idx=11, anchor="end")

    def content_page(layout, name, layout_atoms, slots):
        return root(*CONTENT, layout, name, content_master + layout_atoms + title + slots + footer + num)

    bt, bs = t["brand_title"], t["brand_sub"]
    return {
        "01_cover.svg": root(*BRAND, "cover", "Cover",
            brand_master
            + atom("rect", "cover-accent", "layout", x=72, y=292, width=120, height=8, fill=accent)
            + slot("cover-title", "title", (72, 316, 1136, 120), 72, 392, 60, bt, "{{TITLE}}", weight="bold")
            + slot("cover-subtitle", "subtitle", (72, 442, 1136, 44), 72, 474, 26, bs, "{{SUBTITLE}}", idx=1)
            + slot("cover-author", "body", (72, 540, 760, 34), 72, 564, 20, bt, "{{AUTHOR}}", idx=2)
            + slot("cover-date", "date", (72, 580, 420, 30), 72, 602, 18, bs, "{{DATE}}", idx=3)),
        "02_toc.svg": content_page("agenda", "Agenda",
            atom("rect", "agenda-rule", "layout", x=72, y=150, width=4, height=480, fill=sec),
            slot("agenda-items", "body", (100, 150, 1108, 480), 100, 194, 30, ink, "{{TOC_ITEM_1_TITLE}}", idx=1)),
        "03_chapter.svg": root(*BRAND, "section", "Section Header",
            brand_master
            + slot("section-num", "body", (72, 200, 400, 110), 72, 276, 80, accent, "{{CHAPTER_NUM}}", idx=1, weight="bold")
            + slot("section-title", "title", (72, 320, 1136, 90), 72, 384, 52, bt, "{{CHAPTER_TITLE}}", weight="bold")
            + slot("section-desc", "subtitle", (72, 420, 1136, 44), 72, 452, 24, bs, "{{CHAPTER_DESC}}", idx=2)),
        "04_content.svg": content_page("content", "Title and Content", "",
            slot("content-body", "object", (72, 140, 1136, 500), 72, 184, 28, ink, "{{CONTENT_AREA}}", idx=1)),
        "05_two_column.svg": content_page("two_column", "Two Column",
            atom("line", "two-col-divider", "layout", x1=640, y1=150, x2=640, y2=630, stroke=t["rule"], stroke_width=1),
            slot("two-col-left", "object", (72, 140, 540, 500), 72, 184, 28, ink, "{{LEFT_CONTENT}}", idx=1)
            + slot("two-col-right", "object", (668, 140, 540, 500), 668, 184, 28, ink, "{{RIGHT_CONTENT}}", idx=2)),
        "06_diagram.svg": content_page("diagram", "Diagram and Caption",
            atom("rect", "diagram-panel", "layout", x=72, y=140, width=760, height=500, rx=8, fill=t["panel"],
                 stroke=t["rule"], stroke_width=1)
            + atom("rect", "diagram-caption-rule", "layout", x=868, y=140, width=48, height=4, fill=sec),
            slot("diagram-area", "object", (72, 140, 760, 500), 452, 396, 22, muted, "{{DIAGRAM_AREA}}", idx=1, anchor="middle")
            + slot("diagram-caption", "body", (868, 164, 340, 476), 868, 198, 24, ink, "{{CAPTION}}", idx=2)),
        "07_exercise.svg": content_page("exercise", "Exercise",
            atom("rect", "exercise-tag", "layout", x=72, y=140, width=168, height=40, rx=4, fill=accent)
            + text_atom("exercise-tag-label", "layout", 156, 167, "EXERCISE", fill=t["tag_text"], font_size=18,
                        font_weight="bold", letter_spacing=2, text_anchor="middle")
            + atom("rect", "exercise-bar", "layout", x=72, y=204, width=6, height=436, fill=accent),
            slot("exercise-body", "object", (100, 204, 1108, 436), 100, 248, 28, ink, "{{EXERCISE_CONTENT}}", idx=1)),
        "08_summary.svg": content_page("summary", "Summary",
            text_atom("summary-label", "layout", 72, 166, "KEY TAKEAWAYS", fill=sec, font_size=18,
                      font_weight="bold", letter_spacing=2)
            + atom("rect", "summary-label-rule", "layout", x=72, y=178, width=48, height=3, fill=sec),
            slot("summary-body", "object", (72, 200, 1136, 440), 72, 244, 30, ink, "{{KEY_MESSAGE}}", idx=1)),
        "09_ending.svg": root(*BRAND, "closing", "Closing",
            brand_master
            + atom("rect", "closing-accent", "layout", x=72, y=292, width=120, height=8, fill=accent)
            + slot("closing-title", "title", (72, 316, 1136, 110), 72, 392, 60, bt, "{{THANK_YOU}}", weight="bold")
            + slot("closing-subtitle", "subtitle", (72, 432, 1136, 44), 72, 464, 24, bs, "{{ENDING_SUBTITLE}}", idx=1)
            + slot("closing-contact", "body", (72, 560, 760, 44), 72, 590, 20, bt, "{{CONTACT_INFO}}", idx=2)),
    }


LIGHT = dict(primary="#6F9BCC", deep="#24476F", ink="#1F2933", muted="#5B6B7F",
             tint="#EEF3F9", tint2="#DCE7F3", white="#FFFFFF")


def build_light(c):
    """No decorative rules or dark fields: hierarchy from type, one blue family, soft tint blocks."""
    def root(master, master_name, layout, layout_name, body):
        return (
            '<?xml version="1.0" encoding="UTF-8"?>\n'
            '<svg xmlns="http://www.w3.org/2000/svg" width="1280" height="720" viewBox="0 0 1280 720"\n'
            f'  data-pptx-master="{master}" data-pptx-master-name="{master_name}"\n'
            f'  data-pptx-layout="{layout}" data-pptx-layout-name="{layout_name}" font-family="{FONT}">\n'
            f"{body}</svg>\n"
        )

    def atom(tag, id_, layer, **attrs):
        a = " ".join(f'{k.replace("_", "-")}="{v}"' for k, v in attrs.items())
        return f'  <{tag} id="{id_}" {a} data-pptx-layer="{layer}" data-pptx-editable="false"/>\n'

    def text_atom(id_, layer, x, y, text, **attrs):
        a = " ".join(f'{k.replace("_", "-")}="{v}"' for k, v in attrs.items())
        return (f'  <text id="{id_}" x="{x}" y="{y}" {a} data-pptx-layer="{layer}" '
                f'data-pptx-editable="false">{text}</text>\n')

    def slot(id_, kind, bounds, x, y, size, fill, text, idx=None, weight=None, anchor=None):
        x0, y0, w, h = bounds
        idx_attr = f' data-pptx-idx="{idx}"' if idx is not None else ""
        extra = (f' font-weight="{weight}"' if weight else "") + (f' text-anchor="{anchor}"' if anchor else "")
        return (
            f'  <g id="{id_}-slot" data-pptx-placeholder="{kind}"{idx_attr} data-pptx-bounds="{x0} {y0} {w} {h}">\n'
            f'    <text id="{id_}-carrier" data-pptx-carrier="true" x="{x}" y="{y}" fill="{fill}" '
            f'font-size="{size}"{extra}>{text}</text>\n'
            "  </g>\n"
        )

    BRAND = ("maynooth_brand_master", "Maynooth Brand")
    CONTENT = ("maynooth_content_master", "Maynooth Content")
    deep, ink, muted, primary = c["deep"], c["ink"], c["muted"], c["primary"]

    brand_master = (
        atom("rect", "brand-bg", "master", x=0, y=0, width=1280, height=720, fill=c["tint"])
        + atom("image", "brand-logo", "master", x=72, y=48, width=228, height=96,
               href="data:image/png;base64," + base64.b64encode(LOGO.read_bytes()).decode())
        + text_atom("brand-footer", "master", 72, 670,
                    "Maynooth International Engineering College · Fuzhou University", fill=muted, font_size=16)
    )
    content_master = (
        atom("rect", "content-bg", "master", x=0, y=0, width=1280, height=720, fill=c["white"])
        + text_atom("content-footer-wordmark", "master", 640, 692, "MAYNOOTH UNIVERSITY",
                    fill=muted, font_size=12, font_weight="bold", letter_spacing=2, text_anchor="middle")
    )
    title = slot("content-title", "title", (72, 40, 1136, 64), 72, 88, 40, deep, "{{PAGE_TITLE}}", weight="bold")
    footer = slot("content-footer", "footer", (72, 674, 420, 28), 72, 692, 14, muted, "{{COURSE_FOOTER}}", idx=10)
    num = slot("content-num", "slide-number", (1088, 674, 120, 28), 1208, 692, 14, deep, "{{PAGE_NUM}}",
               idx=11, anchor="end", weight="bold")

    def content_page(layout, name, layout_atoms, slots):
        return root(*CONTENT, layout, name, content_master + layout_atoms + title + slots + footer + num)

    return {
        "01_cover.svg": root(*BRAND, "cover", "Cover",
            brand_master
            + slot("cover-title", "title", (72, 280, 1136, 140), 72, 372, 64, deep, "{{TITLE}}", weight="bold")
            + slot("cover-subtitle", "subtitle", (72, 426, 1136, 48), 72, 460, 28, deep, "{{SUBTITLE}}", idx=1)
            + slot("cover-author", "body", (72, 540, 760, 34), 72, 564, 20, ink, "{{AUTHOR}}", idx=2)
            + slot("cover-date", "date", (72, 580, 420, 30), 72, 602, 18, muted, "{{DATE}}", idx=3)),
        "02_toc.svg": content_page("agenda", "Agenda", "",
            slot("agenda-items", "body", (72, 140, 1136, 500), 72, 190, 30, ink, "{{TOC_ITEM_1_TITLE}}", idx=1)),
        "03_chapter.svg": root(*BRAND, "section", "Section Header",
            brand_master
            + slot("section-num", "body", (72, 190, 400, 120), 72, 274, 96, primary, "{{CHAPTER_NUM}}", idx=1, weight="bold")
            + slot("section-title", "title", (72, 320, 1136, 90), 72, 384, 52, deep, "{{CHAPTER_TITLE}}", weight="bold")
            + slot("section-desc", "subtitle", (72, 420, 1136, 44), 72, 452, 24, muted, "{{CHAPTER_DESC}}", idx=2)),
        "04_content.svg": content_page("content", "Title and Content", "",
            slot("content-body", "object", (72, 140, 1136, 500), 72, 184, 28, ink, "{{CONTENT_AREA}}", idx=1)),
        "05_two_column.svg": content_page("two_column", "Two Column", "",
            slot("two-col-left", "object", (72, 140, 548, 500), 72, 184, 28, ink, "{{LEFT_CONTENT}}", idx=1)
            + slot("two-col-right", "object", (660, 140, 548, 500), 660, 184, 28, ink, "{{RIGHT_CONTENT}}", idx=2)),
        "06_diagram.svg": content_page("diagram", "Diagram and Caption",
            atom("rect", "diagram-panel", "layout", x=72, y=140, width=760, height=500, rx=16, fill=c["tint"]),
            slot("diagram-area", "object", (72, 140, 760, 500), 452, 396, 22, muted, "{{DIAGRAM_AREA}}", idx=1, anchor="middle")
            + slot("diagram-caption", "body", (868, 140, 340, 500), 868, 176, 24, ink, "{{CAPTION}}", idx=2)),
        "07_exercise.svg": content_page("exercise", "Exercise",
            atom("rect", "exercise-panel", "layout", x=72, y=140, width=1136, height=500, rx=16, fill=c["tint"])
            + atom("rect", "exercise-tag", "layout", x=104, y=168, width=132, height=36, rx=18, fill=c["tint2"])
            + text_atom("exercise-tag-label", "layout", 170, 192, "Exercise", fill=deep, font_size=18,
                        font_weight="bold", text_anchor="middle"),
            slot("exercise-body", "object", (104, 224, 1072, 392), 104, 264, 28, ink, "{{EXERCISE_CONTENT}}", idx=1)),
        "08_summary.svg": content_page("summary", "Summary",
            atom("rect", "summary-panel", "layout", x=72, y=140, width=1136, height=500, rx=16, fill=c["tint"])
            + text_atom("summary-label", "layout", 104, 192, "Key takeaways", fill=deep, font_size=20,
                        font_weight="bold"),
            slot("summary-body", "object", (104, 216, 1072, 400), 104, 260, 30, ink, "{{KEY_MESSAGE}}", idx=1)),
        "09_ending.svg": root(*BRAND, "closing", "Closing",
            brand_master
            + slot("closing-title", "title", (72, 280, 1136, 120), 72, 372, 64, deep, "{{THANK_YOU}}", weight="bold")
            + slot("closing-subtitle", "subtitle", (72, 420, 1136, 44), 72, 452, 26, deep, "{{ENDING_SUBTITLE}}", idx=1)
            + slot("closing-contact", "body", (72, 560, 760, 44), 72, 590, 20, ink, "{{CONTACT_INFO}}", idx=2)),
    }


if __name__ == "__main__":
    theme_id = sys.argv[1] if len(sys.argv) > 1 else "navy"
    out = Path(sys.argv[2]) if len(sys.argv) > 2 else Path(__file__).parent / "templates"
    out.mkdir(parents=True, exist_ok=True)
    pages = build_light(LIGHT) if theme_id == "light" else build(THEMES[theme_id])
    for name, svg in pages.items():
        (out / name).write_text(svg, encoding="utf-8")
    print(f"{theme_id}: wrote {len(pages)} svgs to {out}")
