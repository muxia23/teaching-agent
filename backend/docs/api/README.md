# API Documentation Guide

## 1. Documentation Files

- Main OpenAPI: [openapi.yaml](../../backend/docs/api/openapi.yaml)
- Apifox import version: [apifox-openapi-restful-optimized-errors.yaml](../../backend/docs/api/apifox-openapi-restful-optimized-errors.yaml)
- Current implementation boundary: [current-stage-alignment.md](../../backend/docs/api/current-stage-alignment.md)
- Fragments export notes: [fragment-export.md](../../backend/docs/api/fragment-export.md)
- Requirements and API coverage analysis: [Requirements Feature and API Coverage Analysis Report.md](../../backend/docs/review/Requirements-Feature-and-API-Coverage-Analysis-Report.md)

If you want to import into Apifox, use this first:

- [apifox-openapi-restful-optimized-errors.yaml](../../backend/docs/api/apifox-openapi-restful-optimized-errors.yaml)

If you want to do code integration, SDK generation, or API review, use this first:

- [openapi.yaml](../../backend/docs/api/openapi.yaml)

## 2. Server Addresses

The document predefines three kinds of servers:

- Local: `http://localhost:8080/api/v1`
- Test: `https://dev.example.com/api/v1`
- Production: `https://api.example.com/api/v1`

Change them to your real domains when doing actual integration.

## 3. Authentication

Except for endpoints that explicitly declare `security: []`, all endpoints use a Bearer Token by default.

Endpoints accessible anonymously include:

- `POST /sessions`
- `POST /session-tokens`
- `POST /sessions/refresh`
- `GET /health`
- `GET /system/capabilities`
- `GET /system/diagnostics/object-storage`
- `GET /system/diagnostics/ppt`
- `GET /system/diagnostics/media`
- `GET /system/diagnostics/ai`

AI forwarding endpoint that requires login:

- `POST /ai/understand`

## 4. Suggested Integration Order

It is recommended to integrate in the following order:

1. `POST /sessions`
2. `GET /users/me`
3. `POST /ai/understand`
4. `POST /projects`
5. `POST /projects/{projectId}/materials`
6. `POST /projects/{projectId}/parse-jobs`
7. `GET /projects/{projectId}/fragments`
8. `POST /projects/{projectId}/fragments/export`
9. `POST /projects/{projectId}/generation-jobs`
10. `POST /generation-jobs/{generationJobId}/sources`
11. `GET /generation-jobs/{generationJobId}`
12. `PATCH /generation-jobs/{generationJobId}`: to cancel a job, send `{"desiredStatus":"CANCELED"}`
13. `GET /generation-jobs/{generationJobId}/artifacts`
14. `GET /artifacts/{artifactId}/access-link`

After courseware is generated, it can be modified page by page: `POST /projects/{projectId}/deck-revisions`, `GET|POST|DELETE /projects/{projectId}/deck-draft` (including `/changes`, `/undo`, `/redo`, `/save`), `GET|PUT /projects/{projectId}/deck-settings`, `GET /artifacts/{artifactId}/deck`.

`POST /ai/understand` forwards the raw natural-language instruction from the frontend to the AI service and returns a structured understanding result; it does not create a generation job itself.

The generation pipeline currently supports three outputType values:

- `COURSEWARE`
- `GAME`
- `ANIMATION`

The corresponding common sourceType values:

- `COURSEWARE` -> `COURSEWARE_DECK_JSON`
- `GAME` -> `GAME_SPEC_JSON`
- `ANIMATION` -> `ANIMATION_SPEC_JSON`

## 5. Aligned Boundaries

This document has been trimmed to match the current code capabilities, and no longer advertises the following unimplemented endpoints:

- `/materials/{materialId}/parse-summary`
- `/materials/{materialId}/fragments`

Also note:

- `POST /ai/understand` is included in OpenAPI / Apifox as an officially public REST endpoint for the current stage
- MCP is a separate `stdio` integration layer and is not part of the REST path set of the current OpenAPI
- For MCP integration notes, see [../mcp-ai-integration.md](../../backend/docs/mcp-ai-integration.md)

If the corresponding code is added later, add it back to OpenAPI accordingly.

## 6. Purpose of the Diagnostics Endpoints

Before deployment, it is recommended to call these first:

- `GET /health`
- `GET /system/capabilities`
- `GET /system/diagnostics/object-storage`
- `GET /system/diagnostics/ppt`
- `GET /system/diagnostics/media`
- `GET /system/diagnostics/ai`

These endpoints are mainly used to determine:

- Whether the service has started
- Whether pptmaster-service (real PPTX rendering) is ready
- Whether real OSS is ready
- Whether FFmpeg / ASR is ready

## 7. Response Envelope

Successful responses generally use the following structure:

```json
{
  "code": 0,
  "message": "success",
  "traceId": "trace-xxx",
  "data": {}
}
```

Error responses use a unified error structure whose fields match `ErrorResponse` in OpenAPI.

## 8. Fragment Export Notes

`POST /projects/{projectId}/fragments/export` is officially included in the OpenAPI and Apifox documents.

- Precise OpenAPI definition: see [openapi.yaml](../../backend/docs/api/openapi.yaml)
- Supplementary notes for integration and deployment: see [fragment-export.md](../../backend/docs/api/fragment-export.md)
