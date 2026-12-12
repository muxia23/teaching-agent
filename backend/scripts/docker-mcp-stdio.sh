#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
BACKEND_DIR="$(cd "${SCRIPT_DIR}/.." && pwd)"
REPO_ROOT="$(cd "${BACKEND_DIR}/.." && pwd)"
COMPOSE_DIR="${MCP_COMPOSE_DIR:-${REPO_ROOT}}"
if [[ ! -f "${COMPOSE_DIR}/docker-compose.yml" ]]; then
  COMPOSE_DIR="${BACKEND_DIR}"
fi
SERVICE_NAME="${MCP_COMPOSE_SERVICE:-}"
LOG_LEVEL="${MCP_LOG_LEVEL:-WARN}"

if [[ -n "${MCP_ENV_FILE:-}" ]]; then
  ENV_FILE="${MCP_ENV_FILE}"
elif [[ -f "${COMPOSE_DIR}/.env" ]]; then
  ENV_FILE="${COMPOSE_DIR}/.env"
elif [[ -f "${COMPOSE_DIR}/.env.deploy" ]]; then
  ENV_FILE="${COMPOSE_DIR}/.env.deploy"
else
  ENV_FILE="${COMPOSE_DIR}/.env"
fi

load_mcp_env_file() {
  local env_file="$1"
  local line key value

  while IFS= read -r line || [[ -n "${line}" ]]; do
    line="${line%$'\r'}"
    line="${line#"${line%%[![:space:]]*}"}"
    line="${line%"${line##*[![:space:]]}"}"
    [[ -z "${line}" || "${line}" == \#* || "${line}" != *=* ]] && continue

    key="${line%%=*}"
    value="${line#*=}"
    key="${key%"${key##*[![:space:]]}"}"
    value="${value#"${value%%[![:space:]]*}"}"

    case "${key}" in
      MCP_*|PPT_MCP_*|GAME_MCP_*|ANIMATION_MCP_*)
        if [[ -z "${!key+x}" ]]; then
          if [[ "${value}" == \"*\" && "${value}" == *\" ]]; then
            value="${value:1:${#value}-2}"
          elif [[ "${value}" == \'*\' && "${value}" == *\' ]]; then
            value="${value:1:${#value}-2}"
          fi
          export "${key}=${value}"
        fi
        ;;
    esac
  done < "${env_file}"
}

if [[ "${MCP_AUTO_SOURCE_ENV:-true}" == "true" && -f "${ENV_FILE}" ]]; then
  load_mcp_env_file "${ENV_FILE}"
fi

if ! command -v docker >/dev/null 2>&1; then
  echo "[docker-mcp-stdio] docker is required" >&2
  exit 1
fi

cd "${COMPOSE_DIR}"

if [[ -z "${SERVICE_NAME}" ]]; then
  if docker compose config --services | grep -qx "backend"; then
    SERVICE_NAME="backend"
  else
    SERVICE_NAME="app"
  fi
fi

if ! docker compose ps --status running --services | grep -qx "${SERVICE_NAME}"; then
  echo "[docker-mcp-stdio] docker compose service '${SERVICE_NAME}' is not running" >&2
  echo "[docker-mcp-stdio] start the backend first: docker compose up -d ${SERVICE_NAME}" >&2
  exit 1
fi

DOCKER_ARGS=(
  compose
  exec
  -T
  -e "PPT_MCP_BACKEND_BASE_URL=${PPT_MCP_BACKEND_BASE_URL:-http://127.0.0.1:8080/api/v1}"
  -e "PPT_MCP_CONNECT_TIMEOUT=${PPT_MCP_CONNECT_TIMEOUT:-5s}"
  -e "PPT_MCP_READ_TIMEOUT=${PPT_MCP_READ_TIMEOUT:-30s}"
  -e "PPT_MCP_MAX_SOURCE_BYTES=${PPT_MCP_MAX_SOURCE_BYTES:-20971520}"
  -e "PPT_MCP_ARTIFACT_PAGE_SIZE=${PPT_MCP_ARTIFACT_PAGE_SIZE:-100}"
  -e "PPT_MCP_BEARER_ENABLED=${PPT_MCP_BEARER_ENABLED:-false}"
  -e "GAME_MCP_MAX_SPEC_BYTES=${GAME_MCP_MAX_SPEC_BYTES:-1048576}"
  -e "ANIMATION_MCP_MAX_SPEC_BYTES=${ANIMATION_MCP_MAX_SPEC_BYTES:-524288}"
)

if [[ -n "${PPT_MCP_BEARER_TOKEN:-}" ]]; then
  DOCKER_ARGS+=(-e "PPT_MCP_BEARER_TOKEN=${PPT_MCP_BEARER_TOKEN}")
fi

DOCKER_ARGS+=(
  "${SERVICE_NAME}"
  java
  -Dloader.main=com.teachingagent.mcp.ppt.PptGenerationMcpServerApplication
  -cp
  /app/app.jar
  org.springframework.boot.loader.launch.PropertiesLauncher
  "--logging.level.root=${LOG_LEVEL}"
)

if [[ $# -gt 0 ]]; then
  DOCKER_ARGS+=("$@")
fi

exec docker "${DOCKER_ARGS[@]}"
