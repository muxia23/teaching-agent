#!/usr/bin/env bash
set -euo pipefail

BASE_URL="${BASE_URL:-http://127.0.0.1:8080/api/v1}"
USERNAME="${SMOKE_USERNAME:-admin}"
PASSWORD="${SMOKE_PASSWORD:-StrongPassword123!}"

if ! command -v curl >/dev/null 2>&1; then
  echo "[docker-smoke] curl is required" >&2
  exit 1
fi

if ! command -v python3 >/dev/null 2>&1; then
  echo "[docker-smoke] python3 is required for JSON parsing" >&2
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
    if not part:
        continue
    value = value[part]
print(value)
PY
}

check_endpoint() {
  local name="$1"
  local url="$2"
  echo "[docker-smoke] ${name}"
  curl -fsS "${url}" >/tmp/"$(echo "${name}" | tr ' /' '__')".json
}

check_endpoint "health" "${BASE_URL}/health"
check_endpoint "system capabilities" "${BASE_URL}/system/capabilities"
check_endpoint "object storage diagnostics" "${BASE_URL}/system/diagnostics/object-storage"
check_endpoint "ppt diagnostics" "${BASE_URL}/system/diagnostics/ppt"
check_endpoint "media diagnostics" "${BASE_URL}/system/diagnostics/media"
check_endpoint "ai diagnostics" "${BASE_URL}/system/diagnostics/ai"

echo "[docker-smoke] login as ${USERNAME}"
LOGIN_RESPONSE="$(curl -fsS -X POST "${BASE_URL}/sessions" \
  -H 'Content-Type: application/json' \
  -d "{\"username\":\"${USERNAME}\",\"password\":\"${PASSWORD}\"}")"
ACCESS_TOKEN="$(json_get "${LOGIN_RESPONSE}" "data.accessToken")"

echo "[docker-smoke] current user"
curl -fsS "${BASE_URL}/users/me" \
  -H "Authorization: Bearer ${ACCESS_TOKEN}" >/tmp/teaching-agent-docker-smoke-user.json

echo "[docker-smoke] bootstrap login ok"
echo "[docker-smoke] advanced checks:"
echo "  1. OSS 上传/下载：上传资料后调用 /materials/{id}/access-link"
echo "  2. PPTX 导出：创建 COURSEWARE generation-job，上传 docs/demo-samples/courseware.md"
echo "  3. 音频转写：上传 scripts/realtime-asr-test/known-good-zh.wav 并调用 /transcription-jobs/from-audio"
echo "  4. AI remote：确保 /system/diagnostics/ai 为 READY 或 CONFIGURED 后再验请求链路"
