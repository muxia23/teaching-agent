# EduWave Final Data and Evaluation Scripts

`final_report/` is the data package matching the sample sizes in the Final Report. JSONL files and index assets are stored as deterministic gzip files, and `manifest.json` records counts, sources, target paths, and SHA-256 hashes. Cloning the repository is enough to get the data; the old delivery ZIP is not needed.

## Data sizes

| Data | Train | Dev | Test | Total |
| --- | ---: | ---: | ---: | ---: |
| Unique SFT samples | 11,590 | 3,300 | 2,997 | 17,887 |
| Conditional preference pairs | 5,976 | 1,680 | 1,512 | 9,168 |

The foundation stage trains on 8,860 samples; the product stage trains on 5,460, which include replay of the foundation tasks. Stage samples overlap on purpose and are not counted again in the unique-sample total.

| Evaluation input | Count | Data file |
| --- | ---: | --- |
| Evidence retrieval | 200 queries | `retrieval/queries.jsonl.gz` |
| Element location | 136 requests | `locate/{inputs,gold}.jsonl.gz` |
| Authorized edits | 68 cases | `patch/{inputs,gold}.jsonl.gz` |
| Preference ranking | 1,512 pairs | `reward/{inputs,gold}.jsonl.gz` |
| Slide / activity preference pairs | 408 / 1,104 | `source_family` in `reward/gold.jsonl.gz` |
| Preference reversals | 756 groups | `comparison_group` |
| Continuous memory | 60 trajectories / 360 steps | `memory/{episodes,gold}.jsonl.gz` |
| Candidate selection | 200 requests | `candidates/requests.jsonl.gz` |
| Integrated walkthrough | 9 operations | `walkthrough/scenarios.jsonl.gz` |

The memory set keeps the original 34 test trajectories and adds 26 interaction scenarios built from test knowledge points, 30 each for algorithms and databases, 6 steps each. The added scenarios cover course reuse, isolation across courses, temporary overrides, recovery after an override ends, confirmed updates, and completed follow-ups. New teacher IDs, instructions, topics, and state transitions are all written into separate inputs and reference labels. Test knowledge points are kept apart from training and dev knowledge points.

The 200 candidate requests are counted as "teaching task + preference condition": 100 held-out teaching tasks are each paired with two conditions, explanation order and presentation form, giving 200 distinct requests. Each request produces 3 candidates at run time, and the three selection strategies share the same candidates. The package provides the requests; the candidate content is produced by the generation model.

The 68 edits are the authorized, unlocked subset of a separate Patch test set; location is tested on a different set of 136 inputs.

## Checking and expanding

From `ai-service/`:

```bash
python -m pip install -r requirements-check.txt
python scripts/check_report_data.py
```

The check covers compressed-file hashes, actual counts, deduplication of unique samples, knowledge-point splits, input/label ID alignment, execution of the reference Patches, candidate consistency within reversal groups, memory state transitions, and uniqueness of candidate requests.

Expand the training data and tokenizer:

```bash
python scripts/check_report_data.py --materialize training
```

Expand the retrieval index and knowledge cards:

```bash
python scripts/check_report_data.py --materialize retrieval
```

`--materialize all` expands every runtime asset. It stops if a target file has different content; add `--overwrite` when you really want to replace it. Model backbones and trained adapters are loaded from configured paths.

## Training

After expanding the training assets and installing the training dependencies, use the existing two-stage SFT and RM configs:

```bash
python scripts/train.py --config configs/full_scale_sft_base.json
python scripts/train.py --config configs/full_scale_sft_product.json
python scripts/train.py --config configs/full_scale_rm.json
```

Distributed training uses `scripts/run_training.sh`. Backbone paths are set by `V2_BASE_MODEL` and `V2_REWARD_MODEL`. Each SFT stage trains for 1 epoch, with learning rates `5e-5` and `2e-5`; the RM trains for 1 epoch with learning rate `5e-5`.

## Running the evaluation

Install `requirements-inference.txt`, set the local model paths, and point to the SFT and RM adapters:

```bash
export V2_BASE_MODEL=/models/Qwen3-32B
export V2_REWARD_MODEL=/models/Qwen3-4B
export EDUWAVE_SFT_ADAPTER=outputs/full_scale/training/sft_product/adapter
export EDUWAVE_RM_ADAPTER=outputs/full_scale/training/rm/adapter
```

First check how many jobs each task will dispatch; this does not load any model:

```bash
bash scripts/run_report_suite.sh --dry-run
```

Run the full evaluation:

```bash
bash scripts/run_report_suite.sh
```

The script runs, in order: location, editing, continuous memory, preference-pair scoring, candidate generation and selection, a base-model location baseline, and two retrieval configurations. Generation uses the original Qwen3-32B, structured operations use the SFT adapter, and preference-pair and candidate scoring use the Qwen3-4B RM adapter. Every metric is computed from the current model output. Run files are written to the git-ignored `outputs/report_evaluation/`; existing predictions are not overwritten.

Running a single task:

```bash
python scripts/run_report_eval.py --task memory \
  --adapter "$EDUWAVE_SFT_ADAPTER" \
  --output outputs/report_evaluation/memory.predictions.jsonl

python scripts/score_report_eval.py --task memory \
  --predictions outputs/report_evaluation/memory.predictions.jsonl \
  --output outputs/report_evaluation/memory.metrics.json
```

`--shards N --shard-index I` splits a task by ID order; memory is split by whole trajectories. When scoring, `--predictions` accepts several shard files, and duplicate IDs are an error. `--limit` is for small debugging runs; official scoring keeps the full denominator. With limited GPU memory, generation tasks can add `--load-in-4bit`.

## Metric definitions

- Retrieval: the share of the 200 queries for which all reference evidence chunks are returned within a 3,500-token budget; context length is also reported.
- Location: status, target, and candidate set match the reference; when clarification is needed, a question must also be given.
- Editing: applying a valid Patch yields the full reference SlideSpec state, including the correct version number and the unchanged parts. It is independent of location accuracy.
- Preference ranking: each candidate is scored independently; a correct order scores 1, a tie 0.5, a missing or invalid score 0. Slides and activities are reported separately, and a reversal group requires both conditions to be correct.
- Memory: each later request continues from the state the model actually returned, and inputs never read the reference labels; step and whole-trajectory success rates are reported separately.
- Candidate selection: candidates are first checked for structure, IDs, source citations, and visibility of teacher answers; then first-candidate, fixed-seed random, and RM selection are compared on the shared valid candidates. A request with no valid candidate scores 0. request-fit uses a separate rule-based check.

The 14 complete PPT decks, 344 slides, and latency figures in the report come from generation jobs in the web system and are a separate product run evaluation.

## Rebuilding the data package

Maintainers can rebuild from the original delivery ZIP into a new directory:

```bash
python scripts/build_report_data.py \
  --archive /path/to/EduWave_Complete_Delivery.zip \
  --output /path/to/new_package
python scripts/check_report_data.py --package /path/to/new_package
```

The builder reads only training data, knowledge materials, test inputs, and reference labels. Fixed seeds, anonymized candidate order, and deterministic compression mean the same source materials produce the same files.
