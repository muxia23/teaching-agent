"""In-memory render queue: one worker thread, bounded queue, results kept 30 minutes."""
from __future__ import annotations

import json
import queue
import shutil
import subprocess
import sys
import tempfile
import threading
import time
import uuid
from dataclasses import dataclass, field
from pathlib import Path

APP_ROOT = Path(__file__).resolve().parent.parent


class QueueFull(Exception):
    pass


@dataclass
class Job:
    id: str
    deck: dict
    status: str = "queued"  # queued | running | done | failed
    error: str | None = None
    result: dict | None = None
    finished_at: float | None = None
    created_at: float = field(default_factory=time.time)


class JobManager:
    def __init__(self, *, max_pending: int = 10, timeout_s: float = 180, ttl_s: float = 1800,
                 runner=None):
        self.max_pending = max_pending
        self.timeout_s = timeout_s
        self.ttl_s = ttl_s
        self._runner = runner or self._run_subprocess
        self._jobs: dict[str, Job] = {}
        self._queue: queue.Queue[str] = queue.Queue()
        self._lock = threading.Lock()
        self._worker = threading.Thread(target=self._loop, name="render-worker", daemon=True)
        self._worker.start()

    def submit(self, deck: dict) -> str:
        with self._lock:
            self._sweep()
            pending = sum(1 for j in self._jobs.values() if j.status in ("queued", "running"))
            if pending >= self.max_pending:
                raise QueueFull()
            job = Job(id=uuid.uuid4().hex, deck=deck)
            self._jobs[job.id] = job
        self._queue.put(job.id)
        return job.id

    def get(self, job_id: str) -> Job | None:
        with self._lock:
            self._sweep()
            return self._jobs.get(job_id)

    def take_result(self, job_id: str) -> dict | None:
        with self._lock:
            job = self._jobs.get(job_id)
            if job is None or job.status != "done":
                return None
            del self._jobs[job_id]
            return job.result

    def _sweep(self) -> None:
        now = time.time()
        expired = [k for k, j in self._jobs.items() if j.finished_at and now - j.finished_at > self.ttl_s]
        for k in expired:
            del self._jobs[k]

    def _loop(self) -> None:
        while True:
            job_id = self._queue.get()
            with self._lock:
                job = self._jobs.get(job_id)
                if job is None:
                    continue
                job.status = "running"
            try:
                result = self._runner(job.deck, self.timeout_s)
                status, error = "done", None
            except Exception as exc:  # job failure is data, not a crash
                result, status, error = None, "failed", str(exc)[-4000:]
            with self._lock:
                job.status, job.error, job.result = status, error, result
                job.deck = {}
                job.finished_at = time.time()

    @staticmethod
    def _run_subprocess(deck: dict, timeout_s: float) -> dict:
        workdir = Path(tempfile.mkdtemp(prefix="pm-render-"))
        try:
            (workdir / "deck.json").write_text(json.dumps(deck), encoding="utf-8")
            try:
                proc = subprocess.run([sys.executable, "-m", "app.build_worker", str(workdir)],
                                      cwd=APP_ROOT, capture_output=True, text=True, timeout=timeout_s)
            except subprocess.TimeoutExpired:
                raise RuntimeError(f"render timed out after {timeout_s:g}s") from None
            if proc.returncode != 0:
                tail = "\n".join((proc.stderr or proc.stdout or "").splitlines()[-50:])
                raise RuntimeError(tail or f"render exited with {proc.returncode}")
            pages = [{"index": i, "svg": p.read_text(encoding="utf-8")}
                     for i, p in enumerate(sorted((workdir / "svg").glob("*.svg")), 1)]
            warnings_file = workdir / "warnings.json"
            warnings = json.loads(warnings_file.read_text()) if warnings_file.is_file() else []
            return {"pptx": (workdir / "deck.pptx").read_bytes(), "pages": pages, "warnings": warnings}
        finally:
            shutil.rmtree(workdir, ignore_errors=True)
