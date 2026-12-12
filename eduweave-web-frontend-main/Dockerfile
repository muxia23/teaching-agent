ARG NODE_IMAGE=node:20-bookworm-slim
ARG NGINX_IMAGE=nginx:1.27-alpine

FROM ${NODE_IMAGE} AS builder

ENV NODE_OPTIONS="--max-old-space-size=512"

WORKDIR /app

RUN apt-get update \
  && apt-get install -y --no-install-recommends git \
  && rm -rf /var/lib/apt/lists/*

COPY package.json pnpm-lock.yaml ./
RUN corepack enable && corepack pnpm install --frozen-lockfile

COPY . .

ARG VITE_ENABLE_DEMO_MODE=false
ARG VITE_GENERATION_CREATE_DISABLED=false
ARG VITE_API_BASE_URL=/api/v1

ENV VITE_ENABLE_DEMO_MODE=${VITE_ENABLE_DEMO_MODE}
ENV VITE_GENERATION_CREATE_DISABLED=${VITE_GENERATION_CREATE_DISABLED}
ENV VITE_API_BASE_URL=${VITE_API_BASE_URL}

RUN corepack pnpm build

FROM ${NGINX_IMAGE} AS runtime

COPY docker/nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=builder /app/dist /usr/share/nginx/html

EXPOSE 80

CMD ["nginx", "-g", "daemon off;"]
