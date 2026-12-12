# EduWave AI

A Python implementation of course evidence retrieval, structured slide generation, local edits, conditional reward scoring, and teacher preference memory, together with the matching two-stage QLoRA, RM training, and evaluation scripts.

## Modules

| Capability | Main files |
| --- | --- |
| Generation and candidate selection | `scripts/teaching_ai.py`, `scripts/full_inference_engine.py`, `scripts/vllm_inference_engine.py` |
| RAG | `scripts/retrieve.py`: course/chapter/version filtering, MMR, evidence binding, and context budget |
| Precise edits | `scripts/common.py`, `scripts/teaching_runtime.py`: stable IDs, Patch, versions, locking, and field validation |
| Reward Model | `scripts/reward_selection.py`, `scripts/infer_reward.py` |
| Teacher preferences | `scripts/memory_runtime.py`, `scripts/preference_action_contract.py`, `scripts/teaching_runtime.py` |
| Training | `scripts/train.py`, `scripts/run_training.sh`, `configs/full_scale_*.json` |
| Evaluation | `scripts/score_demo.py`, `scripts/score_memory.py`, `scripts/verify_full_scale_results.py` |
| Slide contracts | `contracts/product_schemas.json`, including `SlideSpec.v1`, `Patch.v1`, `PreferenceAction.v1` |
| Standalone demo | `run_v2.sh`, `scripts/serve_teaching_ai.py`, `scripts/render_deck.py` |

The current entry point is a standalone AI program: Qwen3-32B generates content, the same model with two-stage QLoRA handles structured operations, Qwen3-4B scores candidates, and Qwen3-Embedding-0.6B encodes retrieval queries.

## Runtime Assets

Code, contracts, and the compressed data package are stored in Git. `datasets/final_report/` expands into the training data, tokenizer, and retrieval assets; model backbones and adapters use local directories whose paths are configured in `.env`.

| Directory | Content | Source |
| --- | --- | --- |
| `models/Qwen3-32B/` | Generation model checkpoint | Original model directory on the GPU server |
| `models/Qwen3-4B/` | Reward model backbone checkpoint | Original model directory on the GPU server |
| `models/Qwen3-Embedding-0.6B/` | Embedding model checkpoint | Original model directory on the GPU server |
| `configs/tokenizer/` | Project tokenizer | Runtime assets of the delivery package |
| `rag/`, `curation/`, `eval/` | Indexes, knowledge cards, queries, and chapter mappings | Runtime assets of the delivery package |
| `outputs/final/training/{sft,rm}/adapter/` | Existing SFT and RM adapters | Runtime assets of the delivery package |
| `data/full_scale/` | SFT and RM training sets and held-out sets | Training assets of the in-repo compressed data package |
| `benchmark/`, `validation/`, `outputs/full_scale/` | Evaluation inputs and saved results | Evaluation assets of the delivery package |

From `ai-service/`, import the required assets from the team's existing `EduWave_Complete_Delivery.zip`:

```bash
python3 scripts/import_assets.py --archive /path/to/EduWave_Complete_Delivery.zip --group runtime
```

For training, add `--group training`; to re-check existing evaluations, add `--group evaluation`. Use `--dry-run` to view the file list and `--overwrite` to update existing assets. Use `--group all` when all three groups are needed. The original model checkpoints are referenced through `.env`, pointing to server directories.

## Starting the Standalone Demo

In a Linux CUDA environment, create a separate Python 3.11 environment for inference and install the pinned dependencies:

```bash
cd ai-service
python3.11 -m venv .venv-infer
source .venv-infer/bin/activate
python -m pip install -r requirements-inference.txt
cp .env.example .env
```

Edit the model paths and GPU IDs in `.env`, then run:

```bash
bash run_v2.sh --teacher teacher_demo --course algorithms_programming --port 7862
```

Open `http://127.0.0.1:7862` locally to go through generation, editing a selected element, proposing a preference, confirming it, and reusing it across lessons. A remote GPU server can forward this port over SSH. `--course database_foundations` switches to the database course.

The vLLM entry point supports 2-GPU or 4-GPU tensor parallelism, configured with `V2_LIVE_GPU_IDS`. `V2_INFERENCE_BACKEND=hf` uses the existing four-GPU BF16 layout. `V2_REWARD_DEVICE=cpu` places the RM on the CPU.

Runtime state is stored in `outputs/live_web_session/`, in per-teacher and per-course directories. The standalone demo provides `/metadata`, `/command`, and `/artifact`, and uses `SlideSpec.v1` to represent slides.

## Training and Evaluation

The complete training data and extended evaluation inputs behind the Final Report are in `datasets/final_report/`, stored as gzip JSONL. Data sizes, how to expand them, and the run commands are in [datasets/README.md](datasets/README.md). The package contains 17,887 SFT samples, 9,168 conditional preference pairs, 60 memory trajectories (360 steps), 1,512 preference test pairs, and 200 candidate-generation requests.

```bash
python scripts/check_report_data.py --materialize all
bash scripts/run_report_suite.sh --dry-run
```

Install `requirements-train.txt` separately for the training environment, expand the in-repo training data, and configure the local model paths:

```bash
python -m pip install -r requirements-train.txt
python scripts/check_report_data.py --materialize training
bash scripts/run_training.sh
```

The launcher runs foundation SFT, product SFT (including replay of the base tasks), and the conditional RM in order. `V2_TRAIN_GPU_IDS` determines the number of training processes; the config files keep the existing learning rate, epochs, sequence length, and adapter parameters. Training outputs are in `outputs/full_scale/training/`.

Example of running a single stage:

```bash
python scripts/train.py --config configs/full_scale_sft_base.json
```

Newly trained adapters are located in `sft_product/adapter/` and `rm/adapter/`; for deployment, map them to the `outputs/final/training/` paths in the table above.

After importing the evaluation assets, re-check the saved predictions in an environment with `requirements-benchmark.txt` installed:

```bash
python scripts/evaluate_submission.py
python scripts/component_validation.py
python scripts/verify_full_scale_results.py
```

`run_full_scale_evaluation.py` keeps the original multi-GPU grouped evaluation flow and requires the corresponding GPU resources and completed training outputs at runtime. `prepare_full_scale_data.py` is the data rebuild script from the production stage; its inputs are the original `sft/` and `rm/` directories and `configs/final_sft.json` and `configs/final_rm.json`. Day-to-day training uses `data/full_scale/` from the delivery package directly.

## Integration with the Team Project

This directory provides a standalone AI implementation. The team backend currently represents per-slide content with `layout + slots + blocks`, while the AI prototype uses `SlideSpec.elements`. The adaptation points for later integration are as follows:

| Flow | Integration point in the team project | What is integrated |
| --- | --- | --- |
| Generation | `/slide-content` of `RemoteAiGenerationProvider` | Slide outline, previous slides, evidence, and preference inputs; map the content selected after candidate scoring to `AiSlideContentResponse` |
| Retrieval | `CourseLibrarySearch` | Use the index and chapter scope of uploaded materials to return evidence and source IDs |
| Editing | `DeckRevisionService` | Map slides/content blocks to stable IDs, validate the Patch, then write back the selected fields |
| Preferences | `PreferenceJudge`, `PreferenceService` | The AI proposes preferences; the backend handles teacher confirmation, course scope, and persistence |
| Export | `pptmaster-service` | Use the team's existing SVG-to-PPTX rendering flow |

The prototype's `TeachingAI.generate()` uses the knowledge cards and three-slide blueprint from the delivery package. When integrating with the team's pages, map this input to the real lesson outline and per-slide requests. `render_deck.py` is used for PPTX export in the standalone demo.

## Local Checks

Slide contracts, state boundaries of local edits, preference priority, and asset import can be checked without loading a model:

```bash
python -m pip install -r requirements-check.txt
python -m unittest discover -s tests -v
python -m compileall -q scripts
```

`examples/` provides readable slide, Patch, and preference records.
