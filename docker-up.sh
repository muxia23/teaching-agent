#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

wait_for_http() {
  local url="$1"
  local name="$2"
  local attempts="${3:-120}"
  local sleep_seconds="${4:-2}"

  for ((i = 1; i <= attempts; i++)); do
    if curl -fsS "${url}" >/dev/null 2>&1; then
      echo "[docker-up] ${name} is ready"
      return 0
    fi
    sleep "${sleep_seconds}"
  done

  echo "[docker-up] ${name} failed to become ready: ${url}" >&2
  return 1
}

mkdir -p "${ROOT_DIR}/config"

if [ ! -f "${ROOT_DIR}/.env" ] && [ -f "${ROOT_DIR}/.env.example" ]; then
  cp "${ROOT_DIR}/.env.example" "${ROOT_DIR}/.env"
fi

cd "${ROOT_DIR}"
docker compose up -d --build

wait_for_http "http://127.0.0.1:8080/api/v1/health" "backend"
wait_for_http "http://127.0.0.1" "frontend" 60 2

cat <<EOF
[docker-up] ready
  frontend: http://127.0.0.1
  backend:  http://127.0.0.1:8080/api/v1
  swagger:  http://127.0.0.1:8080/api/v1/swagger-ui.html
  config:   ${ROOT_DIR}/config/application-secrets.yml
EOF

if [ ! -f "${ROOT_DIR}/config/application-secrets.yml" ]; then
  cat <<EOF
[docker-up] note
  deploy profile disables the demo user. For a server login, create:
  cp ${ROOT_DIR}/backend/application-secrets.example.yml ${ROOT_DIR}/config/application-secrets.yml
  then edit app.auth.bootstrap-user.* before exposing the service.
EOF
fi
