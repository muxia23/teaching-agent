#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
if [[ -f .env ]]; then
  set -a
  source .env
  set +a
fi
EDUWAVE_REPORT_PYTHON="${EDUWAVE_REPORT_PYTHON:-python3}"
EDUWAVE_SFT_ADAPTER="${EDUWAVE_SFT_ADAPTER:-outputs/full_scale/training/sft_product/adapter}"
EDUWAVE_RM_ADAPTER="${EDUWAVE_RM_ADAPTER:-outputs/full_scale/training/rm/adapter}"
EDUWAVE_REPORT_OUTPUT="${EDUWAVE_REPORT_OUTPUT:-outputs/report_evaluation}"
EDUWAVE_REPORT_DRY=()
if [[ "${1:-}" == --dry-run ]]; then
  EDUWAVE_REPORT_DRY=(--dry-run)
elif [[ $# -gt 0 ]]; then
  echo 'Usage: bash scripts/run_report_suite.sh [--dry-run]' >&2
  exit 2
fi
"$EDUWAVE_REPORT_PYTHON" scripts/check_report_data.py
for EDUWAVE_REPORT_TASK in locate patch memory reward candidates; do
  EDUWAVE_REPORT_ARM=adapted
  if [[ "$EDUWAVE_REPORT_TASK" == candidates ]]; then EDUWAVE_REPORT_ARM=base; fi
  "$EDUWAVE_REPORT_PYTHON" scripts/run_report_eval.py --task "$EDUWAVE_REPORT_TASK" \
    --adapter "$EDUWAVE_SFT_ADAPTER" --reward-adapter "$EDUWAVE_RM_ADAPTER" \
    --arm "$EDUWAVE_REPORT_ARM" --output "$EDUWAVE_REPORT_OUTPUT/$EDUWAVE_REPORT_TASK.predictions.jsonl" \
    "${EDUWAVE_REPORT_DRY[@]}"
  if [[ ${#EDUWAVE_REPORT_DRY[@]} == 0 ]]; then
    "$EDUWAVE_REPORT_PYTHON" scripts/score_report_eval.py --task "$EDUWAVE_REPORT_TASK" \
      --predictions "$EDUWAVE_REPORT_OUTPUT/$EDUWAVE_REPORT_TASK.predictions.jsonl" \
      --output "$EDUWAVE_REPORT_OUTPUT/$EDUWAVE_REPORT_TASK.metrics.json"
  fi
done
if [[ ${#EDUWAVE_REPORT_DRY[@]} == 0 ]]; then
  "$EDUWAVE_REPORT_PYTHON" scripts/run_report_eval.py --task locate --arm base \
    --output "$EDUWAVE_REPORT_OUTPUT/locate.base.predictions.jsonl"
  "$EDUWAVE_REPORT_PYTHON" scripts/score_report_eval.py --task locate \
    --predictions "$EDUWAVE_REPORT_OUTPUT/locate.base.predictions.jsonl" \
    --output "$EDUWAVE_REPORT_OUTPUT/locate.base.metrics.json"
  for EDUWAVE_RETRIEVAL_METHOD in ordinary chapter; do
    "$EDUWAVE_REPORT_PYTHON" scripts/run_report_retrieval.py --method "$EDUWAVE_RETRIEVAL_METHOD" \
      --output "$EDUWAVE_REPORT_OUTPUT/retrieval.$EDUWAVE_RETRIEVAL_METHOD.predictions.jsonl"
    "$EDUWAVE_REPORT_PYTHON" scripts/score_report_eval.py --task retrieval \
      --predictions "$EDUWAVE_REPORT_OUTPUT/retrieval.$EDUWAVE_RETRIEVAL_METHOD.predictions.jsonl" \
      --output "$EDUWAVE_REPORT_OUTPUT/retrieval.$EDUWAVE_RETRIEVAL_METHOD.metrics.json"
  done
fi
