# Teaching Agent Backend

Teaching Agent Backend is a teaching content production service based on Java 17 and Spring Boot. It covers the full business chain of projects, materials, parsing, generation, delivery, and external capability integration. The service also covers authentication, organization collaboration, interactive resource management, voice input transcription, and courseware export.

## Core Capabilities

- Authentication, session refresh, current user, and organization member management
- Projects, materials, parse jobs, and fragment retrieval
- Generation jobs, generation sources, artifacts, and access-link delivery
- Interactive resources and their attachment management
- Editable PPTX courseware export (Maynooth template, converted via pptmaster-service)
- Runtime diagnostics for OSS, FFmpeg, ASR, AI, and the PPT conversion service
- Voice input upload and recognition endpoint

## Documentation Entry Points

It is recommended to start with the following documents:

- OpenAPI: [docs/api/openapi.yaml](docs/api/openapi.yaml)
- Apifox import version: [docs/api/apifox-openapi-restful-optimized-errors.yaml](docs/api/apifox-openapi-restful-optimized-errors.yaml)
- API guide: [docs/api/README.md](docs/api/README.md)
- Quick start: [docs/quick-start.md](docs/quick-start.md)
- Deployment guide: [docs/deploy.md](docs/deploy.md)
- Docker deployment: [docs/docker.md](docs/docker.md)
- Configuration structure: [docs/config-structure.md](docs/config-structure.md)
- AI integration contract: [docs/ai-integration-contract.md](docs/ai-integration-contract.md)
- MCP Docker integration: [docs/mcp-docker.md](docs/mcp-docker.md)
- MCP AI integration: [docs/mcp-ai-integration.md](docs/mcp-ai-integration.md)
- Deployment acceptance checklist: [docs/deploy-test-checklist.md](docs/deploy-test-checklist.md)

## Default Endpoints

- API Base URL: `http://localhost:8080/api/v1`
- Swagger UI: `http://localhost:8080/api/v1/swagger-ui.html`
- OpenAPI JSON: `http://localhost:8080/api/v1/v3/api-docs`

System-level anonymous diagnostics endpoints:

- `GET /api/v1/health`
- `GET /api/v1/system/capabilities`
- `GET /api/v1/system/diagnostics/object-storage`
- `GET /api/v1/system/diagnostics/ppt`
- `GET /api/v1/system/diagnostics/media`
- `GET /api/v1/system/diagnostics/ai`

## Run Modes

The project keeps the following commonly used profile combinations:

- `local,local-real`: full local integration mode, preferring real providers
- `local`: lightweight local mode, so development can continue when dependencies or external services are not fully ready
- `deploy` / `prod`: deployment and acceptance mode, oriented toward stable external dependencies

If you want to do a containerized deployment directly on a single server, read these first:

- [docs/config-structure.md](docs/config-structure.md)
- [docs/docker.md](docs/docker.md)
- [docs/mcp-docker.md](docs/mcp-docker.md)

## Running Locally

### Prerequisites

Without Docker, you need at least the following locally:

- MySQL 8
- Redis 7
- Elasticsearch 8
- JDK 17
- `ffmpeg`
- pptmaster-service (courseware export; the shared instance on SG can be used, see `../pptmaster-service/`)

### Preparing Configuration

The project automatically loads the following configuration files that are not checked in:

- `./application-secrets.yml`
- `./application-secrets.yaml`
- `./config/application-secrets.yml`
- `./config/application-secrets.yaml`

Start from the template:

```bash
cp application-secrets.example.yml application-secrets.yml
```

Depending on what you integrate, fill in at least:

- `app.oss.endpoint`
- `app.oss.bucket`
- `app.oss.access-key-id`
- `app.oss.access-key-secret`
- `app.asr.api-key`
- `app.ai.base-url`
- `app.ai.api-key`
- `app.auth.bootstrap-user.*`

### Startup

Recommended for full local integration:

```bash
./scripts/start-local-real.sh
```

You can also run directly:

```bash
./mvnw spring-boot:run
```

Explicitly specify the full local profile:

```bash
SPRING_PROFILES_ACTIVE=local,local-real ./mvnw spring-boot:run
```

Lightweight local mode:

```bash
SPRING_PROFILES_ACTIVE=local ./mvnw spring-boot:run
```

Deployment mode:

```bash
SPRING_PROFILES_ACTIVE=deploy ./mvnw spring-boot:run
```

To export editable PPTX, specify the pptmaster-service address and token:

```bash
SPRING_PROFILES_ACTIVE=deploy \
COURSEWARE_RENDERER_PROVIDER=pptmaster \
PPTMASTER_BASE_URL=http://localhost:8097 \
PPTMASTER_TOKEN=... \
./mvnw spring-boot:run
```

## Authentication and Initialization

The system currently supports email registration, email login, organization creation, and member management:

- `POST /users/register/email-verification-codes`
- `POST /users/register`
- `POST /sessions`
- `GET /organizations`
- `POST /organizations`
- `GET /organizations/{organizationId}/members`
- `POST /organizations/{organizationId}/members`

The primary login field is `email`; passing `username` as an alias of `email` is also supported.

In production or pre-production environments, it is recommended to initialize the first admin via bootstrap:

```yaml
app:
  auth:
    bootstrap-user:
      enabled: true
      username: admin
      password: StrongPassword123!
      name: Initial Admin
      email: admin@example.com
      role: ADMIN
  email:
    provider: smtp
    from-address: noreply@example.com

spring:
  mail:
    host: smtp.example.com
    port: 587
    username: noreply@example.com
    password: your-smtp-password
    properties:
      mail:
        smtp:
          auth: true
          starttls:
            enable: true
```

If SMTP is not yet connected in local development, keep `app.email.provider` as `stub`; verification codes are then printed to the service log, which helps integration and automated testing.

## Voice Input Endpoint

The backend provides a standalone voice input recognition endpoint:

- `POST /api/v1/voice-input/transcriptions`
- `Content-Type: multipart/form-data`

Request parameters:

- `file`: recording file
- `durationMs`: recording duration, in milliseconds
- `language`: optional; defaults to `VOICE_INPUT_DEFAULT_LANGUAGE`

Response fields:

- `transcriptText`
- `audioFormat`
- `durationMs`
- `segmentCount`
- `provider`

Related environment variables:

- `VOICE_INPUT_ENABLED`
- `VOICE_INPUT_MAX_UPLOAD_BYTES`
- `VOICE_INPUT_MAX_DURATION_MS`
- `VOICE_INPUT_DEFAULT_LANGUAGE`
- `VOICE_INPUT_ENABLE_TIMESTAMP`
- `VOICE_INPUT_ENABLE_PUNCTUATION`

## Main Business Flow

The typical order of use is:

1. Create a project
2. Upload materials
3. Create a parse job
4. Query parsed fragments
5. Create a generation job
6. Upload or supplement generation sources
7. Poll the generation job status
8. Query the artifact list
9. Get the artifact access link
10. Download DOCX or PPTX

For more detailed request fields and response structures, see:

- [docs/api/openapi.yaml](docs/api/openapi.yaml)
- [docs/api/README.md](docs/api/README.md)

### Shared Knowledge Base within an Organization

For organization-level collaboration, it is recommended to first create an organization, then add members to it by email, and finally bind the shared knowledge base to that organization:

- `OWNER` / `ADMIN`: can manage members and write to the shared knowledge base
- `EDITOR`: can write to the shared knowledge base
- `VIEWER`: read-only

Example requests:

```bash
curl -s -X POST http://127.0.0.1:8080/api/v1/organizations \
  -H 'Authorization: Bearer <accessToken>' \
  -H 'Content-Type: application/json' \
  -d '{"name":"Grade 10 Lesson Planning Group of XX High School","type":"TEACHING_GROUP","description":"Shared space within the Grade 10 Chinese group"}'
```

```bash
curl -s -X POST http://127.0.0.1:8080/api/v1/organizations/<organizationId>/members \
  -H 'Authorization: Bearer <ownerOrAdminToken>' \
  -H 'Content-Type: application/json' \
  -d '{"email":"teacher2@example.com","role":"EDITOR"}'
```

```json
{
  "name": "Shared Knowledge Base of the Grade 10 Lesson Planning Group of XX High School",
  "subject": "Chinese",
  "gradeLevel": "Grade 10",
  "organizationId": "org_xxx",
  "visibility": "SHARED"
}
```

## Export and Delivery

### Courseware PPTX Export

Flow: AI generates the courseware outline -> per-slide slot content (JSON) -> pptmaster-service lays it out into SVG using the Maynooth template and checks each slide (if a slide fails, the issues are sent back to the model for refinement) -> converted to editable PPTX.

- Source file `COURSEWARE_DECK_JSON` (generation_sources); artifacts `COURSEWARE_PPTX` (main file) + `COURSEWARE_SVG_PAGES` (per-slide web preview)
- Set `COURSEWARE_RENDERER_PROVIDER=pptmaster` and configure `PPTMASTER_BASE_URL` and `PPTMASTER_TOKEN`
- The default `stub` only generates a plain-text SVG preview and does not need the conversion service
- Environment check: `GET /api/v1/system/diagnostics/ppt`
- For the service itself, see `../pptmaster-service/`

If diagnostics still shows `MISSING_DEPENDENCIES`, complete the environment first, then continue verifying the courseware export flow.

### Object Storage

Object storage is enabled with `OBJECT_STORAGE_PROVIDER=oss` and uniformly handles:

- material
- generation source
- artifact
- interactive resource file

If the frontend needs Office online preview of `PPTX/DOCX`, make sure the access link points to a publicly reachable endpoint. Configure `OSS_PUBLIC_ENDPOINT` explicitly if necessary.

## Media and AI Capabilities

### FFmpeg / ASR

It is recommended to first verify "audio file -> transcript", then "extract audio from video -> transcript".

Common variables:

- `FFMPEG_COMMAND`
- `ASR_PROVIDER`
- `ASR_API_KEY`
- `ASR_BASE_HTTP_URL`
- `ASR_REALTIME_PROVIDER`
- `ASR_REALTIME_API_KEY`

### AI Provider

Currently supported AI providers:

- `openai-compatible`: connects to OpenAI-compatible APIs
- `remote`: connects to the project's custom AI contract
- `mock`: for automated testing and local contract verification

Common variables:

- `AI_PROVIDER`
- `AI_BASE_URL`
- `AI_API_KEY`
- `AI_MODEL`
- `AI_TIMEOUT_MS`
- `AI_CONNECT_TIMEOUT_MS`
- `AI_READ_TIMEOUT_MS`

Anonymous diagnostics endpoint:

- `GET /api/v1/system/diagnostics/ai`

Recommended deployment defaults:

- `AI_PROVIDER=openai-compatible`
- `AI_BASE_URL=https://api.minimaxi.com/v1`
- `AI_MODEL=MiniMax-M2.5`

If the `remote` provider is used, the minimum integration convention for the remote side is:

- `GET {AI_BASE_URL}/health`
- `POST {AI_BASE_URL}/courseware`
- `POST {AI_BASE_URL}/interactive`
- `Authorization: Bearer {AI_API_KEY}`

Related documents:

- [docs/ai-integration-contract.md](docs/ai-integration-contract.md)

## Docker Deployment

### Containerized Deployment on a Single Server

```bash
mkdir -p config
cp application-secrets.example.yml config/application-secrets.yml
docker compose up -d --build
./scripts/docker-smoke.sh
```

Related files:

- [docker-compose.yml](docker-compose.yml)
- [.env.docker.example](.env.docker.example)
- [application-secrets.example.yml](application-secrets.example.yml)
- [docs/docker.md](docs/docker.md)
- [docs/mcp-docker.md](docs/mcp-docker.md)

### Running a Single Image

```bash
docker build -t teaching-agent-backend:latest .
docker run -d \
  --name teaching-agent-app \
  -p 8080:8080 \
  --env-file .env.deploy \
  -v $(pwd)/config/application-secrets.yml:/app/config/application-secrets.yml:ro \
  teaching-agent-backend:latest
```

The current [Dockerfile](Dockerfile) bundles JRE 17, PaddleOCR, and `ffmpeg`; courseware PPTX conversion is handled by a separate pptmaster-service container.

## Flyway Policy

- `local`: allows a more development-friendly auto-repair
- `deploy`: allows controlled legacy checksum repair
- `prod`: auto-repair is off by default

If a checksum mismatch occurs in `prod`, it is recommended to first confirm the state of the historical database and the backup strategy before deciding whether to repair.

## Recommended Acceptance Order

1. `./mvnw -q -DskipTests compile`
2. Confirm pptmaster-service is reachable: `GET /system/diagnostics/ppt` returns `realPptxReady=true`
3. Check `health` and `diagnostics`
4. Log in as the bootstrap admin
5. Verify the OSS access-link
6. Verify courseware generation: `COURSEWARE_DECK_JSON -> COURSEWARE_PPTX + COURSEWARE_SVG_PAGES`
7. Verify audio file transcription

## Common Commands

Compile:

```bash
./mvnw -q -DskipTests compile
```

Test:

```bash
./mvnw clean test
```

Environment-related smoke tests:

```bash
OSS_SMOKE_ENABLED=true ./mvnw -q -Dtest=OssObjectStorageEnvSmokeTest test
PPTMASTER_E2E_BASE_URL=http://localhost:8097 PPTMASTER_E2E_TOKEN=... ./mvnw -q -Dtest=DeckCoursewareGenerationIntegrationTest test
./mvnw -q -Dtest=SystemFfmpegRealEnvTest test
ASR_SMOKE_ENABLED=true ./mvnw -q -Dtest=FunAsrBatchEnvSmokeTest test
```
