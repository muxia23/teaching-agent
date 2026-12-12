#!/usr/bin/env bash
set -euo pipefail
cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.."
if [[ -f .env ]]; then set -a; source .env; set +a; fi
export CUDA_VISIBLE_DEVICES="${V2_TRAIN_GPU_IDS:-0,1,2,3,4,5}" HF_HUB_OFFLINE=1 TRANSFORMERS_OFFLINE=1 TOKENIZERS_PARALLELISM=false
export OMP_NUM_THREADS=4 MKL_NUM_THREADS=4 PYTORCH_CUDA_ALLOC_CONF=expandable_segments:True
EDUWAVE_TRAIN_PYTHON="${EDUWAVE_TRAIN_PYTHON:-python3}"
IFS=, read -ra EDUWAVE_GPU_LIST <<< "$CUDA_VISIBLE_DEVICES"
EDUWAVE_NPROC=${#EDUWAVE_GPU_LIST[@]}
for stage in sft_base sft_product rm; do
  "$EDUWAVE_TRAIN_PYTHON" -m torch.distributed.run --standalone --nnodes=1 --nproc_per_node="$EDUWAVE_NPROC" scripts/train.py --config "configs/full_scale_${stage}.json"
done
