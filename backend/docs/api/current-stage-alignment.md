# Current Stage API Alignment Notes

This repository supports local stub/mock fallback for development, but deploy/prod integration should use real providers as the source of truth.

Current public REST interface count:

- business/system REST endpoints: `69`
- internal mock-storage debug endpoints: `2`
- realtime transcription WebSocket message endpoints: `3`

The currently implemented and documented public endpoints are:

## 1. Auth and User

- `POST /users/register/email-verification-codes`
- `POST /users/register`
- `POST /sessions`
- `POST /session-tokens`
- `POST /sessions/refresh`
- `DELETE /sessions/current`
- `GET /users/me`

## 2. Project

- `GET /projects`
- `POST /projects`
- `GET /projects/{projectId}`
- `PATCH /projects/{projectId}`
- `DELETE /projects/{projectId}`

Current project permission model:

- `visibility=PRIVATE`: only owner can read/write
- `visibility=SHARED`: must bind `organizationId`, and is readable only by members inside that organization
- shared knowledge-base write roles: `OWNER` / `ADMIN` / `EDITOR`
- shared knowledge-base read-only role: `VIEWER`
- `GET /projects` supports `scope=ALL|MINE|SHARED` and optional `organizationId`

## 3. Organization

- `GET /organizations`
- `POST /organizations`
- `GET /organizations/{organizationId}`
- `PATCH /organizations/{organizationId}`
- `GET /organizations/{organizationId}/members`
- `POST /organizations/{organizationId}/members`
- `PATCH /organizations/{organizationId}/members/{userId}`
- `DELETE /organizations/{organizationId}/members/{userId}`

Current organization member roles:

- `OWNER`: can manage members and shared knowledge bases
- `ADMIN`: can manage members and shared knowledge bases
- `EDITOR`: can write shared knowledge bases but cannot manage members
- `VIEWER`: read-only

## 4. Material

- `GET /projects/{projectId}/materials`
- `POST /projects/{projectId}/materials`
- `GET /materials/{materialId}`
- `PATCH /materials/{materialId}`
- `DELETE /materials/{materialId}`
- `GET /materials/{materialId}/access-link`

## 5. Parse

- `GET /projects/{projectId}/parse-jobs`
- `POST /projects/{projectId}/parse-jobs`
- `GET /parse-jobs/{parseJobId}`
- `PATCH /parse-jobs/{parseJobId}`

## 6. Fragment

- `GET /projects/{projectId}/fragments`
- `GET /fragments/{fragmentId}`
- `POST /projects/{projectId}/fragments/export`

## 7. Transcription

- `GET /projects/{projectId}/transcription-sessions`
- `POST /projects/{projectId}/transcription-sessions`
- `POST /projects/{projectId}/transcription-jobs/from-audio`
- `POST /projects/{projectId}/transcription-jobs/uploaded-audio`
- `POST /projects/{projectId}/transcription-sessions/realtime`
- `GET /transcription-sessions/{transcriptionSessionId}`
- `DELETE /transcription-sessions/{transcriptionSessionId}`
- `GET /transcription-sessions/{transcriptionSessionId}/segments`

Realtime transcription WebSocket message mappings:

- `transcribe/start`
- `transcribe/audio`
- `transcribe/stop`

## 8. Generation

- `GET /projects/{projectId}/generation-jobs`
- `POST /projects/{projectId}/generation-jobs`
- `GET /generation-jobs/{generationJobId}`
- `PATCH /generation-jobs/{generationJobId}`
- `POST /generation-jobs/{generationJobId}/sources`
- `GET /generation-jobs/{generationJobId}/sources`
- `GET /generation-sources/{generationSourceId}`
- `GET /generation-sources/{generationSourceId}/access-link`

Current supported generation output types:

- `COURSEWARE`
- `GAME`
- `ANIMATION`

Current source compatibility:

- `COURSEWARE` -> `COURSEWARE_DECK_JSON`
- `GAME` -> `GAME_SPEC_JSON`
- `ANIMATION` -> `ANIMATION_SPEC_JSON`

Current artifact types include:

- `COURSEWARE_PPTX`
- `COURSEWARE_SVG_PAGES`
- `COURSEWARE_PDF`
- `COURSEWARE_HTML`
- `COURSEWARE_MARKDOWN`
- `GAME_HTML`
- `ANIMATION_HTML`

## 9. Artifact

- `GET /projects/{projectId}/artifacts`
- `GET /generation-jobs/{generationJobId}/artifacts`
- `GET /artifacts/{artifactId}`
- `GET /artifacts/{artifactId}/access-link`

## 10. Interactive Resource

- `GET /projects/{projectId}/interactive-resources`
- `POST /projects/{projectId}/interactive-resources`
- `GET /interactive-resources/{resourceId}`
- `PATCH /interactive-resources/{resourceId}`
- `DELETE /interactive-resources/{resourceId}`
- `GET /interactive-resources/{resourceId}/access-link`
- `GET /interactive-resources/{resourceId}/preview-config`
- `POST /interactive-resources/{resourceId}/files`
- `GET /interactive-resources/{resourceId}/files`
- `GET /interactive-resource-files/{fileId}`
- `GET /interactive-resource-files/{fileId}/access-link`

## 11. AI

- `POST /ai/understand`

## 12. Health and Diagnostics

- `GET /health`
- `GET /system/capabilities`
- `GET /system/diagnostics/ppt`
- `GET /system/diagnostics/object-storage`
- `GET /system/diagnostics/media`
- `GET /system/diagnostics/ai`

## Access Link Response

Unified structure for material / artifact / interactive file access:

- `url`
- `provider`
- `method`
- `accessType`
- `expireAt`

## Main Async Status Sets

- Parse Job: `PENDING`, `RUNNING`, `SUCCEEDED`, `FAILED`, `CANCELED`
- Generation Job: `PENDING`, `RUNNING`, `SUCCEEDED`, `FAILED`, `CANCELED`
- Transcription Session: see OpenAPI enum definitions and current VO schema

## Current Stage Boundaries

Auth boundary:

- public registration is enabled via `POST /users/register`
- registration requires `POST /users/register/email-verification-codes` first, then `verificationCode`
- login is email-first; `username` is still accepted as a backward-compatible alias
- `demo/local` can use demo/bootstrap-friendly accounts
- `deploy/prod` should still bootstrap the first admin account and may disable demo users

Materials boundary:

- material public API currently stops at `access-link`
- `/materials/{materialId}/parse-summary` and `/materials/{materialId}/fragments` are not implemented and have been removed from OpenAPI / Apifox

AI boundary:

- `POST /ai/understand` is exposed as a public forwarding endpoint for raw instruction understanding
- it forwards `instruction` to the current AI provider and returns `AiUnderstandingResult`
- courseware / interactive generation orchestration remains an internal service capability
- remote AI readiness is still diagnosed via `/system/diagnostics/ai`

Deploy acceptance should verify diagnostics before testing real OSS / pptmaster-service / FFmpeg / ASR / remote AI behavior.

For stable demonstrations, prefer `./scripts/start-demo.sh` and the samples under `docs/demo-samples/`.
