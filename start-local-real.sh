#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
BACKEND_DIR="${ROOT_DIR}/backend"
FRONTEND_DIR="${ROOT_DIR}/eduweave-web-frontend-main"
RUNTIME_DIR="${ROOT_DIR}/.local-runtime"
LOG_DIR="${RUNTIME_DIR}/logs"
PID_DIR="${RUNTIME_DIR}/pids"

BACKEND_PID_FILE="${PID_DIR}/backend.pid"
FRONTEND_PID_FILE="${PID_DIR}/frontend.pid"
BACKEND_LOG_FILE="${LOG_DIR}/backend.log"
FRONTEND_LOG_FILE="${LOG_DIR}/frontend.log"

BACKEND_URL="http://127.0.0.1:8080/api/v1/health"
FRONTEND_URL="http://127.0.0.1:5173"

mkdir -p "${LOG_DIR}" "${PID_DIR}"

require_command() {
  local command_name="$1"
  if ! command -v "${command_name}" >/dev/null 2>&1; then
    echo "[start-local-real] missing command: ${command_name}" >&2
    exit 1
  fi
}

wait_for_http() {
  local url="$1"
  local name="$2"
  local attempts="${3:-120}"
  local sleep_seconds="${4:-2}"

  for ((i = 1; i <= attempts; i++)); do
    if curl -fsS "${url}" >/dev/null 2>&1; then
      echo "[start-local-real] ${name} is ready"
      return 0
    fi
    sleep "${sleep_seconds}"
  done

  echo "[start-local-real] ${name} failed to become ready: ${url}" >&2
  return 1
}

stop_pid_if_running() {
  local pid_file="$1"

  if [ ! -f "${pid_file}" ]; then
    return 0
  fi

  local pid
  pid="$(cat "${pid_file}")"
  if [ -n "${pid}" ] && kill -0 "${pid}" >/dev/null 2>&1; then
    kill "${pid}" >/dev/null 2>&1 || true
  fi
  rm -f "${pid_file}"
}

ensure_brew_service_started() {
  local service_name="$1"

  if ! brew services list | awk 'NR>1 {print $1}' | grep -qx "${service_name}"; then
    echo "[start-local-real] missing brew service: ${service_name}" >&2
    echo "[start-local-real] install it first, for example: brew install ${service_name}" >&2
    exit 1
  fi

  local status
  status="$(brew services list | awk -v name="${service_name}" '$1 == name {print $2}')"
  if [ "${status}" != "started" ]; then
    echo "[start-local-real] starting brew service ${service_name}"
    brew services start "${service_name}" >/dev/null
  fi
}

ensure_brew_service_started_if_present() {
  local service_name="$1"

  if ! brew services list | awk 'NR>1 {print $1}' | grep -qx "${service_name}"; then
    echo "[start-local-real] optional brew service not installed: ${service_name}, skipping"
    return 0
  fi

  local status
  status="$(brew services list | awk -v name="${service_name}" '$1 == name {print $2}')"
  if [ "${status}" != "started" ]; then
    echo "[start-local-real] starting optional brew service ${service_name}"
    brew services start "${service_name}" >/dev/null
  fi
}

init_mysql_database() {
  echo "[start-local-real] ensuring mysql schema and user"
  mysql -uroot <<'SQL'
CREATE DATABASE IF NOT EXISTS `teachingagent` CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE USER IF NOT EXISTS 'teachingagent'@'localhost' IDENTIFIED BY 'teachingagent123';
ALTER USER 'teachingagent'@'localhost' IDENTIFIED BY 'teachingagent123';
CREATE USER IF NOT EXISTS 'teachingagent'@'127.0.0.1' IDENTIFIED BY 'teachingagent123';
ALTER USER 'teachingagent'@'127.0.0.1' IDENTIFIED BY 'teachingagent123';
GRANT ALL PRIVILEGES ON `teachingagent`.* TO 'teachingagent'@'localhost';
GRANT ALL PRIVILEGES ON `teachingagent`.* TO 'teachingagent'@'127.0.0.1';
FLUSH PRIVILEGES;
SQL
}

detect_frontend_pm() {
  if command -v pnpm >/dev/null 2>&1; then
    echo "pnpm"
    return 0
  fi

  if npm exec --yes pnpm@10.32.1 --version >/dev/null 2>&1; then
    echo "npm exec --yes pnpm@10.32.1"
    return 0
  fi

  echo "[start-local-real] pnpm is not available" >&2
  exit 1
}

start_local_dependencies() {
  ensure_brew_service_started mysql
  ensure_brew_service_started_if_present redis
  init_mysql_database
}

warn_optional_real_dependencies() {
  if ! curl -fsS "${ELASTICSEARCH_ENDPOINT:-http://127.0.0.1:9200}" >/dev/null 2>&1; then
    echo "[start-local-real] warning: Elasticsearch is not reachable at ${ELASTICSEARCH_ENDPOINT:-http://127.0.0.1:9200}"
    echo "[start-local-real] warning: search provider will report degraded until Elasticsearch is started"
  fi
  if [ ! -f "${ROOT_DIR}/config/application-secrets.yml" ] \
      && [ ! -f "${BACKEND_DIR}/application-secrets.yml" ] \
      && [ ! -f "${BACKEND_DIR}/config/application-secrets.yml" ]; then
    echo "[start-local-real] warning: no application-secrets.yml found"
    echo "[start-local-real] warning: configure app.oss.*, app.ai.*, app.asr.* before exercising real remote flows"
  fi
}

start_backend() {
  stop_pid_if_running "${BACKEND_PID_FILE}"

  if curl -fsS "${BACKEND_URL}" >/dev/null 2>&1; then
    echo "[start-local-real] backend already running"
    return 0
  fi

  local spring_profiles_active="${SPRING_PROFILES_ACTIVE:-local,local-real}"
  # PPT conversion runs on the SG server (pptmaster-service, reached over the EasyTier mesh).
  # Override with PPTMASTER_BASE_URL=http://localhost:8097 to use a local container.
  local pptmaster_base_url="${PPTMASTER_BASE_URL:-http://localhost:8097}"
  local pptmaster_token="${PPTMASTER_TOKEN:-}"
  if [[ -z "${pptmaster_token}" && -f "${ROOT_DIR}/config/pptmaster-secrets.token" ]]; then
    pptmaster_token="$(cat "${ROOT_DIR}/config/pptmaster-secrets.token")"
  fi
  local spring_config_additional_location="${SPRING_CONFIG_ADDITIONAL_LOCATION:-optional:file:${ROOT_DIR}/config/}"

  echo "[start-local-real] starting backend app"
  (
    cd "${BACKEND_DIR}"
    # Moodle publishing: MOODLE_BASE_URL / MOODLE_PUBLIC_URL / MOODLE_TOKEN (gitignored).
    if [[ -f "${ROOT_DIR}/config/moodle-secrets.env" ]]; then
      set -a
      . "${ROOT_DIR}/config/moodle-secrets.env"
      set +a
    fi
    nohup env \
      SPRING_PROFILES_ACTIVE="${spring_profiles_active}" \
      SPRING_CONFIG_ADDITIONAL_LOCATION="${spring_config_additional_location}" \
      PPTMASTER_BASE_URL="${pptmaster_base_url}" \
      PPTMASTER_TOKEN="${pptmaster_token}" \
      AUTH_DEMO_USER_ENABLED="${AUTH_DEMO_USER_ENABLED:-true}" \
      ./mvnw spring-boot:run -q >"${BACKEND_LOG_FILE}" 2>&1 &
    echo $! >"${BACKEND_PID_FILE}"
  )

  wait_for_http "${BACKEND_URL}" "backend"
}

start_frontend() {
  stop_pid_if_running "${FRONTEND_PID_FILE}"

  if curl -fsS "${FRONTEND_URL}" >/dev/null 2>&1; then
    echo "[start-local-real] frontend already running"
    return 0
  fi

  local frontend_pm
  frontend_pm="$(detect_frontend_pm)"

  if [ ! -d "${FRONTEND_DIR}/node_modules" ] || [ ! -d "${FRONTEND_DIR}/node_modules/.bin" ]; then
    echo "[start-local-real] installing frontend dependencies"
    (
      cd "${FRONTEND_DIR}"
      eval "${frontend_pm} install"
    )
  fi

  echo "[start-local-real] starting frontend app"
  (
    cd "${FRONTEND_DIR}"
    nohup /bin/zsh -lc "VITE_ENABLE_DEMO_MODE=false VITE_API_BASE_URL=/api/v1 VITE_API_PROXY_TARGET=http://127.0.0.1:8080 ${frontend_pm} dev -- --host 127.0.0.1 --port 5173" >"${FRONTEND_LOG_FILE}" 2>&1 &
    echo $! >"${FRONTEND_PID_FILE}"
  )

  wait_for_http "${FRONTEND_URL}" "frontend" 90 2
}

require_command curl
require_command brew
require_command mysql
require_command npm
require_command nohup

start_local_dependencies
warn_optional_real_dependencies
start_backend
start_frontend

cat <<EOF
[start-local-real] ready
  backend health:       http://127.0.0.1:8080/api/v1/health
  backend swagger:      http://127.0.0.1:8080/api/v1/swagger-ui.html
  backend diagnostics:  http://127.0.0.1:8080/api/v1/system/capabilities
  frontend:             http://127.0.0.1:5173
  login:                teacher01 / 123456
  backend log:          ${BACKEND_LOG_FILE}
  frontend log:         ${FRONTEND_LOG_FILE}
EOF
