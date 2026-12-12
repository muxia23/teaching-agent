#!/usr/bin/env bash
set -euo pipefail
V2_PROJECT="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
cd "$V2_PROJECT"
if [[ -f .env ]]; then set -a; source .env; set +a; fi
export CUDA_VISIBLE_DEVICES="${V2_LIVE_GPU_IDS:-0,1,2,3}" HF_HUB_OFFLINE=1 TRANSFORMERS_OFFLINE=1 TOKENIZERS_PARALLELISM=false
export OMP_NUM_THREADS=8 MKL_NUM_THREADS=8 PYTORCH_CUDA_ALLOC_CONF=expandable_segments:True
export V2_INFERENCE_BACKEND="${V2_INFERENCE_BACKEND:-vllm}"
export V2_REWARD_DEVICE="${V2_REWARD_DEVICE:-cuda:1}"
V2_PYTHON="${V2_PYTHON:-python3}"
exec "$V2_PYTHON" scripts/serve_teaching_ai.py "$@"
