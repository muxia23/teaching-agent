# Docker / Docker Compose 部署说明

本文面向“单服务器、一键全 Docker 部署”的真实验收场景。目标是：

```bash
docker compose up -d --build
```

即可从仓库根目录拉起：

- `mysql`
- `redis`
- `backend`
- `frontend`

默认配置面向 `2核2G` 单机：不启动 Elasticsearch，应用走轻量 provider 组合。需要 Elasticsearch 全文检索时再显式启用 `search` profile。

并通过根目录 `docker-compose.yml` 与 `config/application-secrets.yml` 注入真实配置。

当前约定：

- 根目录 `docker-compose.yml`：单机全 Docker 主入口，包含前端、后端和基础依赖
- `backend/docker-compose.yml` / `backend/docker-compose.deploy.yml`：后端单服务兼容入口
- 根目录 `config/application-secrets.yml`：Spring Boot 的真实敏感配置入口，会挂载到后端容器 `/app/config`
- `backend/scripts/docker-mcp-stdio.sh`：在 Docker 部署完成后启动 MCP stdio 进程的宿主机脚本

推荐认知：

- `docker-compose*.yml` 是部署编排的主 YAML
- `config/application-secrets.yml` 是 Spring Boot 的敏感配置 YAML
- `.env` 只是 Docker Compose 的可选变量替换辅助，不是唯一入口

## 1. 文件说明

- [后端 Dockerfile](../Dockerfile)：后端应用镜像，已内置 JRE、ffmpeg、PaddleOCR runtime；课件渲染由独立的 pptmaster-service 容器完成
- [根目录 docker-compose.yml](../../docker-compose.yml)：单机全 Docker 主 compose，包含前端和后端
- [后端 docker-compose.yml](../docker-compose.yml)：后端单服务 compose
- [后端 docker-compose.deploy.yml](../docker-compose.deploy.yml)：兼容旧入口 compose
- [application-secrets.example.yml](../application-secrets.example.yml)：OSS / ASR / AI / pptmaster / bootstrap 用户模板
- [config-structure.md](config-structure.md)：项目配置结构说明
- [scripts/docker-mcp-stdio.sh](../scripts/docker-mcp-stdio.sh)：MCP stdio 启动脚本
- [mcp-docker.md](mcp-docker.md)：MCP Docker 接入说明

## 2. 目录与配置准备

### 2.1 推荐目录结构

```text
backend/
├── docker-compose.yml
├── .env
├── config/
│   └── application-secrets.yml
├── eduweave-web-frontend-main/
└── backend/
    ├── Dockerfile
    └── ...
```

从仓库根目录执行部署命令，不要进入 `backend/` 后再执行根目录的全栈 compose。

如果只部署后端单服务，才进入 `backend/` 使用后端目录内的 compose：

```text
backend/backend/
├── docker-compose.yml
├── docker-compose.deploy.yml
├── config/
│   └── application-secrets.yml
└── ...
```

### 2.2 准备 YAML 配置

推荐最小准备：

```bash
mkdir -p config
cp backend/application-secrets.example.yml config/application-secrets.yml
```

然后直接维护：

- `docker-compose.yml`
- `config/application-secrets.yml`

这是当前项目最符合原始结构的 YAML-first 配置方式。

### 2.3 准备可选的变量替换模板

```bash
cp .env.example .env
```

只有当你希望继续用 Docker Compose 变量替换时，才需要 `.env`。  
如果你更希望统一维护 YAML，可以完全不使用 `.env`。

默认低内存 stub 模式不要求补齐外部 provider 凭证。若切换到真实 provider，需要补齐：

- `config/application-secrets.yml` 中的 OSS / ASR / AI / bootstrap 用户配置
- 服务器暴露前必须修改模板里的 `app.auth.bootstrap-user.password`
- 如使用真实 AI provider，补齐 `app.ai.base-url` 与 `app.ai.api-key`
- 如需改数据库密码、端口、profile，优先修改 `docker-compose.yml`
- Docker 部署默认数据库连接已统一为专用应用账号 `teachingagent/teachingagent123`

推荐分工：

- 根目录 `docker-compose.yml`：放容器编排、基础服务账号、端口、profile、容器网络地址
- `config/application-secrets.yml`：放 OSS / ASR / AI / bootstrap 用户等应用侧配置

数据库相关补充：

- `MYSQL_ROOT_PASSWORD`：MySQL `root` 密码，默认就是 `root`
- `MYSQL_ROOT_HOST`：首次初始化时允许 `root` 从容器网络访问，默认 `%`
- `DB_NAME / DB_USERNAME / DB_PASSWORD`：应用容器数据库连接参数，当前默认 `teachingagent / teachingagent / teachingagent123`
- 服务器使用 `.env` 时必须把 `MYSQL_ROOT_PASSWORD` 和 `DB_PASSWORD` 改成强密码，并保持 `DB_PASSWORD` 与应用连接密码一致
- Compose 现在会先跑一次 `mysql-bootstrap`，每次启动都幂等执行 `CREATE DATABASE / CREATE USER / GRANT`，用于修复历史数据卷里的残留授权问题，再启动应用容器

当前容器内会自动读取：

- `/app/config/application-secrets.yml`
- `/app/config/application-secrets.yaml`
- 如果你把配置写在仓库根目录 `application-secrets.yml`，Docker 容器默认不会读取宿主机这个根文件；容器内稳定路径是 `config/application-secrets.yml`

注意：

- 本项目的推荐入口是 YAML，而不是 `.env`
- Docker Compose 如果发现工作目录里存在 `.env`，仍会自动拿它做变量替换
- 如果你明确要走“只依赖 YAML”的部署方式，可以不创建 `.env`
- 如果你要用 `backend/scripts/docker-mcp-stdio.sh` 且希望脚本自动读取变量，可以保留 `.env` 或显式指定 `MCP_ENV_FILE=/path/to/.env.deploy`

## 3. 一键全 Docker 启动

### 3.1 单机主入口

```bash
mkdir -p config
cp backend/application-secrets.example.yml config/application-secrets.yml
docker compose up -d --build
```

如果需要同时启动 Elasticsearch：

```bash
SEARCH_PROVIDER=elasticsearch docker compose --profile search up -d --build
```

如果服务器之前跑的是宿主机 Redis，建议在第一次切到 Docker 之前停掉旧服务，避免端口和数据目录竞争：

```bash
sudo systemctl disable --now redis || true
sudo systemctl disable --now redis-server || true
```

如果你之前已经跑过旧版 compose，且 MySQL 卷里保留着历史账号密码，单纯修改 compose 环境变量不会改写已经初始化过的数据卷。

这种情况下必须二选一：

- 删除旧的 MySQL 数据卷后重新初始化
- 先进入 MySQL 手动执行 `ALTER USER`

如果你希望直接按当前仓库默认值初始化，应该确保旧的 MySQL 容器和数据卷已经清理干净，再执行 `docker compose up -d --build`。

默认读取：

- `docker-compose.yml`
- `./config/application-secrets.yml`

### 3.2 兼容旧入口

如历史脚本仍在使用 `docker-compose.deploy.yml`，可以继续保留；当前默认 `docker-compose.yml` 已包含同一套部署默认值，日常启动直接执行：

```bash
docker compose up -d --build
```

## 4. 应用镜像说明

### 4.1 构建方式

当前镜像采用 multi-stage build：

1. Maven builder：编译 Spring Boot fat jar
2. Runtime stage：内置 JRE 17、FFmpeg、Python / PaddleOCR runtime

课件渲染不在后端镜像内，由根目录 `docker-compose.yml` 中的 `pptmaster` 服务（构建自 `pptmaster-service/`）提供，后端通过 `PPTMASTER_BASE_URL` / `PPTMASTER_TOKEN` 访问。

### 4.2 镜像内关键运行时

镜像内已包含：

- Java 17 runtime
- FFmpeg
- Python venv：`/opt/paddle-ocr-venv`
- PaddlePaddle / PaddleOCR

这避免了运行时再去猜测 PATH 或联网安装依赖。

图片与扫描件 OCR 默认通过镜像内 Python venv 调用：

```bash
PADDLE_OCR_PYTHON_COMMAND=/opt/paddle-ocr-venv/bin/python
PADDLE_PDX_CACHE_HOME=/opt/paddle-ocr-cache
PADDLE_PDX_DISABLE_MODEL_SOURCE_CHECK=true
```

如果部署环境需要固定私有 PyPI 源或 PaddleOCR 版本，可以通过 compose build args 覆盖 `PIP_INDEX_URL`、`PIP_EXTRA_INDEX_URL`、`PADDLEPADDLE_PACKAGE`、`PADDLEOCR_PACKAGE`。
Compose 变量模板里使用 `DOCKER_PADDLE_*` 前缀覆盖容器 OCR 配置，避免被本地开发用的 `PADDLE_OCR_*` `.env` 值误覆盖。

## 5. Compose 服务编排

当前 compose 至少包含：

- `mysql`
- `redis`
- `backend`
- `frontend`

编排原则：

- 所有基础依赖都带 healthcheck
- `backend` 依赖 `mysql/redis` 健康后再启动
- `elasticsearch` 在 `search` profile 下按需启动
- `backend` 通过容器网络服务名访问基础依赖
- `frontend` 通过 Nginx 把 `/api/**` 反向代理到 `backend:8080`
- `config/` 目录以只读方式挂载进 `/app/config`

### 5.1 Redis standalone 约定

当前仓库内置了 [deploy/redis/redis.conf](../deploy/redis/redis.conf)，compose 会强制 Redis 容器使用这份配置启动。

这份配置专门用于规避“旧服务器 Redis 还保留着 `replicaof/slaveof`”的问题，当前约定是：

- 不配置任何 `replicaof/slaveof`
- Redis 以独立主节点模式启动
- Redis 在容器内监听 `0.0.0.0:6379`
- Redis 数据目录固定为 `/data`

默认情况下，`/data` 会挂到 compose 命名卷 `redis_data`。如果你要复用宿主机原来的 Redis 数据目录，可以在 `.env` 或部署环境里显式设置：

```bash
REDIS_DATA_DIR=/var/lib/redis
```

这样 compose 会把宿主机目录直接挂到容器 `/data`，用于复用现有 `dump.rdb` 或 `appendonly.aof`。

### 5.2 低内存默认值

当前 compose 默认按低内存单机做了收敛：

- `MYSQL_INNODB_BUFFER_POOL_SIZE=96M`，并关闭 MySQL `performance_schema`
- `REDIS_MAXMEMORY=64mb`
- Elasticsearch 默认不启动；启用 `--profile search` 时默认 `ES_JAVA_OPTS=-Xms256m -Xmx256m -XX:MaxDirectMemorySize=64m`
- `APP_MEM_LIMIT=1024m` / 根目录前后端 compose 为 `BACKEND_MEM_LIMIT=1024m`
- `JAVA_TOOL_OPTIONS=-XX:MaxRAMPercentage=40.0 -XX:InitialRAMPercentage=20.0 -XX:+UseG1GC -XX:+UseContainerSupport -XX:MaxDirectMemorySize=96M -XX:ReservedCodeCacheSize=64M -Xss512k`
- Docker profile 下 `HIKARI_MAX_POOL_SIZE=2`、后台解析/生成任务默认单并发

这套配置优先保证 `2核2G` 机器能启动和轻量验收。`2核2G` 仍不适合同时启用 Elasticsearch、频繁 PPTX 导出、OCR 或大文件解析；这类任务建议至少 `2核4G`，稳定使用建议 `4核8G` 起。

## 6. Docker profile 行为

`application-docker.yml` 当前已经收口成“容器低内存优先”的 profile。

默认 provider 边界：

- object storage：`stub`
- search：`stub`，查询接口会走 MySQL 回退
- parse-engine：`poi`
- pdf-extractor：`pdfbox`
- ai：`mock`
- courseware renderer：`stub`
- session store：`redis`
- batch ASR：`stub`
- realtime ASR：`stub`

如果要切回真实 provider，在 `.env` 或 Compose 环境变量中显式设置，例如：

```bash
OBJECT_STORAGE_PROVIDER=oss
SEARCH_PROVIDER=elasticsearch
PARSE_ENGINE_PROVIDER=router
COURSEWARE_RENDERER_PROVIDER=pptmaster
PPTMASTER_BASE_URL=http://pptmaster:8000
PPTMASTER_TOKEN=<与 pptmaster 服务一致>
ASR_PROVIDER=funasr
ASR_REALTIME_PROVIDER=dashscope
AI_PROVIDER=openai-compatible
```

容器内关键命令默认值：

- `FFMPEG_COMMAND=ffmpeg`
- `PADDLE_OCR_PYTHON_COMMAND=/opt/paddle-ocr-venv/bin/python`
- `PADDLE_PDX_CACHE_HOME=/opt/paddle-ocr-cache`
- `PADDLE_OCR_TIMEOUT=120s`

如果你只想改 provider 组合或命令路径，优先修改 `application-docker.yml` 或 `config/application-secrets.yml`，而不是继续往 compose 里堆应用环境变量。

## 7. 启动后先做的检查

### 7.1 健康检查

```bash
curl -s http://127.0.0.1:8080/api/v1/health
```

### 7.1.1 Redis 复制状态检查

确认 Redis 不再携带旧的主从关系：

```bash
docker compose exec redis redis-cli INFO replication
```

预期至少包含：

- `role:master`
- `connected_slaves:0`

如果你走的是兼容旧入口：

```bash
docker compose -f docker-compose.deploy.yml exec redis redis-cli INFO replication
```

### 7.2 诊断接口

```bash
curl -s http://127.0.0.1:8080/api/v1/system/capabilities
curl -s http://127.0.0.1:8080/api/v1/system/diagnostics/object-storage
curl -s http://127.0.0.1:8080/api/v1/system/diagnostics/ppt
curl -s http://127.0.0.1:8080/api/v1/system/diagnostics/media
curl -s http://127.0.0.1:8080/api/v1/system/diagnostics/ai
```

只有在以下状态合理之后，才建议继续做真实验收：

- `health` 为 `UP` 或 `DEGRADED`
- `database / redis` 为 `UP`
- 默认低内存模式下 `searchEngine`、`ppt`、`object-storage` 可以是 stub/demo 状态
- 真实部署时 `searchEngine / ppt / object-storage` 应为 `UP` 或 `READY`
- `media` 至少能明确告诉你是 `READY` 还是缺少 `asr-api-key / public-object-storage`
- `ai` 至少能明确告诉你是 `READY / CONFIGURED / MISSING_CONFIGURATION`

### 7.3 一键基础 smoke

```bash
./backend/scripts/docker-smoke.sh
```

该脚本会检查：

- `/health`
- `/system/capabilities`
- `/system/diagnostics/object-storage`
- `/system/diagnostics/ppt`
- `/system/diagnostics/media`
- `/system/diagnostics/ai`
- bootstrap 管理员登录
- `/users/me`

### 7.4 MCP stdio 接入

当前 MCP Server 使用 `stdio` 传输，不是 HTTP 服务，因此不建议做成一个后台常驻端口服务。  
推荐方式是：

1. 先用 `docker compose up -d --build` 把后端 API 跑起来
2. 再由 MCP 客户端直接启动：

```bash
./backend/scripts/docker-mcp-stdio.sh
```

脚本默认会：

- 如果存在 `.env` 或 `.env.deploy`，会把它们当作可选辅助输入
- 自动连接正在运行的 `backend` 或 `app` 容器
- 在容器内启动 `PptGenerationMcpServerApplication`
- 把 `PPT_MCP_* / GAME_MCP_* / ANIMATION_MCP_*` 变量注入给 MCP 进程

详细接入方式见：

- [mcp-docker.md](mcp-docker.md)

## 8. 真实验收最小路径

### 8.1 登录 bootstrap 管理员

```bash
curl -s -X POST http://127.0.0.1:8080/api/v1/sessions \
  -H 'Content-Type: application/json' \
  -d '{"username":"admin","password":"StrongPassword123!"}'
```

### 8.2 OSS 上传下载 smoke

1. 创建 project
2. 上传资料到 `POST /projects/{projectId}/materials`
3. 调 `GET /materials/{materialId}/access-link`
4. 通过 access-link 下载并验证对象存在

如果 `object-storage` 诊断不是 `READY`，先不要继续测这条链路。

### 8.3 PPTX 导出 smoke

1. 创建 `COURSEWARE` generation-job
2. 让 AI 生成或上传 `COURSEWARE_DECK_JSON` 到 `POST /generation-jobs/{generationJobId}/sources`
3. 轮询 `GET /generation-jobs/{generationJobId}`
4. 查询 `GET /generation-jobs/{generationJobId}/artifacts`
5. 获取 `GET /artifacts/{artifactId}/access-link`
6. 下载 PPTX，确认文件非空且文件头为 `PK`

如果 `ppt` 诊断不是 `READY`，先不要继续测这条链路。

### 8.4 音频转写 smoke

建议顺序：

1. 上传 `scripts/realtime-asr-test/known-good-zh.wav` 作为 material
2. 读取 material 详情中的 `storagePath`
3. 调 `POST /projects/{projectId}/transcription-jobs/from-audio`
4. 轮询 `GET /transcription-sessions/{id}`
5. 查 `GET /transcription-sessions/{id}/segments`

如果 `media` 诊断还提示缺 `asr-api-key` 或 `public-object-storage`，先不要继续测。

### 8.5 AI remote smoke

至少先满足：

- `GET /api/v1/system/diagnostics/ai` 返回 `READY` 或 `CONFIGURED`

其中：

- `READY`：说明 `/health` 正常
- `CONFIGURED`：说明远端可达，但远端未实现 `/health`，仍可继续做请求联调

## 9. 单镜像部署

如果你已经有外部 MySQL / Redis / Elasticsearch，也可以只部署应用镜像。

### 9.1 构建

```bash
cd Teaching Agent
docker build -t teaching-agent-backend:latest .
```

### 9.2 运行

```bash
docker run -d \
  --name teaching-agent-app \
  -p 8080:8080 \
  -e SPRING_PROFILES_ACTIVE=docker,deploy \
  -e DB_HOST=mysql \
  -e REDIS_HOST=redis \
  -e SEARCH_PROVIDER=stub \
  -v $(pwd)/config:/app/config:ro \
  teaching-agent-backend:latest
```

需要额外保证：

- `DB_HOST` 指向你的数据库
- `REDIS_HOST` 指向你的 Redis
- 如启用 Elasticsearch，额外设置 `SEARCH_PROVIDER=elasticsearch` 和 `ELASTICSEARCH_ENDPOINT`

## 10. 常见问题

### 10.1 为什么后端容器里没有 Node / Chromium

课件渲染已迁到独立的 pptmaster-service（Python），后端只通过 HTTP 调用它，不再需要 Node、Chromium 或 Playwright。

### 10.2 如果 `/system/diagnostics/object-storage` 是 `MISSING_CONFIGURATION`

说明容器能跑，但 `config/application-secrets.yml` 里 OSS 配置不完整。先补：

- `app.oss.endpoint`
- `app.oss.bucket`
- `app.oss.access-key-id`
- `app.oss.access-key-secret`

### 10.3 如果 `/system/diagnostics/ppt` 不是 `READY`

先确认 `pptmaster` 容器健康（`docker compose ps pptmaster`），并检查后端的 `PPTMASTER_BASE_URL` / `PPTMASTER_TOKEN` 与该服务一致。

### 10.4 Elasticsearch 为什么可能启动失败

部分 Linux 服务器需要先设置：

```bash
sudo sysctl -w vm.max_map_count=262144
```

否则 Elasticsearch 容器可能起不来。这属于宿主机内核参数问题，不是应用代码 bug。

## 11. 升级与回滚建议

升级前：

1. 备份数据库
2. 保留上一版镜像 tag
3. 检查 Flyway 策略
4. 先打 diagnostics 接口

回滚时：

1. 切回上一版镜像
2. 保持 `config/application-secrets.yml` 与 compose YAML 不变
3. 如果已发生 DB migration，先确认是否允许直接回滚代码版本
