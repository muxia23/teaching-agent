# Teaching Agent frontend

Web client for the CS353FZ teaching agent. Teachers upload course materials, generate slides and a lesson plan, and review versions. Built with Vite, React, TypeScript, Tailwind CSS, and shadcn/ui.

## Local Development

```bash
pnpm install
cp .env.example .env.local
pnpm dev
```

Default integration addresses:

- Frontend: `http://127.0.0.1:5173`
- Backend: `http://127.0.0.1:8080/api/v1`

On first access, use the backend bootstrap admin account, or create a user through the registration flow exposed by the backend.

## Recommended Environment Variables

- `VITE_API_BASE_URL=/api/v1`
- `VITE_API_PROXY_TARGET=http://127.0.0.1:8080`

## Integration Notes

- After creating a generation job, to use the default generation source, submit `FormData` to `POST /generation-jobs/{jobId}/sources` with only `autoStartRender=true`
- The frontend automatically chooses a preview strategy based on the access-link returned by the backend
- To preview `PPTX/DOCX` inside the page, make sure the object storage returns a publicly accessible link

## Preview Capabilities

- HTML, images, audio/video, and PDF use native preview first
- When the main file is only `PPTX/DOCX`, it falls back to `Office embed`
- If the access-link still points to `127.0.0.1`, `localhost`, or a private network address, the frontend blocks it directly and prompts you to check the public OSS configuration

## Build and Container

Build:

```bash
pnpm build
```

Docker image:

```bash
docker build -t eduweave-frontend .
```
