# 真实部署说明

本文只覆盖“更接近真实部署版”的最小可上线能力，不讨论公开注册、复杂运维编排和大规模集群治理。
如果你接下来要做真实环境联调，建议和 [deploy-test-checklist.md](deploy-test-checklist.md) 配合使用。
如果你打算直接用容器部署，请先看 [docker.md](docker.md)。本文默认讨论“宿主机部署或容器外基础依赖已准备好”的场景；全 Docker 一键部署以 `docker.md` 为主。

## 1. profile 与 provider 边界

推荐按下面的边界使用配置：

| 场景 | 推荐 profile | 目标 |
| --- | --- | --- |
| 本地开发 | `local` | 保留 MySQL/Flyway，默认以 stub/provider-friendly 组合跑主链路 |
| 稳定演示 | `demo` | 固定 stub/provider-friendly 组合，避免外部依赖拖垮演示 |
| 预部署/部署验收 | `deploy` | 默认保持低内存 stub 组合；真实 provider 通过环境变量显式开启 |
| 生产环境 | `prod` | 与 `deploy` 同类，默认关闭 demo 账号和自动 Flyway repair |
| 全 Docker 部署 | `docker,deploy` 或 `docker,prod` | 在容器网络内运行，默认依赖 mysql/redis；Elasticsearch 按需启用 |

`local/demo` 与 `deploy/prod` 的关键差异：

| 能力 | local/demo 默认 | deploy/prod 默认 | 真实部署建议值 |
| --- | --- | --- | --- |
| object storage | `stub` | `stub` | `oss` |
| ai provider | `mock` | `mock` | `openai-compatible` 或 `remote` |
| courseware renderer | `stub` | `stub` | `pptmaster` |
| batch ASR | `stub` | `stub` | `funasr` |
| realtime ASR | `stub` | `stub` | `dashscope` |
| session store | `memory` | `redis` | `redis` |
| Flyway auto repair | 开启 | `deploy` 开启定向 repair，`prod` 关闭 | 按部署策略配置 |
| demo 用户 `teacher01` | 开启 | 关闭 | 关闭 |

## 2. OSS

真实对象存储通过 `app.providers.object-storage=oss` 启用，当前统一承接：

- material 原始文件
- fragment export 导出文件
- generation source
- generation artifact
- interactive resource file

必要环境变量：

```bash
export OBJECT_STORAGE_PROVIDER=oss
export OSS_ENDPOINT=oss-cn-hangzhou.aliyuncs.com
export OSS_PUBLIC_ENDPOINT=
export OSS_BUCKET=your-bucket
export OSS_ACCESS_KEY_ID=***
export OSS_ACCESS_KEY_SECRET=***
```

也可以把这些敏感项放到仓库根目录或 `config/` 目录下的 `application-secrets.yml`。项目已提供模板 [application-secrets.example.yml](../application-secrets.example.yml)，真实文件不会进入 git。

如果你要让前端对 `PPTX/DOCX` 走 Office 内嵌预览，再补一条：

- `OSS_PUBLIC_ENDPOINT` 为空时，系统默认直接使用 `OSS_ENDPOINT` 生成 `access-link`
- 如果后端上传/读写走的是内网 OSS endpoint 或 VPC 域名，务必把 `OSS_PUBLIC_ENDPOINT` 配成公网 endpoint 或自定义公网域名
- Office Online 无法访问 `127.0.0.1`、`localhost`、私网 IP 或内网域名

当前 access-link 语义不变，仍通过统一访问链接接口交付下载入口：

- `GET /materials/{materialId}/access-link`
- `GET /artifacts/{artifactId}/access-link`
- `GET /interactive-resource-files/{fileId}/access-link`
- `POST /projects/{projectId}/fragments/export` 返回导出文件的签名 `accessLink`

诊断接口：

- 当前安全边界下该接口允许匿名访问，适合部署前排障。
- `GET /api/v1/system/diagnostics/object-storage`
- `officePreviewReady=true` 代表当前 OSS access-link 已满足 Office 在线预览的最小公网前提

env-gated smoke test：

```bash
OSS_SMOKE_ENABLED=true \
OSS_ENDPOINT=... \
OSS_BUCKET=... \
OSS_ACCESS_KEY_ID=... \
OSS_ACCESS_KEY_SECRET=... \
./mvnw -q -Dtest=OssObjectStorageEnvSmokeTest test
```

该测试会做 `upload -> exists/head -> read -> sign get link`。

建议在 deploy 验收里额外补一条 fragment export 验证：

- 先完成 `material -> parse -> fragments`
- 再调用 `POST /api/v1/projects/{projectId}/fragments/export`
- 确认返回的 `accessLink` 为真实 OSS 签名 URL
- 下载并校验 txt/json 内容

## 3. pptmaster-service / PPTX

课件由独立的 Python 服务 pptmaster-service（仓库目录 `pptmaster-service/`）渲染：它按 Maynooth 浅蓝模板逐页检查 deck JSON，产出可编辑 PPTX（`COURSEWARE_PPTX`，主产物）和逐页 SVG（`COURSEWARE_SVG_PAGES`，网页预览）。后端不再需要 Node、Chromium 或 Playwright。

先启动 pptmaster-service（独立部署示例）：

```bash
cd pptmaster-service
cp .env.example .env   # 修改 PPTMASTER_TOKEN
docker compose up -d --build
```

在 `docker,deploy` profile 下，`courseware-renderer` 默认仍是 stub，方便低内存和无外部依赖验收。要启用真实 PPTX 导出，需要显式设置：

```bash
export COURSEWARE_RENDERER_PROVIDER=pptmaster
export PPTMASTER_BASE_URL=http://127.0.0.1:8097
export PPTMASTER_TOKEN=<与 pptmaster-service 一致>
```

可选覆盖：`PPTMASTER_CONNECT_TIMEOUT_MS`、`PPTMASTER_READ_TIMEOUT_MS`、`PPTMASTER_POLL_INTERVAL_MS`、`PPTMASTER_POLL_MAX_MS`。

检查方式：

- `GET /api/v1/system/capabilities`（`ppt` 字段）
- `GET /api/v1/system/diagnostics/ppt`（`status=READY` 且 `realPptxReady=true`）
- 当前安全边界下这两个接口允许匿名访问，适合部署前排障。

如果真实导出失败，系统会返回清晰错误，不会伪造空 PPTX。若配置了 fallback，则按现有格式回退策略继续尝试。

## 4. FFmpeg / ASR

最小真实链路建议先验收“音频文件转写”，再验收“视频抽音频 -> 转写”。

FFmpeg 最小环境：

```bash
export PARSE_ENGINE_PROVIDER=router
export FFMPEG_COMMAND=ffmpeg
```

批量 ASR 最小环境：

```bash
export ASR_PROVIDER=funasr
export ASR_API_KEY=***
export ASR_MODEL=fun-asr
export ASR_BASE_HTTP_URL=https://dashscope.aliyuncs.com/api/v1
```

同样可以放到 `application-secrets.yml`，避免把密钥暴露在启动命令历史里。

注意：当前批量 ASR 需要可对外访问的对象存储，因此 `OBJECT_STORAGE_PROVIDER` 不能是 `stub`。

实时 ASR 最小环境：

```bash
export ASR_REALTIME_ENABLED=true
export ASR_REALTIME_PROVIDER=dashscope
export ASR_REALTIME_API_KEY=***
export ASR_REALTIME_BASE_WS_URL=wss://dashscope.aliyuncs.com/api-ws/v1/inference
```

诊断接口：

- 当前安全边界下该接口允许匿名访问，适合部署前排障。
- `GET /api/v1/system/diagnostics/media`

env-gated smoke tests：

```bash
./mvnw -q -Dtest=SystemFfmpegRealEnvTest test
```

```bash
ASR_SMOKE_ENABLED=true \
OSS_ENDPOINT=... \
OSS_BUCKET=... \
OSS_ACCESS_KEY_ID=... \
OSS_ACCESS_KEY_SECRET=... \
ASR_API_KEY=... \
./mvnw -q -Dtest=FunAsrBatchEnvSmokeTest test
```

`SystemFfmpegRealEnvTest` 会在本机真实调用 `ffmpeg` 生成样例视频并完成抽音频/截帧。`FunAsrBatchEnvSmokeTest` 会上传样例音频到 OSS，并验证 transcript segments 非空。

## 5. 认证边界

当前系统已开放邮箱验证码注册接口，但 deploy/prod 仍建议保留 bootstrap 首账号初始化管理员。

适用前提：

- 系统既支持老师自助邮箱注册，也支持管理员初始化首批账号
- 真实部署优先保证 bootstrap 管理员、SMTP 发信和最小认证边界可用

deploy/prod 建议关闭 demo 账号，并在 `config/application-secrets.yml` 中配置 bootstrap 用户初始化首个管理员：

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
```

Docker 的 `deploy` / `prod` 组合下，demo 用户默认已经关闭。启动后如果 bootstrap 用户不存在，会自动写入 bcrypt 密码的首账号；已存在则不会重复创建。历史 demo 明文密码在首次成功登录后会自动升级为 bcrypt。

## 5.5 AI provider

当前仓库已经补齐 AI 同学对接预留层，但没有把 AI 算法硬编码到后端。

配置方式：

对于 MiniMax 这类 OpenAI 兼容接口，deploy / prod 推荐把下面内容写进 `config/application-secrets.yml`：

```yaml
app:
  ai:
    base-url: https://api.minimaxi.com/v1
    api-key: your-ai-api-key
    model: MiniMax-M2.5
    temperature: 0.0
    timeout-ms: 90000
    connect-timeout-ms: 10000
    read-timeout-ms: 90000
```

`docker,deploy` profile 为了低内存和无外部依赖验收，默认仍是 `AI_PROVIDER=mock`。真实接入 MiniMax/OpenAI 兼容接口时，把 `AI_PROVIDER=openai-compatible` 写进 `.env` 或 compose 环境，并在 `config/application-secrets.yml` 补齐 `app.ai.*`。只有当你接的是项目自定义 AI 网关，并且远端实现了 `/health`、`/courseware`、`/interactive` 这些契约端点时，才应改成：

```bash
export AI_PROVIDER=remote
export AI_BASE_URL=https://ai.example.com
export AI_API_KEY=***
```

本地 / 演示环境建议继续使用：

```bash
export AI_PROVIDER=mock
```

诊断接口：

- `GET /api/v1/system/diagnostics/ai`

诊断状态：

- `MOCK`
- `MISSING_CONFIGURATION`
- `CONFIGURED`
- `READY`
- `UNREACHABLE`
- `TIMEOUT`
- `INVALID_RESPONSE`

`remote` provider 调用约定：

- `POST {AI_BASE_URL}/courseware`
- `POST {AI_BASE_URL}/interactive`
- `GET {AI_BASE_URL}/health`

后端会自动发送：

- `Authorization: Bearer {AI_API_KEY}`
- `Content-Type: application/json`
- `X-Trace-Id` / `X-Request-Id`

契约文档：

- [ai-integration-contract.md](ai-integration-contract.md)

remote smoke tests：

```bash
./mvnw -q -Dtest=RemoteAiGenerationProviderSuccessTest,RemoteAiGenerationProviderErrorTest,AiGenerationOrchestratorRemoteIntegrationTest,SystemDiagnosticsAiTest test
```

deploy / prod 联调前检查：

1. MiniMax 直连时使用 `AI_PROVIDER=openai-compatible`
2. `AI_BASE_URL`、`AI_API_KEY`、`AI_MODEL` 已配置
3. `GET /api/v1/system/diagnostics/ai` 至少不是 `MISSING_CONFIGURATION`
4. 如果使用 `remote` provider，再额外确认 `GET {AI_BASE_URL}/health` 可返回 JSON
5. 再继续 courseware 的最小联调

## 6. Flyway

当前策略分成两层：

- `local/demo/dev`：默认允许 `app.flyway.auto-repair-enabled=true`
- `deploy`：默认允许对已知 legacy checksum 漂移版本做定向 auto-repair
- `prod`：默认 `false`

相关变量：

```bash
export FLYWAY_AUTO_REPAIR_ENABLED=true
export FLYWAY_AUTO_REPAIR_VERSIONS=6,7,10,11,12,13,14
```

建议：

- 干净库：直接 `validate + migrate`
- `deploy` 老历史库验收：可使用默认定向 repair
- `prod` 老历史库：先备份，再在独立环境执行 `flyway info` / `validate`，只在确认 checksum 漂移是历史可接受变更时，才临时开启 repair
- 生产启动默认不要静默 repair

## 7. 部署前检查清单

至少完成下面检查：

1. `./mvnw -q -DskipTests compile`
2. `GET /api/v1/system/diagnostics/ppt`
3. `GET /api/v1/system/diagnostics/object-storage`
4. `GET /api/v1/system/diagnostics/media`
5. `GET /api/v1/system/diagnostics/ai`
6. 用 bootstrap 账号完成一次 `POST /sessions` 登录
7. 用真实 OSS 完成一次 material 或 artifact access-link 验收
8. 用真实 pptmaster-service 完成一次 `COURSEWARE_DECK_JSON -> COURSEWARE_PPTX`
9. 用真实 Fun-ASR 完成一次音频文件转写

## 8. 建议的真实部署验收顺序

1. 先在 `deploy` profile 下完成对象存储、pptmaster-service、FFmpeg、ASR 的诊断检查。
2. 先打通 OSS，再做 PPTX 导出，因为 artifact 交付要落到统一存储。
3. 然后做音频文件转写；视频抽音频放在批量 ASR 成功之后验收。
4. 最后再接入 Redis/Elasticsearch 等部署配套能力。

## 9. Docker / Docker Compose

如果你要一键部署：

- 本地快速演示：使用根目录 [docker-compose.yml](../../docker-compose.yml)
- 真实 deploy / 服务器验收：使用根目录 [docker-compose.yml](../../docker-compose.yml)

详细步骤见：

- [docker.md](docker.md)
