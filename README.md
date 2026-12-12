# Teaching Agent

Teaching Agent helps a lecturer prepare a semester of lecture slides. The teacher imports a syllabus, gets a 16-week outline, and generates an editable PowerPoint deck for each week from the course's own materials. Slides can be revised one at a time, the app remembers the teacher's lasting preferences, and finished decks are published to Moodle.

## Repository layout

- `backend/`: Spring Boot backend (JDK 17, Maven). Accounts, semester courses, material parsing and search, slide generation, preferences, Moodle publishing.
- `eduweave-web-frontend-main/`: Vite + React web client for the teacher workspace.
- `pptmaster-service/`: Python FastAPI service that lays out slides from SVG and converts them into editable PPTX files.
- `ai-service/`: Standalone model training, evaluation and serving module (Qwen3 base model, QLoRA fine-tuning, reward model, embeddings).
- `deploy/`: Moodle plugin and deployment files.
- Root scripts: local development, Docker Compose, and end-to-end checks.

## Features

- **Semester planning.** Under **Courses → New course**, upload or paste the syllabus. The AI extracts the semester goals and any existing weekly plan; after the teacher confirms, it drafts all 16 weekly outlines at once.
- **Weekly slide generation.** Each line of a week's outline is a key point. On **Generate PPT**, every key point is expanded into one or more slides (worked steps, diagrams, continuation slides, exercises). Defaults are 20-30 slides and a 90-minute lesson. Slides within one key point are written in order, different key points in parallel, and each slide appears in the workspace as soon as it is written. A slide whose layout keeps failing is marked "needs fix" instead of failing the whole deck.
- **Course library.** Textbooks, past slides and notes are uploaded once per course and shared by every week. Retrieval follows the report's chapter-filtered pipeline: only the newest version of each source is kept, every passage gets a chapter path from headings ("Chapter 5", "5.2 Collisions"), and a week may only cite the chapters that name its topic. Passages that continue each other form an evidence unit that is cited whole or not at all. With an embedding model configured, passages are ranked by vector similarity (top 30, similarity at least 0.2) and diversified with MMR within a 3,500-token budget; otherwise keyword order is used, with no Elasticsearch required.
- **Ask AI, one slide at a time.** The teacher asks for a change in plain words. The AI writes three versions of that slide, a ranking model scores them against the request and the teacher's saved preferences, and the teacher picks one; the highest-scoring version is marked "AI recommended". The rest of the deck is not touched.
- **Precise edits.** When the teacher picks one part of a slide (title, a content area, or the notes), each version is a `Patch.v1`: element-level replacements carrying the deck version and a hash of the old value. The backend applies a patch only if the version and hashes still match, the element is on the named slide, inside the chosen part, and not locked; otherwise nothing changes. Slides or single parts can be locked so the AI leaves them alone.
- **Preference memory.** When a request sounds like a lasting habit ("at most four bullets per slide"), a small model flags it and the teacher can save it, optionally for one course only. Saved preferences are added to later generation and edit prompts; they can be edited or switched off under **My preferences**.
- **Moodle publishing.** **Publish to Moodle** puts each week's PPTX into its own section of a Moodle course (one Moodle course per semester course). Re-publishing replaces that week's file. Requires the `local_teachingagent` plugin; see [deploy/moodle/README.md](deploy/moodle/README.md).
- **Limits.** Course materials up to 100 MB per file; syllabus import up to 20 MB, 100 pages, 40,000 characters. Oversized uploads get a 413 with a readable message.

## Models

The backend talks to any OpenAI-compatible endpoint. Each task has its own setting:

| Task | Variable | Intended model |
| --- | --- | --- |
| Outlines and slide writing | `AI_MODEL` | Qwen3-32B |
| One-slide edits, preference judging | `AI_OPERATIONS_MODEL` (falls back to `AI_MODEL`) | Qwen3-32B |
| Scoring the three edit versions | `RANKING_REWARD_URL` (trained reward head, `ai-service/scripts/serve_reward.py`), falling back to prompt scoring with `RANKING_AI_MODEL` | Qwen3-4B + RM adapter |
| Course library retrieval | `EMBEDDING_PROVIDER=openai-compatible`, `EMBEDDING_MODEL`, `EMBEDDING_DIMS` | Qwen3-Embedding-0.6B (1024 dims) |

`AI_BASE_URL` and `AI_API_KEY` are shared by all of them unless overridden (`RANKING_AI_*`, `EMBEDDING_*`, `MEMORY_AI_*`). Without a ranking model, an edit returns a single version; without an embedding model, retrieval falls back to keywords.

The reward model runs as its own service on a GPU machine:

```bash
cd ai-service/scripts
V2_REWARD_MODEL=/models/Qwen3-4B EDUWAVE_RM_ADAPTER=../outputs/final/training/rm/adapter \
V2_REWARD_DEVICE=cuda:0 REWARD_HOST=0.0.0.0 REWARD_TOKEN=... python serve_reward.py   # port 8098
```

Then set `RANKING_REWARD_URL=http://<host>:8098` and `RANKING_REWARD_TOKEN` for the backend.

## Running locally

Requirements: MySQL 8, Redis 7, JDK 17, Node.js with `pnpm`, `ffmpeg`, and a running pptmaster-service. Elasticsearch 8 is optional.

1. Start pptmaster-service:
   ```bash
   cd pptmaster-service
   cp .env.example .env          # set PPTMASTER_TOKEN to any string
   docker compose up -d --build  # serves http://localhost:8097
   ```
2. Set the environment (for example in a local `.env` file you `source`):
   ```bash
   SPRING_PROFILES_ACTIVE=local
   APP_STORAGE_DIR=./storage
   AI_BASE_URL=...  AI_API_KEY=...  AI_MODEL=...
   PPTMASTER_BASE_URL=http://localhost:8097
   PPTMASTER_TOKEN=...           # same value as in pptmaster-service/.env
   MOODLE_BASE_URL=...  MOODLE_TOKEN=...   # optional, for publishing
   ```
3. Start the backend and the web client:
   ```bash
   cd backend && ./mvnw spring-boot:run
   cd eduweave-web-frontend-main && pnpm install && pnpm dev
   ```
   Alternatively, `./start-local-real.sh` starts both (it needs the `mysql` command on the PATH).

Default addresses:

- Web client: `http://127.0.0.1:5173`
- Backend API: `http://127.0.0.1:8080/api/v1`
- Swagger UI: `http://127.0.0.1:8080/api/v1/swagger-ui.html`

## Configuration

Besides environment variables, the backend loads these git-ignored files if present:

- `./config/application-secrets.yml`
- `./backend/application-secrets.yml`
- `./backend/config/application-secrets.yml`

Start from the template:

```bash
mkdir -p config
cp backend/application-secrets.example.yml config/application-secrets.yml
```

Fill in object storage, AI, and the initial admin account as needed.

## Scripts

- `./start-local-real.sh`: start backend and web client for local development
- `./verify-default-source.sh`: check the default generation-source path
- `./docker-up.sh`: start the Docker Compose environment
- `./docker-verify.sh`: check the Docker Compose environment
- `./docker-down.sh`: stop and clean up the Docker Compose environment

## Docker Compose

```bash
cp .env.example .env
mkdir -p config
cp backend/application-secrets.example.yml config/application-secrets.yml
./docker-up.sh
./docker-verify.sh
```

The default containers are sized for a 2-core, 2 GB server. The backend runs with the `docker,deploy` profiles; Elasticsearch and the real OSS/ASR/AI providers are off by default, and slide conversion uses the pptmaster container in the same Compose project. For full-text search use `SEARCH_PROVIDER=elasticsearch docker compose --profile search up -d --build`. Before exposing a server, change the database password in `.env` and `app.auth.bootstrap-user.*` in `config/application-secrets.yml`.

## Further documentation

- Backend: [backend/README.md](backend/README.md)
- Web client: [eduweave-web-frontend-main/README.md](eduweave-web-frontend-main/README.md)
- Backend quick start: [backend/docs/quick-start.md](backend/docs/quick-start.md)
- Deployment: [backend/docs/deploy.md](backend/docs/deploy.md)
- Docker: [backend/docs/docker.md](backend/docs/docker.md)
- OpenAPI: [backend/docs/api/openapi.yaml](backend/docs/api/openapi.yaml)
- AI module: [ai-service/README.md](ai-service/README.md)
