# 本地联调与演示快速入门

本文覆盖当前仓库已经稳定可演示的主链路，以及 local/demo 与 deploy/prod 最容易踩坑的配置点。
真实部署联调建议直接看 [deploy-test-checklist.md](../docs/deploy-test-checklist.md)。

## 0. 本地真实 provider 启动方式

如果你现在本地联调也需要真实调用外部服务，优先使用：

```bash
./scripts/start-local-real.sh
```

默认会启用：

- `OBJECT_STORAGE_PROVIDER=oss`
- `SEARCH_PROVIDER=elasticsearch`
- `PARSE_ENGINE_PROVIDER=router`
- `PDF_EXTRACTOR_PROVIDER=pdfbox`
- `AI_PROVIDER=openai-compatible`
- `COURSEWARE_RENDERER_PROVIDER=pptmaster`
- `PPTMASTER_BASE_URL` / `PPTMASTER_TOKEN`
- `ASR_PROVIDER=funasr`
- `ASR_REALTIME_PROVIDER=dashscope`
- `SESSION_STORE=redis`

如果从仓库根目录拉起前后端，使用：

```bash
../start-local-real.sh
```

注意：

- 需要先准备 `application-secrets.yml`，至少补齐 `app.oss.*`、`app.ai.*`、`app.asr.*`
- 如果你要让前端直接预览 `PPTX/DOCX`，请额外确认 `app.oss.public-endpoint` 为空时 `app.oss.endpoint` 本身就是公网域名；否则补 `app.oss.public-endpoint`
- `./mvnw spring-boot:run` 现在默认也会启用 `local,local-real`
- `Elasticsearch` 未启动时，检索能力会降级，诊断接口会显示 `DEGRADED` 或 `MISSING_DEPENDENCIES`

## 1. 最稳的 demo 启动方式

推荐直接使用仓库脚本，而不是手工拼环境变量：

```bash
./scripts/start-demo.sh
```

该脚本会固定到 demo profile，并默认切到 stub/provider-friendly 组合：

- `OBJECT_STORAGE_PROVIDER=stub`
- `SEARCH_PROVIDER=stub`
- `PARSE_ENGINE_PROVIDER=stub`
- `PDF_EXTRACTOR_PROVIDER=stub`
- `GENERATION_ENGINE_PROVIDER=stub`
- `COURSEWARE_RENDERER_PROVIDER=stub`
- `SESSION_STORE=memory`

注意：demo 模式不会跳过数据库/Flyway；启动前仍需保证当前 `DB_URL/DB_HOST/DB_PORT/DB_NAME` 可连接。

最小自检：

```bash
./scripts/demo-smoke.sh
```

固定演示样本：

- `docs/demo-samples/fragment-demo.pdf`
- `docs/demo-samples/courseware.md`
- `docs/demo-samples/h5p-resource.json`
- `docs/demo-samples/rive-resource.json`

## 2. 登录与账号边界

- 当前支持邮箱验证码注册，注册成功后会直接返回登录会话。
- 发注册验证码：`POST /users/register/email-verification-codes`
- 注册接口：`POST /users/register`
- 登录接口：`POST /sessions`
- 登录主字段：`email`
- 为兼容旧 demo/脚本，`username` 仍可作为 `email` 的别名继续使用。
- 演示账号：
  - 用户名：`teacher01`
  - 邮箱：`teacher01@example.com`
  - 密码：`123456`
- 登录接口：`POST /sessions`
- refresh 接口：
  - 兼容旧风格：`POST /session-tokens`
  - 前端友好别名：`POST /sessions/refresh`
- 当前用户：`GET /users/me`
- 组织列表：`GET /organizations`
- 创建组织：`POST /organizations`
- 组织成员列表：`GET /organizations/{organizationId}/members`
- 添加组织成员：`POST /organizations/{organizationId}/members`
- 当前会话注销：`DELETE /sessions/current`

当前固定演示账号来自数据库初始化 migration：

- `V1__init_schema.sql` 已写入 `teacher01`

真实部署建议：

- `deploy/prod` 下默认关闭 demo 用户：`AUTH_DEMO_USER_ENABLED=false`
- 保留 bootstrap 首账号初始化管理员，用于首个后台管理员落库：
- OSS / ASR 密钥建议写入仓库根目录或 `config/` 目录下的 `application-secrets.yml`，不要直接提交到 `application-prod.yml`

共享知识库边界：

- `project.visibility=PRIVATE`：仅所有者可读写
- `project.visibility=SHARED`：必须绑定 `organizationId`，只在当前组织内共享
- 组织成员角色：`OWNER`、`ADMIN`、`EDITOR`、`VIEWER`
- `OWNER` / `ADMIN`：可管理组织成员，也可写共享知识库
- `EDITOR`：不可管理成员，但可写共享知识库
- `VIEWER`：只能读共享知识库，不能修改项目、资料、解析、生成、转写、互动资源
- 典型场景：先创建一个 `TEACHING_GROUP` 组织“某某中学高一备课组”，再在该组织下创建 `SHARED` 知识库

在 `application-secrets.yml` 中配置：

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

典型组内共享流程：

1. 组长创建组织：`POST /organizations`
2. 通过邮箱把老师加入组织：`POST /organizations/{organizationId}/members`
3. 创建共享知识库时传 `organizationId + visibility=SHARED`
4. 组内 `VIEWER` 可读，`EDITOR/ADMIN/OWNER` 可共建

## 3. Material 上传

- 上传接口：`POST /projects/{projectId}/materials`
- 请求类型：`multipart/form-data`
- 必填字段：
  - `file`
- 可选字段：
  - `title`
  - `description`
  - `language`
  - `versionLabel`
  - `tags`
  - `sourceType`
  - `materialType`
- 当前 `sourceType` 仅支持 `UPLOAD`
- `materialType` 合法值：`PDF`、`DOCX`、`PPTX`、`IMAGE`、`AUDIO`、`VIDEO`
- 文件大小上限：100MB
- 资料访问入口：`GET /materials/{materialId}/access-link`

常见失败原因：

- `file` 为空
- `fileName` 为空
- `materialType` 非法
- `sourceType` 不是 `UPLOAD`

## 4. Parse -> Fragment

- 创建解析任务：`POST /projects/{projectId}/parse-jobs`
- 最少需要：
  - `materialIds`
- stub/mock 本地演示模式下，parse job 现在会自动从 `PENDING/RUNNING` 推进到 `SUCCEEDED`
- stub 模式会写入最小可演示 fragment，便于后续检索与 generation sourceSelection 演示

fragment 查询接口：

- `GET /projects/{projectId}/fragments`
- 支持参数：
  - `keyword`
  - `materialId`
  - `fragmentType`
  - `anchorType`
  - `page`
  - `pageSize`
  - `sortDirection`

## 5. Generation 与 sourceSelection

创建 generation job：

- `POST /projects/{projectId}/generation-jobs`

`sourceSelection` 当前支持：

- `materialIds`
- `fragmentIds`
- `transcriptionSessionIds`
- `transcriptSegmentIds`
- `keyword`
- `includeTranscript`
- `includeReferenceMaterial`
- `mode`

建议使用方式：

- 显式选片段：直接传 `fragmentIds`
- 在资料范围内召回片段：传 `materialIds + keyword`
- 如果需要转写内容并入输入：传 `transcriptionSessionIds` 或 `transcriptSegmentIds`

如果 `sourceSelection` 为空，或者解析后没有任何有效来源，接口会返回 `422`。

错误优先级说明：

- 请求体本身缺字段，例如缺少 `sourceSelection`，会先返回 `422`
- 只有当请求体结构合法时，`projectId` 不存在才会返回 `404`
- 演示和联调时请不要把“无效 body + 不存在 project”混在一起判断

generation source 上传：

- `POST /generation-jobs/{generationJobId}/sources`
- 常见 `sourceType`：
  - 课件：`COURSEWARE_DECK_JSON`
  - 额外模板或资产：`COURSEWARE_OUTLINE_JSON`、`TEMPLATE_ASSET_ZIP`

建议匹配关系：

- `outputType=COURSEWARE`：优先上传 `COURSEWARE_DECK_JSON`

artifact 获取：

- 列表：`GET /generation-jobs/{generationJobId}/artifacts`
- 访问入口：`GET /artifacts/{artifactId}/access-link`

最小演示顺序建议：

1. 登录 `POST /sessions`
2. 创建项目 `POST /projects`
3. 上传 `docs/demo-samples/fragment-demo.pdf`
4. 创建 parse job 并查询 fragments
5. 创建 generation job，`sourceSelection` 先用 `{"mode":"UPLOAD"}` 或 `materialIds + keyword`
6. 上传 `COURSEWARE_DECK_JSON` source（课件 deck JSON）
7. 查询 artifact 列表并拿 `access-link`

## 6. Interactive Resource

interactive 当前仍然是资源管理与交付模块，不是 H5P/Rive 运行时。

关键字段语义：

- `launchUrl`：正式访问入口
- `previewUrl`：预览入口，不等同于正式启动
- `access-link`：后端统一交付出来的正式访问链接

当前访问优先级：

1. ACTIVE 资源的托管 `PRIMARY` 文件
2. `launchUrl`
3. 兼容历史数据的 `accessUrl`
4. 如果都不存在，则返回清晰冲突错误

预览能力：

- 优先托管 `PREVIEW` 文件
- 其次 `previewUrl`
- 如果没有真实预览入口，前端应按 `preview-config` 显示封面或禁用嵌入预览

固定演示样本：

- H5P：`docs/demo-samples/h5p-resource.json`
- Rive：`docs/demo-samples/rive-resource.json`

## 7. pptmaster-service 本地环境

如果要启用真实 PPTX 渲染，而不是 stub，需要先启动 pptmaster-service（仓库目录 `pptmaster-service/`，`docker compose up -d --build`，默认监听 `127.0.0.1:8097`），并设置：

- `COURSEWARE_RENDERER_PROVIDER=pptmaster`
- `PPTMASTER_BASE_URL`（默认 `http://localhost:8097`）
- `PPTMASTER_TOKEN`（与服务端 `.env` 中的 `PPTMASTER_TOKEN` 一致）

仓库当前默认配置读取 `app.pptmaster.base-url`、`token`、`connect-timeout-ms`、`read-timeout-ms`、`poll-interval-ms`、`poll-max-ms`。后端不需要 Node、Chromium 或 Playwright。

服务启动后可直接看：

- `GET /api/v1/system/capabilities`
- `GET /api/v1/system/diagnostics/ppt`
- `GET /api/v1/system/diagnostics/ai`

诊断重点包括：

- `status`：`STUB` / `READY` / `MISSING_DEPENDENCIES`
- `realPptxReady`：pptmaster-service 是否可用
- `pptmasterBaseUrl` / `pptmasterVersion`
- `recommendation`：当前后端是 stub 课件模式，还是 real pptmaster 配置

如果诊断结果不是 `READY`，建议继续沿用 demo stub 模式（只生成纯文字 SVG 预览），而不是现场强行导出 PPTX。

## 7. 最小 curl 演示片段

```bash
BASE_URL=http://127.0.0.1:8080/api/v1

LOGIN_RESPONSE=$(curl -s -X POST "$BASE_URL/sessions" \
  -H 'Content-Type: application/json' \
  -d '{"username":"teacher01","password":"123456"}')
ACCESS_TOKEN=$(python3 -c 'import json,sys; print(json.load(sys.stdin)["data"]["accessToken"])' <<<"$LOGIN_RESPONSE")

curl -s "$BASE_URL/system/capabilities"
curl -s "$BASE_URL/system/diagnostics/ppt"
curl -s "$BASE_URL/system/diagnostics/object-storage"
curl -s "$BASE_URL/system/diagnostics/media"
curl -s "$BASE_URL/system/diagnostics/ai"
curl -s "$BASE_URL/users/me" -H "Authorization: Bearer $ACCESS_TOKEN"
curl -s -X POST "$BASE_URL/projects" \
  -H 'Content-Type: application/json' \
  -H "Authorization: Bearer $ACCESS_TOKEN" \
  -d '{"name":"演示项目","subject":"语文"}'
```

## 8. 真实部署能力现状

- Real OSS：已保留在统一 storage abstraction 下，可通过 `OBJECT_STORAGE_PROVIDER=oss` 接入真实 bucket。
- Real PPTX：已支持经 pptmaster-service 导出可编辑 PPTX 与逐页 SVG，并提供接口诊断。
- Real FFmpeg / ASR：已保留 stub 与 real provider 双轨，真实批量 ASR 依赖 OSS 与 API key。
- AI integration：已补齐 mock / remote provider、真实 HTTP remote 调用、统一 DTO、契约文档与样例 JSON，供 AI 同学按协议接入。
- Flyway：已区分 local/demo、deploy 与 prod 的 auto-repair 策略；其中 deploy 默认允许对已知 legacy checksum 漂移版本做定向 repair。
- 注册：仍有意后置，当前采用 demo 账号或 bootstrap 首账号方式。

真实 bucket / pptmaster-service / ASR key 是否真正可用，仍需按 [docs/deploy.md](../docs/deploy.md) 的 smoke test 与部署验收清单逐项验证。

## 9. 如何开启 remote AI 联调

最小步骤：

1. 配置 `AI_PROVIDER=remote`
2. 配置 `AI_BASE_URL`
3. 配置 `AI_API_KEY`
4. 启动后端
5. 先检查 `GET /api/v1/system/diagnostics/ai`
6. diagnostics 为 `READY` 或 `CONFIGURED` 后，再继续做 courseware 联调

最小示例：

```bash
export AI_PROVIDER=remote
export AI_BASE_URL=https://ai.example.com
export AI_API_KEY=***

./mvnw spring-boot:run
curl -s http://127.0.0.1:8080/api/v1/system/diagnostics/ai
```

如果你要先验证仓库内的 remote 联调测试，而不是直接调真实 AI 服务：

```bash
./mvnw -q -Dtest=RemoteAiGenerationProviderSuccessTest,RemoteAiGenerationProviderErrorTest,AiGenerationOrchestratorRemoteIntegrationTest,SystemDiagnosticsAiTest test
```
