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

mysql_exec() {
  docker compose -f "${COMPOSE_FILE}" exec -T "${MYSQL_SERVICE}" \
    mysql --default-character-set=utf8mb4 \
    --user="${MYSQL_USER}" --password="${MYSQL_PASSWORD}" \
    "${MYSQL_DATABASE}" "$@"
}

mysqldump_table() {
  local table="$1"
  local where_clause="$2"

  docker compose -f "${COMPOSE_FILE}" exec -T "${MYSQL_SERVICE}" \
    mysqldump --default-character-set=utf8mb4 \
    --user="${MYSQL_USER}" --password="${MYSQL_PASSWORD}" \
    --no-create-info --skip-triggers --replace --single-transaction \
    "${MYSQL_DATABASE}" "${table}" --where="${where_clause}"
}

mkdir -p "$(dirname "${SEED_FILE}")"

mysql_exec <<SQL
UPDATE projects p
SET
  material_count = (SELECT COUNT(*) FROM materials m WHERE m.project_id = p.id AND m.deleted = 0),
  parsed_material_count = (SELECT COUNT(*) FROM materials m WHERE m.project_id = p.id AND m.deleted = 0 AND m.parse_status = 'SUCCEEDED'),
  fragment_count = (SELECT COUNT(*) FROM fragments f WHERE f.project_id = p.id),
  parse_job_count = (SELECT COUNT(*) FROM parse_jobs pj WHERE pj.project_id = p.id),
  generation_job_count = (SELECT COUNT(*) FROM generation_jobs gj WHERE gj.project_id = p.id),
  artifact_count = (SELECT COUNT(*) FROM artifacts a WHERE a.project_id = p.id),
  interactive_resource_count = (SELECT COUNT(*) FROM interactive_resources ir WHERE ir.project_id = p.id AND ir.deleted = 0),
  updated_at = p.updated_at
WHERE p.id = '${PROJECT_ID}';
SQL

TMP_FILE="$(mktemp)"
trap 'rm -f "${TMP_FILE}"' EXIT

{
  echo "-- Demo seed for Teaching Agent project ${PROJECT_ID}"
  echo "-- Exported from the current database. Re-import after Flyway migrations finish."
  echo "SET NAMES utf8mb4;"
  echo "SET FOREIGN_KEY_CHECKS=0;"
  echo
} > "${TMP_FILE}"

mysqldump_table "projects" "id='${PROJECT_ID}'" >> "${TMP_FILE}"
echo >> "${TMP_FILE}"
mysqldump_table "materials" "project_id='${PROJECT_ID}'" >> "${TMP_FILE}"
echo >> "${TMP_FILE}"
mysqldump_table "material_upload_records" "project_id='${PROJECT_ID}'" >> "${TMP_FILE}"
echo >> "${TMP_FILE}"
mysqldump_table "parse_jobs" "project_id='${PROJECT_ID}'" >> "${TMP_FILE}"
echo >> "${TMP_FILE}"
mysqldump_table "fragments" "project_id='${PROJECT_ID}'" >> "${TMP_FILE}"
echo >> "${TMP_FILE}"
mysqldump_table "generation_jobs" "project_id='${PROJECT_ID}'" >> "${TMP_FILE}"
echo >> "${TMP_FILE}"
mysqldump_table "generation_sources" "project_id='${PROJECT_ID}'" >> "${TMP_FILE}"
echo >> "${TMP_FILE}"
mysqldump_table "generation_job_fragments" "generation_job_id IN (SELECT id FROM generation_jobs WHERE project_id='${PROJECT_ID}')" >> "${TMP_FILE}"
echo >> "${TMP_FILE}"
mysqldump_table "artifacts" "project_id='${PROJECT_ID}'" >> "${TMP_FILE}"
echo >> "${TMP_FILE}"
mysqldump_table "interactive_resources" "project_id='${PROJECT_ID}'" >> "${TMP_FILE}"
echo >> "${TMP_FILE}"
mysqldump_table "interactive_resource_files" "project_id='${PROJECT_ID}'" >> "${TMP_FILE}"
echo >> "${TMP_FILE}"
mysqldump_table "transcription_sessions" "project_id='${PROJECT_ID}'" >> "${TMP_FILE}"
echo >> "${TMP_FILE}"
mysqldump_table "transcript_segments" "session_id IN (SELECT id FROM transcription_sessions WHERE project_id='${PROJECT_ID}')" >> "${TMP_FILE}"
echo >> "${TMP_FILE}"

{
  echo "SET FOREIGN_KEY_CHECKS=1;"
} >> "${TMP_FILE}"

mv "${TMP_FILE}" "${SEED_FILE}"
chmod 0644 "${SEED_FILE}"
trap - EXIT

echo "Exported demo seed: ${SEED_FILE}"
