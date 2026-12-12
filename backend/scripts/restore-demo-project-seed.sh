#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
BACKEND_DIR="$(cd "${SCRIPT_DIR}/.." && pwd)"
WORKSPACE_DIR="$(cd "${BACKEND_DIR}/.." && pwd)"

DEFAULT_COMPOSE_FILE="${WORKSPACE_DIR}/docker-compose.yml"
if [[ ! -f "${DEFAULT_COMPOSE_FILE}" ]]; then
  DEFAULT_COMPOSE_FILE="${BACKEND_DIR}/docker-compose.yml"
fi

load_env_file() {
  local file="$1"
  if [[ -f "${file}" ]]; then
    set -a
    # shellcheck disable=SC1090
    source "${file}"
    set +a
  fi
}

load_env_file "${WORKSPACE_DIR}/.env"
load_env_file "${BACKEND_DIR}/.env"

COMPOSE_FILE="${COMPOSE_FILE:-${DEFAULT_COMPOSE_FILE}}"
MYSQL_SERVICE="${MYSQL_SERVICE:-mysql}"
MYSQL_DATABASE="${DB_NAME:-teachingagent}"
MYSQL_USER="${MYSQL_ROOT_USER:-root}"
MYSQL_PASSWORD="${MYSQL_ROOT_PASSWORD:-root}"
PROJECT_ID="${PROJECT_ID:-proj_fa71a90137ba}"
SEED_FILE="${SEED_FILE:-${BACKEND_DIR}/deploy/demo-seed/red-black-tree-project.sql}"

if [[ ! -f "${SEED_FILE}" ]]; then
  echo "Seed file not found: ${SEED_FILE}" >&2
  exit 1
fi

docker compose -f "${COMPOSE_FILE}" exec -T "${MYSQL_SERVICE}" \
  mysql --default-character-set=utf8mb4 \
  --user="${MYSQL_USER}" --password="${MYSQL_PASSWORD}" \
  "${MYSQL_DATABASE}" < "${SEED_FILE}"

echo "Restored demo project ${PROJECT_ID} from ${SEED_FILE}"
