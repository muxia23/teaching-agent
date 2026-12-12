#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT_DIR="$(cd "${SCRIPT_DIR}/.." && pwd)"

export SPRING_PROFILES_ACTIVE="${SPRING_PROFILES_ACTIVE:-local,local-real}"
export OBJECT_STORAGE_PROVIDER="${OBJECT_STORAGE_PROVIDER:-oss}"
export SEARCH_PROVIDER="${SEARCH_PROVIDER:-elasticsearch}"
export PARSE_ENGINE_PROVIDER="${PARSE_ENGINE_PROVIDER:-router}"
export PDF_EXTRACTOR_PROVIDER="${PDF_EXTRACTOR_PROVIDER:-pdfbox}"
export GENERATION_ENGINE_PROVIDER="${GENERATION_ENGINE_PROVIDER:-stub}"
export AI_PROVIDER="${AI_PROVIDER:-openai-compatible}"
export COURSEWARE_RENDERER_PROVIDER="${COURSEWARE_RENDERER_PROVIDER:-pptmaster}"
export PPTMASTER_BASE_URL="${PPTMASTER_BASE_URL:-http://localhost:8097}"
export SESSION_STORE="${SESSION_STORE:-redis}"
export ASR_PROVIDER="${ASR_PROVIDER:-funasr}"
export ASR_REALTIME_PROVIDER="${ASR_REALTIME_PROVIDER:-dashscope}"
export AUTH_DEMO_USER_ENABLED="${AUTH_DEMO_USER_ENABLED:-true}"

cat <<EOF
[local-real] Starting Teaching Agent backend
[local-real] SPRING_PROFILES_ACTIVE=${SPRING_PROFILES_ACTIVE}
[local-real] Providers:
  object-storage=${OBJECT_STORAGE_PROVIDER}
  search=${SEARCH_PROVIDER}
  parse-engine=${PARSE_ENGINE_PROVIDER}
  pdf-extractor=${PDF_EXTRACTOR_PROVIDER}
  generation-engine=${GENERATION_ENGINE_PROVIDER}
  ai=${AI_PROVIDER}
  courseware-renderer=${COURSEWARE_RENDERER_PROVIDER}
  pptmaster=${PPTMASTER_BASE_URL}
  asr=${ASR_PROVIDER}
  asr-realtime=${ASR_REALTIME_PROVIDER}
  session-store=${SESSION_STORE}
[local-real] Expected secrets:
  app.oss.*
  app.ai.*
  app.pptmaster.token (or PPTMASTER_TOKEN)
  app.asr.*
EOF

cd "${ROOT_DIR}"
exec ./mvnw spring-boot:run "$@"
