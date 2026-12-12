import base64
import io
import threading
import time

import pytest
from fastapi.testclient import TestClient
from pptx import Presentation

from app.jobs import JobManager
from app.main import create_app
from tests.sample_deck import DECK, SLIDES

AUTH = {"Authorization": "Bearer secret"}
MAYNOOTH_LAYOUTS = {"Cover", "Agenda", "Section Header", "Title and Content", "Two Column",
                    "Diagram and Caption", "Exercise", "Summary", "Closing"}


@pytest.fixture(scope="module")
def client():
    return TestClient(create_app(token="secret"))


def test_token_required_at_startup(monkeypatch):
    monkeypatch.delenv("PPTMASTER_TOKEN", raising=False)
    with pytest.raises(RuntimeError):
        create_app()


def test_requests_without_token_are_rejected(client):
    assert client.get("/v1/health").status_code == 401
    assert client.get("/v1/health", headers={"Authorization": "Bearer nope"}).status_code == 401
    body = client.get("/v1/health", headers=AUTH).json()
    assert body["ok"] and "maynooth-light" in body["templates"]


def test_check_passes_sample_slides(client):
    for slide in (SLIDES[0], SLIDES[3], SLIDES[5]):
        body = client.post("/v1/check", json={"slide": slide}, headers=AUTH).json()
        assert body["passed"], body["issues"]
        assert body["svg"].startswith("<?xml")


def test_check_reports_overflow(client):
    slide = {"layout": "content", "title": "Too much",
             "slots": {"body": {"blocks": [{"type": "bullets", "items": ["a fairly long sentence about trees " * 3] * 9}]}}}
    body = client.post("/v1/check", json={"slide": slide}, headers=AUTH).json()
    assert body["passed"] is False
    assert any(i["slot"] == "body" and i["severity"] == "error" for i in body["issues"])


def test_unknown_template_is_400(client):
    assert client.post("/v1/check", json={"template": "x", "slide": SLIDES[0]}, headers=AUTH).status_code == 400


def test_render_end_to_end(client):
    job = client.post("/v1/render", json=DECK, headers=AUTH).json()["jobId"]
    deadline = time.time() + 120
    status = {}
    while time.time() < deadline:
        status = client.get(f"/v1/render/{job}", headers=AUTH).json()
        if status["status"] in ("done", "failed"):
            break
        time.sleep(0.5)
    assert status["status"] == "done", status
    body = client.get(f"/v1/render/{job}/result", headers=AUTH).json()
    assert len(body["pages"]) == len(SLIDES)
    pres = Presentation(io.BytesIO(base64.b64decode(body["pptx"])))
    assert len(pres.slides) == len(SLIDES)
    assert {s.slide_layout.name for s in pres.slides} <= MAYNOOTH_LAYOUTS
    body_slide = pres.slides[3]
    texts = [sh.text_frame.text for sh in body_slide.placeholders if sh.has_text_frame]
    assert any("Colour the new node red" in t for t in texts)
    assert body_slide.has_notes_slide and "board" in body_slide.notes_slide.notes_text_frame.text
    # body text starts at the top of its slot, on slides and on layouts teachers add slides from
    anchors = set()
    for part in list(pres.slides) + list(pres.slide_layouts):
        for ph in part.placeholders:
            if ph.placeholder_format.type.name in ("BODY", "OBJECT"):
                anchors.add(ph.text_frame._txBody.bodyPr.get("anchor"))
    assert anchors == {"t"}
    # results are handed out once
    assert client.get(f"/v1/render/{job}/result", headers=AUTH).status_code == 404


def test_queue_full_returns_429():
    gate = threading.Event()

    def blocked(deck, timeout):
        gate.wait(5)
        return {"pptx": b"", "pages": [], "warnings": []}

    app = create_app(token="secret", jobs=JobManager(max_pending=1, runner=blocked))
    c = TestClient(app)
    assert c.post("/v1/render", json=DECK, headers=AUTH).status_code == 200
    assert c.post("/v1/render", json=DECK, headers=AUTH).status_code == 429
    gate.set()


def test_failed_render_reports_error():
    def boom(deck, timeout):
        raise RuntimeError("converter exploded")

    c = TestClient(create_app(token="secret", jobs=JobManager(runner=boom)))
    job = c.post("/v1/render", json=DECK, headers=AUTH).json()["jobId"]
    for _ in range(50):
        status = c.get(f"/v1/render/{job}", headers=AUTH).json()
        if status["status"] == "failed":
            break
        time.sleep(0.05)
    assert status == {"status": "failed", "error": "converter exploded"}
