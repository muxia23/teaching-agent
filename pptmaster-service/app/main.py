"""HTTP API for the ppt-master courseware service. See the design spec §3.2.

Run with `uvicorn --factory app.main:create_app`; startup fails without PPTMASTER_TOKEN.
"""
from __future__ import annotations

import base64
import hmac
import os

from fastapi import Depends, FastAPI, HTTPException, Request
from fastapi.responses import JSONResponse
from pydantic import BaseModel, Field

from . import checker
from .compose import compose_slide
from .jobs import JobManager, QueueFull
from .layouts import available_templates, load_template
from .vendor import VERSION

MAX_BODY = 20 * 1024 * 1024
SERVICE_VERSION = f"0.1.0+ppt-master.{VERSION}"


class CheckRequest(BaseModel):
    template: str = "maynooth-light"
    slide: dict


class RenderRequest(BaseModel):
    template: str = "maynooth-light"
    title: str = ""
    footer: str | None = None
    slides: list[dict] = Field(min_length=1, max_length=80)


def _template_name(value: str) -> str:
    name = (value or "maynooth-light").split("@", 1)[0]
    if name not in available_templates():
        raise HTTPException(400, f"unknown template {name!r}")
    return name


def create_app(token: str | None = None, jobs: JobManager | None = None) -> FastAPI:
    token = token if token is not None else os.environ.get("PPTMASTER_TOKEN", "")
    if not token:
        raise RuntimeError("PPTMASTER_TOKEN is required")
    jobs = jobs or JobManager(
        max_pending=int(os.environ.get("PPTMASTER_QUEUE_LIMIT", "10")),
        timeout_s=float(os.environ.get("PPTMASTER_RENDER_TIMEOUT", "180")),
    )
    app = FastAPI(title="pptmaster-service", version=SERVICE_VERSION, docs_url=None, redoc_url=None)

    @app.middleware("http")
    async def limit_body(request: Request, call_next):
        length = request.headers.get("content-length")
        if length and length.isdigit() and int(length) > MAX_BODY:
            return JSONResponse({"detail": "request body too large"}, status_code=413)
        return await call_next(request)

    def auth(request: Request) -> None:
        header = request.headers.get("authorization", "")
        supplied = header[7:] if header.lower().startswith("bearer ") else ""
        if not hmac.compare_digest(supplied.encode(), token.encode()):
            raise HTTPException(401, "invalid token")

    @app.get("/v1/health", dependencies=[Depends(auth)])
    def health():
        return {"ok": True, "version": SERVICE_VERSION, "templates": available_templates()}

    @app.post("/v1/check", dependencies=[Depends(auth)])
    def check(body: CheckRequest):
        template = _template_name(body.template)
        load_template(template)
        composed = compose_slide(body.slide, template=template, page_number=body.slide.get("index") or 1)
        issues = list(composed.issues)
        if composed.svg and not composed.errors:
            issues += checker.check_pages({"page": composed.svg}).get("page", [])
        passed = not any(i["severity"] == "error" for i in issues)
        return {"passed": passed, "issues": issues, "svg": composed.svg}

    @app.post("/v1/render", dependencies=[Depends(auth)])
    def render(body: RenderRequest):
        template = _template_name(body.template)
        deck = {"template": template, "title": body.title, "footer": body.footer or body.title,
                "slides": body.slides}
        try:
            job_id = jobs.submit(deck)
        except QueueFull:
            raise HTTPException(429, "render queue is full") from None
        return {"jobId": job_id}

    @app.get("/v1/render/{job_id}", dependencies=[Depends(auth)])
    def status(job_id: str):
        job = jobs.get(job_id)
        if job is None:
            raise HTTPException(404, "unknown job")
        return {"status": job.status, "error": job.error}

    @app.get("/v1/render/{job_id}/result", dependencies=[Depends(auth)])
    def result(job_id: str):
        data = jobs.take_result(job_id)
        if data is None:
            raise HTTPException(404, "no finished result for this job")
        return {"pptx": base64.b64encode(data["pptx"]).decode(), "pages": data["pages"],
                "warnings": data["warnings"]}

    return app
