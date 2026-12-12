#!/usr/bin/env bash
set -euo pipefail

BASE_URL="${BASE_URL:-http://127.0.0.1:8080/api/v1}"
USERNAME="${DEMO_USERNAME:-teacher01}"
PASSWORD="${DEMO_PASSWORD:-123456}"

if ! command -v curl >/dev/null 2>&1; then
  echo "[demo-smoke] curl is required" >&2
  exit 1
fi

if ! command -v python3 >/dev/null 2>&1; then
  echo "[demo-smoke] python3 is required for JSON parsing" >&2
  exit 1
fi

json_get() {
  local payload="$1"
  local path="$2"
  python3 - "$payload" "$path" <<'PY'
import json
import sys

body = json.loads(sys.argv[1])
value = body
for part in sys.argv[2].split("."):
    value = value[part]
print(value)
PY
}

echo "[demo-smoke] health"
curl -fsS "${BASE_URL}/health" >/tmp/teaching-agent-demo-health.json

echo "[demo-smoke] system capabilities"
curl -fsS "${BASE_URL}/system/capabilities" >/tmp/teaching-agent-demo-capabilities.json

echo "[demo-smoke] login as ${USERNAME}"
LOGIN_RESPONSE="$(curl -fsS -X POST "${BASE_URL}/sessions" \
  -H 'Content-Type: application/json' \
  -d "{\"username\":\"${USERNAME}\",\"password\":\"${PASSWORD}\"}")"
ACCESS_TOKEN="$(json_get "${LOGIN_RESPONSE}" "data.accessToken")"

echo "[demo-smoke] current user"
curl -fsS "${BASE_URL}/users/me" \
  -H "Authorization: Bearer ${ACCESS_TOKEN}" >/tmp/teaching-agent-demo-user.json

PROJECT_PAYLOAD="$(cat <<JSON
{"name":"Demo Smoke Project","subject":"语文","description":"demo smoke check"}
JSON
)"

echo "[demo-smoke] create project"
PROJECT_RESPONSE="$(curl -fsS -X POST "${BASE_URL}/projects" \
  -H 'Content-Type: application/json' \
  -H "Authorization: Bearer ${ACCESS_TOKEN}" \
  -d "${PROJECT_PAYLOAD}")"
PROJECT_ID="$(json_get "${PROJECT_RESPONSE}" "data.id")"

echo "[demo-smoke] ok projectId=${PROJECT_ID}"
echo "[demo-smoke] samples:"
echo "  docs/demo-samples/fragment-demo.pdf"
echo "  docs/demo-samples/lesson-plan.html"
echo "  docs/demo-samples/courseware.md"
