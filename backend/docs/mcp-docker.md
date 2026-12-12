# MCP Docker 部署与接入

本文只覆盖新增的 MCP 能力如何在现有 Docker 部署基础上落地，不重复介绍 MySQL / Redis / Elasticsearch / OSS / pptmaster-service 的基础部署。  
如果你还没有把后端 API 跑起来，先看 [docker.md](../docs/docker.md)。
如果你要给 AI 客户端或 Agent 提供对接说明，再看 [mcp-ai-integration.md](../docs/mcp-ai-integration.md)。

## 1. 当前部署边界

当前仓库里的 MCP Server 是：

- 基于 Spring AI MCP Server
- 传输方式为 `stdio`
- 入口类为 `com.teachingagent.mcp.ppt.PptGenerationMcpServerApplication`

这意味着：

- 后端 API 适合通过 `docker compose up -d` 常驻运行
- MCP Server 不适合做成一个单独对外暴露端口的 HTTP 服务
- 正确接入方式是在同一台机器上，由 MCP 客户端直接启动一个 `stdio` 进程
- 如果你的 MCP 客户端和 Docker 引擎不在同一台机器上，当前实现不能直接远程接入

## 2. 推荐拓扑

推荐把部署拆成两层：

1. 用 Docker Compose 常驻部署后端 API、MySQL、Redis、Elasticsearch
2. 用本仓库脚本在需要时启动 MCP stdio 进程，并把它接到正在运行的 `app` 容器

关系如下：

```text
MCP Client
   │
   │ stdio
   ▼
scripts/docker-mcp-stdio.sh
   │
   │ docker compose exec -T app ...
   ▼
app container 内的 MCP 进程
   │
   │ HTTP
   ▼
http://127.0.0.1:8080/api/v1
```

这里的关键点是：

- MCP 进程运行在 `app` 容器内部
- MCP 进程访问后端 API 时，默认走容器内回环地址 `http://127.0.0.1:8080/api/v1`
- 不需要额外开放一个 MCP TCP 端口

## 3. 部署步骤

### 3.1 先启动后端 API

```bash
mkdir -p config
cp application-secrets.example.yml config/application-secrets.yml
# 如需修改 profile、provider、端口、镜像或数据库参数，优先维护 docker-compose*.yml
docker compose up -d --build
./scripts/docker-smoke.sh
```

如果你走更偏生产的覆盖层：

```bash
mkdir -p config
cp application-secrets.example.yml config/application-secrets.yml
docker compose -f docker-compose.yml -f docker-compose.deploy.yml up -d --build
```

### 3.2 准备 MCP 配置

项目原始结构更偏向 YAML 统一配置，因此推荐这样理解：

- Docker 部署参数优先维护在 `docker-compose*.yml`
- Spring Boot 敏感配置优先维护在 `config/application-secrets.yml`
- MCP 的默认值保留在 `application-mcp.yml`
- `.env.docker.example` / `.env.deploy.example` 只是可选模板，不是唯一入口

MCP 相关参数主要包括：

- `PPT_MCP_BACKEND_BASE_URL`
- `PPT_MCP_CONNECT_TIMEOUT`
- `PPT_MCP_READ_TIMEOUT`
- `PPT_MCP_MAX_SOURCE_BYTES`
- `PPT_MCP_ARTIFACT_PAGE_SIZE`
- `PPT_MCP_BEARER_ENABLED`
- `PPT_MCP_BEARER_TOKEN`
- `GAME_MCP_MAX_SPEC_BYTES`
- `ANIMATION_MCP_MAX_SPEC_BYTES`

默认值适合“在 `app` 容器内部执行 MCP 进程”的场景：

```bash
PPT_MCP_BACKEND_BASE_URL=http://127.0.0.1:8080/api/v1
```

如果后端 API 需要登录态，建议把 `PPT_MCP_BEARER_ENABLED=true`，并提供一个可用的访问 token。

如果你希望继续保持“全部写进 YAML”的习惯，也可以把这些参数收口到：

- `config/application-secrets.yml`

示例见：

- [application-secrets.example.yml](../application-secrets.example.yml)
- [mcp-ai-integration.md](../docs/mcp-ai-integration.md)

### 3.3 启动 MCP stdio 进程

推荐直接使用仓库脚本：

```bash
./scripts/docker-mcp-stdio.sh
```

这个脚本会：

- 如果存在 `.env` 或 `.env.deploy`，会把它们当作可选辅助输入
- 检查 `docker compose` 的 `app` 服务是否已启动
- 在 `app` 容器内启动 MCP stdio 进程
- 自动注入 `PPT_MCP_* / GAME_MCP_* / ANIMATION_MCP_*` 变量

如果你使用的是额外的变量文件：

```bash
MCP_ENV_FILE=/absolute/path/to/.env.deploy ./scripts/docker-mcp-stdio.sh
```

如果你的 compose 服务名不是 `app`：

```bash
MCP_COMPOSE_SERVICE=my-app ./scripts/docker-mcp-stdio.sh
```

## 4. 直接命令版本

如果你不想用脚本，等价命令如下：

```bash
docker compose exec -T \
  -e PPT_MCP_BACKEND_BASE_URL=http://127.0.0.1:8080/api/v1 \
  -e PPT_MCP_BEARER_ENABLED=false \
  app \
  java \
    -Dloader.main=com.teachingagent.mcp.ppt.PptGenerationMcpServerApplication \
    -cp /app/app.jar \
    org.springframework.boot.loader.launch.PropertiesLauncher \
    --logging.level.root=WARN
```

如果需要 Bearer Token：

```bash
docker compose exec -T \
  -e PPT_MCP_BACKEND_BASE_URL=http://127.0.0.1:8080/api/v1 \
  -e PPT_MCP_BEARER_ENABLED=true \
  -e PPT_MCP_BEARER_TOKEN=your-access-token \
  app \
  java \
    -Dloader.main=com.teachingagent.mcp.ppt.PptGenerationMcpServerApplication \
    -cp /app/app.jar \
    org.springframework.boot.loader.launch.PropertiesLauncher \
    --logging.level.root=WARN
```

## 5. MCP 客户端配置示例

如果你的 MCP 客户端支持通过本地命令拉起 stdio server，推荐把命令指向脚本：

```json
{
  "mcpServers": {
    "teaching-agent-generation": {
      "command": "/absolute/path/to/backend/scripts/docker-mcp-stdio.sh",
      "cwd": "/absolute/path/to/backend"
    }
  }
}
```

如果你的客户端支持环境变量，也可以显式传入：

```json
{
  "mcpServers": {
    "teaching-agent-generation": {
      "command": "/absolute/path/to/backend/scripts/docker-mcp-stdio.sh",
      "cwd": "/absolute/path/to/backend",
      "env": {
        "MCP_ENV_FILE": "/absolute/path/to/backend/.env.deploy",
        "PPT_MCP_BEARER_ENABLED": "true",
        "PPT_MCP_BEARER_TOKEN": "replace-with-access-token"
      }
    }
  }
}
```

完整示例文件：

- [mcp-client-config.example.json](../docs/examples/mcp-client-config.example.json)

## 6. 当前 MCP 工具范围

当前 Docker 下接入的 MCP 工具包括：

- PPT：`create_ppt_generation_job`、`upload_ppt_markdown_source`、`get_generation_job_status`、`get_ppt_artifacts`、`get_ppt_download_url`
- 游戏：`create_game_job`、`upload_game_spec`、`get_game_status`、`get_game_artifacts`、`get_game_download_url`
- 动画：`create_animation_job`、`upload_animation_spec`、`get_animation_status`、`get_animation_artifacts`、`get_animation_download_url`

其中游戏和动画的下载链接工具是本次新增能力。

## 7. Bearer Token 建议

如果你在真实部署里关闭了 demo 用户，并启用了 bootstrap 管理员，推荐先登录拿到 access token，再把它提供给 MCP：

```bash
curl -s -X POST http://127.0.0.1:8080/api/v1/sessions \
  -H 'Content-Type: application/json' \
  -d '{"username":"admin","password":"StrongPassword123!"}'
```

拿到 `data.accessToken` 后：

```bash
export PPT_MCP_BEARER_ENABLED=true
export PPT_MCP_BEARER_TOKEN=replace-with-access-token
./scripts/docker-mcp-stdio.sh
```

如果 token 失效，MCP 工具调用会返回后端 `401` 错误。

## 8. 验收建议

最小验收顺序：

1. `docker compose up -d --build`
2. `./scripts/docker-smoke.sh`
3. 配置 MCP 客户端使用 `scripts/docker-mcp-stdio.sh`
4. 让客户端执行 `list tools`
5. 确认工具列表里出现 `get_game_download_url` 和 `get_animation_download_url`
6. 分别完成一次游戏和动画的 `create -> upload -> status -> artifacts -> download_url`

如果只看服务端日志，可以额外执行：

```bash
docker compose logs -f app
```

## 9. 常见问题

### 9.1 为什么不直接做成 `docker compose up -d mcp`？

因为当前 MCP Server 是 `stdio` 传输，不是 HTTP/SSE 服务。  
后台常驻一个脱离客户端 stdin/stdout 的 `stdio` 进程没有实际意义。

### 9.2 为什么脚本默认复用 `app` 容器？

这样做的好处是：

- 不需要单独构建第二份镜像
- MCP 和后端 API 共用同一份 jar 与配置目录
- `PPT_MCP_BACKEND_BASE_URL` 可以稳定写成 `http://127.0.0.1:8080/api/v1`

### 9.3 客户端在另一台机器上怎么办？

当前实现不适合直接跨机器远程接入。  
如果未来要支持远程 MCP，需要新增 HTTP/SSE/streamable-http 传输层，而不是继续沿用现在的 `stdio` 形态。
