import copy
from xml.etree import ElementTree as ET

from app.compose import compose_slide
from app.diagram import DiagramError, sanitize
from app.textfit import measure, wrap
from tests.sample_deck import SLIDES


def test_wrap_respects_width():
    lines = wrap("word " * 60, 28, 1136)
    assert len(lines) > 1
    assert all(measure(line, 28) <= 1136 for line in lines)


def test_sample_deck_has_no_errors_and_is_valid_xml():
    for slide in SLIDES:
        result = compose_slide(slide, footer="CS353FZ", page_number=slide["index"])
        assert result.errors == [], (slide["layout"], result.errors)
        ET.fromstring(result.svg)
        assert "{{" not in result.svg


def test_overflow_is_an_error():
    slide = {"layout": "content", "title": "Too much",
             "slots": {"body": {"blocks": [{"type": "bullets", "items": ["a fairly long sentence about trees " * 3] * 9}]}}}
    result = compose_slide(slide)
    assert any(i["slot"] == "body" and "overflows" in i["message"] for i in result.errors)


def test_long_title_overflows():
    result = compose_slide({"layout": "content", "title": "A very long title " * 8, "slots": {"body": "x"}})
    assert any(i["slot"] == "title" for i in result.errors)


def test_unknown_layout_and_missing_required():
    assert compose_slide({"layout": "nope"}).errors[0]["slot"] == "layout"
    assert any(i["slot"] == "body" for i in compose_slide({"layout": "content", "title": "T"}).errors)


def test_xml_special_characters_are_escaped():
    result = compose_slide({"layout": "content", "title": "A & B < C", "slots": {"body": 'say "hi" & <go>'}})
    root = ET.fromstring(result.svg)
    assert "A & B < C" in "".join(root.itertext())


def test_diagram_is_sanitized():
    markup, warnings = sanitize('<script>alert(1)</script><image href="http://x/y.png"/>'
                                '<rect x="1" y="1" width="9" height="9" style="fill:red" class="k" fill="red" onclick="x()"/>')
    assert "script" not in markup and "image" not in markup and "style" not in markup and "onclick" not in markup
    assert 'fill="#24476F"' in markup
    assert warnings


def test_empty_diagram_is_an_error():
    try:
        sanitize("<script/>")
    except DiagramError:
        pass
    else:
        raise AssertionError("expected DiagramError")
    slide = copy.deepcopy(SLIDES[5])
    slide["slots"]["diagram"] = {"blocks": []}
    assert any(i["slot"] == "diagram" for i in compose_slide(slide).errors)


def test_cjk_text_wraps_within_slot_and_passes_checker():
    from app.checker import check_pages
    text = "红黑树是一种自平衡二叉查找树，插入和删除后通过重新着色和旋转保持平衡，保证最坏情况下的查找时间为对数级别。"
    slide = {"layout": "two_column", "title": "Mixed 中文 Title",
             "slots": {"left": {"blocks": [{"type": "bullets", "items": [text, "English mixed with 中文内容 in one line here"]}]},
                       "right": text}}
    result = compose_slide(slide)
    assert result.errors == [], result.errors
    issues = check_pages({"p": result.svg})["p"]
    assert not [i for i in issues if i["severity"] == "error"], issues


def test_code_indentation_uses_non_breaking_spaces():
    # The PPTX converter drops leading ASCII spaces; NBSP survives as editable text.
    slide = {"layout": "content", "title": "Code",
             "slots": {"body": {"blocks": [{"type": "code", "text": "if x:\n    y()"}]}}}
    composed = compose_slide(slide)
    assert ">\u00a0\u00a0\u00a0\u00a0y()</tspan>" in composed.svg
    assert ">if x:</tspan>" in composed.svg


def test_overlapping_diagram_labels_are_errors():
    from app.diagram import text_overlaps
    clash = ('<text x="290" y="330" font-size="22" text-anchor="middle">array of buckets</text>'
             '<text x="180" y="345" font-size="24" text-anchor="middle">Separate chaining</text>')
    assert text_overlaps(clash) == ["'array of buckets' overlaps 'Separate chaining'"]
    apart = ('<text x="290" y="300" font-size="22" text-anchor="middle">array of buckets</text>'
             '<g transform="translate(0,40)"><text x="180" y="345" font-size="24">Separate chaining</text></g>'
             '<text x="100" y="98" font-size="20"><tspan x="100">line one</tspan>'
             '<tspan x="100" dy="26">line two</tspan></text>')
    assert text_overlaps(apart) == []


def test_compose_rejects_diagram_with_overlapping_labels():
    slide = {"layout": "diagram", "title": "Buckets", "slots": {
        "diagram": {"blocks": [{"type": "svg", "svg":
            '<rect x="10" y="10" width="100" height="40" fill="#DCE7F3"/>'
            '<text x="290" y="330" font-size="22" text-anchor="middle">array of buckets</text>'
            '<text x="180" y="345" font-size="24" text-anchor="middle">Separate chaining</text>'}]},
        "caption": "Keys map to buckets."}}
    errors = compose_slide(slide).errors
    assert any(e["slot"] == "diagram" and "overlaps" in e["message"] for e in errors)



def _tspan_sizes(svg: str) -> set[float]:
    """Font sizes set on text lines; a line without one uses the slot's size (28 for body text)."""
    import re
    return {float(v) for v in re.findall(r'<tspan[^>]*font-size="([\d.]+)"', svg)}


def _bullets(*items):
    return {"blocks": [{"type": "bullets", "items": list(items)}]}


def test_short_body_grows_to_fill_the_slot():
    result = compose_slide({"layout": "content", "title": "Short", "slots": {"body": _bullets("One", "Two", "Three", "Four")}})
    assert result.errors == []
    assert _tspan_sizes(result.svg) == {36}


def test_full_body_keeps_its_size():
    long_item = "a fairly long sentence about how search trees keep their shape " * 2
    result = compose_slide({"layout": "content", "title": "Full", "slots": {"body": _bullets(*[long_item] * 5)}})
    assert result.errors == []
    assert _tspan_sizes(result.svg) == set()


def test_code_lines_keep_their_size():
    body = {"blocks": [{"type": "bullets", "items": ["One"]}, {"type": "code", "code": "int x = 1;"}]}
    result = compose_slide({"layout": "content", "title": "Code", "slots": {"body": body}})
    assert 20 in _tspan_sizes(result.svg)


def test_two_columns_share_one_size():
    import re
    wide = "a longer point that wraps over a few lines in a narrow column"
    result = compose_slide({"layout": "two_column", "title": "Compare",
                            "slots": {"left": _bullets("A", "B"), "right": _bullets(*[wide] * 4)}})
    assert result.errors == []
    left = re.search(r'id="two-col-left-carrier".*?</text>', result.svg, re.S).group(0)
    right = re.search(r'id="two-col-right-carrier".*?</text>', result.svg, re.S).group(0)
    assert _tspan_sizes(left) == _tspan_sizes(right)
