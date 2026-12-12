#!/bin/sh
# usage: sh config/run-deck-e2e.sh "<topic>"  — real AI + real pptmaster deck e2e (secrets read from config/)
cd "$(dirname "$0")/../backend" || exit 1
set -a; . ../config/ai-secrets.env; set +a
export APP_PROVIDERS_AI=openai-compatible APP_AI_BASE_URL="$AI_BASE_URL" APP_AI_API_KEY="$AI_API_KEY" APP_AI_MODEL="$AI_MODEL"
export PPTMASTER_E2E_BASE_URL=http://localhost:8097 PPTMASTER_E2E_TOKEN="$(cat ../config/pptmaster-secrets.token)"
export DECK_E2E_TOPIC="$1" JAVA_HOME=/opt/homebrew/opt/openjdk@17 PATH=/opt/homebrew/opt/openjdk@17/bin:$PATH
sh ./mvnw -o -q test -Dtest=DeckCoursewareGenerationIntegrationTest -Dsurefire.failIfNoSpecifiedTests=false
