#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
RUNTIME_DIR="${ROOT_DIR}/.local-runtime"
PID_DIR="${RUNTIME_DIR}/pids"

stop_pid() {
  local pid_file="$1"
  local service_name="$2"

  if [ ! -f "${pid_file}" ]; then
    return 0
  fi

  local pid
  pid="$(cat "${pid_file}")"
  if [ -n "${pid}" ] && kill -0 "${pid}" >/dev/null 2>&1; then
    echo "[stop-demo] stopping ${service_name} (${pid})"
    kill "${pid}" >/dev/null 2>&1 || true
  fi
  rm -f "${pid_file}"
}

stop_pid "${PID_DIR}/frontend.pid" "frontend"
stop_pid "${PID_DIR}/backend.pid" "backend"

echo "[stop-demo] done"
