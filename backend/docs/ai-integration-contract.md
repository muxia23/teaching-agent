# AI 对接详细规范

本文档是当前仓库的 AI 对接主规范。内容以当前代码实现为准，目标是让 AI 同学、后端同学和测试同学基于同一份文档完成联调、配置、诊断和验收。

## 1. 总体边界说明

### 1.1 AI 同学负责什么

AI 同学负责：

- 意图理解
- Query Rewrite
- RAG 检索与排序效果
- courseware 内容生成
- interactive resource 内容生成

### 1.2 后端负责什么

后端负责：

- 接收前端原始 `instruction` 并转发到 AI 理解接口
- `project / material / parse / fragment / transcription / generation / artifact / interactive` 主链路
- `sourceSelection` 解析
- generation 输入上下文组装
- provider 选择
- 调用 AI 服务
- 将 AI 返回结果转换成当前后端可消费的 source / draft
- 将 source / draft 接到现有 Word / PPT / interactive 交付链路

### 1.3 这轮联调的目标

这轮联调的目标是：

- 让前端可以通过 `POST /api/v1/ai/understand` 把自然语言指令转发给 AI
- 让后端能在 `mock` 与 `remote` 两种 provider 间切换
- 让 AI 同学只需要提供 `AI_BASE_URL`、`AI_API_KEY` 和约定接口即可接入
- 让后端继续复用现有 `课件大纲 -> 逐页槽位 JSON (COURSEWARE_DECK_JSON) -> pptmaster-service -> PPTX/SVG`、`InteractiveResourceCreateRequest` 链路

### 1.4 后端为什么不直接做 AI 算法

当前系统明确把 AI 算法能力放在外部 AI 服务，不放在后端内部。原因是：

- 算法、Prompt、RAG 和模型选择属于 AI 同学的职责边界
- 后端需要保持工程主链路稳定，不把算法逻辑耦合进业务服务
- 这样可以保留 `mock` 联调能力，并允许 `remote` 独立迭代

### 1.5 mock 与 remote 的区别

`mock`：

- 只用于本地开发、契约联调和 smoke test
- 返回固定但结构完整的 HTML / Markdown / interactive metadata
- 不访问远程 AI 服务

`remote`：

- 用于 deploy / prod 风格联调
- 会真实调用外部 AI 服务
- 配置缺失、网络不可达、超时或响应非法时会返回明确错误，不会假装成功

### 1.6 fragment 导出文件如何给 AI 使用

当前后端已经提供 fragments 导出能力，供 AI 同学直接消费解析后的资料文本：

- 接口：`POST /api/v1/projects/{projectId}/fragments/export`
- 格式：`txt` 或 `json`
- 返回：对象存储签名链接 `accessLink`
- 过期：默认 `6 小时`

真实项目联调时的要求：

- 不再以 mock object storage 下载链路作为验收标准
- `deploy/prod` 环境下，`accessLink` 应由真实 OSS 返回
- 联调前先确认 `/api/v1/system/diagnostics/object-storage` 为 `READY`

推荐使用方式：

- 需要保留资料分组和自然文本阅读体验时，使用 `txt`
- 需要做结构化处理、精确引用 fragmentId 或按 anchor 回溯时，使用 `json`
- AI 侧拿到 `accessLink` 后直接下载文件即可，不需要再逐条调用 fragment 列表接口

接口细节见：

- [Fragment Export API](../docs/api/fragment-export.md)

## 2. Provider 模式说明

### 2.1 配置项

当前 provider 切换配置：

```yaml
app:
  providers:
    ai: mock | remote
  ai:
    base-url: https://ai.example.com
    api-key: your-ai-api-key
    timeout-ms: 30000
    connect-timeout-ms: 5000
    read-timeout-ms: 30000
```

对应环境变量：

- `AI_PROVIDER`
- `AI_BASE_URL`
- `AI_API_KEY`
- `AI_TIMEOUT_MS`
- `AI_CONNECT_TIMEOUT_MS`
- `AI_READ_TIMEOUT_MS`

### 2.2 各 profile 默认值

| 场景 | 默认 provider | 说明 |
| --- | --- | --- |
| `local` | `mock` | 本地开发与功能验证 |
| `demo` | `mock` | 演示环境，避免外部依赖影响演示 |
| `deploy` | `remote` | 预部署 / 联调环境 |
| `prod` | `remote` | 生产环境 |

### 2.3 provider 切换后的系统行为

| provider | 后端行为 |
| --- | --- |
| `mock` | `AiProviderRouter` 选择 `MockAiGenerationProvider`，直接返回 mock HTML / Markdown / metadata |
| `remote` | `AiProviderRouter` 选择 `RemoteAiGenerationProvider`，向 `AI_BASE_URL` 发起真实 HTTP 调用 |

### 2.4 `/system/diagnostics/ai` 状态说明

接口：

- `GET /api/v1/system/diagnostics/ai`

状态含义：

| 状态 | 含义 | 处理建议 |
| --- | --- | --- |
| `MOCK` | 当前走 mock provider | 只适合本地契约联调，不是正式 remote 联调 |
| `MISSING_CONFIGURATION` | 已选择 remote，但 `AI_BASE_URL` 或 `AI_API_KEY` 缺失 | 先补配置，再联调 |
| `CONFIGURED` | remote 配置完整，但远端未实现 `/health` | 可以继续做请求级联调，但 diagnostics 不能显示 READY |
| `READY` | remote `/health` 返回合法 JSON | 可继续做 courseware / interactive 联调 |
| `UNREACHABLE` | 远端不可达或 `/health` 返回异常 HTTP | 检查网络、域名、端口、服务状态 |
| `TIMEOUT` | 远端健康探针超时 | 检查超时设置、网络和远端处理时长 |
| `INVALID_RESPONSE` | `/health` 返回空响应或非法 JSON | 修正远端响应格式 |

## 3. 远程 AI 服务最小接入要求

### 3.1 基础配置

远程联调最小配置：

```bash
export AI_PROVIDER=remote
export AI_BASE_URL=https://ai.example.com
export AI_API_KEY=***
export AI_TIMEOUT_MS=30000
export AI_CONNECT_TIMEOUT_MS=5000
export AI_READ_TIMEOUT_MS=30000
```

### 3.2 接口清单

远端 AI 服务当前必须提供：

| 方法 | 路径 | 用途 |
| --- | --- | --- |
| `GET` | `/health` | 远端健康探针 |
| `POST` | `/understand` | 理解前端原始 instruction，返回结构化参数 |
| `POST` | `/slide-outline` | 生成课件大纲 JSON |
| `POST` | `/slide-content` | 按大纲逐页生成槽位 JSON |
| `POST` | `/semester-plan` | 解析老师导入的学期目标，或批量起草每周课件提纲 |
| `POST` | `/interactive` | 生成 interactive resource payload |

后端最终调用的是：

- `GET {AI_BASE_URL}/health`
- `POST {AI_BASE_URL}/understand`
- `POST {AI_BASE_URL}/slide-outline`
- `POST {AI_BASE_URL}/slide-content`
- `POST {AI_BASE_URL}/semester-plan`
- `POST {AI_BASE_URL}/interactive`

`/semester-plan` 接收 `courseName`、`semester`、`sourceText`、`confirmedGoals` 和 `weekCount`。解析阶段的 `confirmedGoals` 为空，返回的 `plan` 含 `objectives` 与老师原文已有的 `weeks`。批量起草阶段使用确认后的目标，返回包含全部周次的 `plan.weeks`，每项含 `week`、`topic` 和 `outline`。响应包装与示例见 [学期目标提示词](../src/main/resources/ai-generation/prompts/semester-goals-prompt.md)和[周提纲提示词](../src/main/resources/ai-generation/prompts/semester-outlines-prompt.md)。

### 3.3 请求头与鉴权

当前实现会自动发送：

| 请求头 | 是否必发 | 说明 |
| --- | --- | --- |
| `Authorization: Bearer {AI_API_KEY}` | 是 | 远端鉴权头 |
| `Content-Type: application/json` | `POST` 时是 | 请求体 JSON |
| `Accept: application/json` | 是 | 响应体必须是 JSON |
| `X-Trace-Id` | 有 traceId 时发送 | 便于链路追踪 |
| `X-Request-Id` | 有 traceId 时发送 | 与 `X-Trace-Id` 一致 |

### 3.4 返回体要求

| 接口 | 返回体要求 |
| --- | --- |
| `GET /health` | 应当返回 `200 + JSON`；如果没有该接口，diagnostics 会显示 `CONFIGURED` |
| `POST /understand` | 必须返回 `AiUnderstandingResult` 结构 |
| `POST /slide-outline` | 必须返回 `AiSlideOutlineResponse` 结构 |
| `POST /slide-content` | 必须返回 `AiSlideContentResponse` 结构 |
| `POST /interactive` | 必须返回 `AiInteractiveGenerateResponse` 结构 |

### 3.5 超时与失败语义

后端使用：

- `AI_CONNECT_TIMEOUT_MS`
- `AI_READ_TIMEOUT_MS`
- `AI_TIMEOUT_MS`

远端调用失败时，后端会统一映射成以下错误语义：

- `AI_REMOTE_MISCONFIGURED`
- `AI_REMOTE_UNREACHABLE`
- `AI_REMOTE_TIMEOUT`
- `AI_REMOTE_EMPTY_RESPONSE`
- `AI_REMOTE_INVALID_RESPONSE`
- `AI_REMOTE_UPSTREAM_ERROR`

详细说明见第 7 节。

## 4. 请求 DTO 详细规范

`AiUnderstandingRequest` 用于前端 instruction 转发；
另外两类 generation request DTO 的结构一致，只是目标输出不同：

- `AiUnderstandingRequest`
- `AiCoursewareGenerateRequest`
- `AiInteractiveGenerateRequest`

### 4.1 `AiUnderstandingRequest`

| 字段名 | 类型 | 是否必填 | 含义 | 为空约定 |
| --- | --- | --- | --- | --- |
| `instruction` | `String` | 是 | 前端用户输入的原始自然语言指令 | 不应为空 |

### 4.2 两类生成请求顶层字段

| 字段名 | 类型 | 是否必填 | 含义 | 来源 | 为空约定 |
| --- | --- | --- | --- | --- | --- |
| `project` | `AiProjectSummary` | 是 | 项目摘要 | `ProjectEntity` | 不应为空 |
| `generation` | `AiGenerationSummary` | 是 | generation 任务摘要 | `GenerationJobEntity + GenerationSelectionSummary` | 不应为空 |
| `contentProfile` | `JsonNode` | 否 | 内容偏好，如语言、语气 | generation request | 可为空对象或 `null` |
| `renderOptions` | `JsonNode` | 否 | 渲染偏好，如篇幅提示、额外说明 | generation request | 可为空对象或 `null` |
| `selectedMaterials` | `List<AiMaterialSummary>` | 是 | 已选资料摘要 | `GenerationInputContext.selectedMaterials` | 允许空数组 |
| `selectedFragments` | `List<AiFragmentSummary>` | 是 | 已选片段摘要 | `GenerationInputContext.selectedFragments` | 允许空数组 |
| `selectedTranscriptSegments` | `List<AiTranscriptSegmentSummary>` | 是 | 已选转写片段摘要 | `GenerationInputContext.selectedTranscripts` | 允许空数组 |
| `styleRequirements` | `AiStyleRequirements` | 是 | AI 输出风格要求 | `AiRequestAssembler` | 不应为空 |

### 4.3 `AiProjectSummary`

| 字段名 | 类型 | 是否必填 | 含义 | 为空约定 |
| --- | --- | --- | --- | --- |
| `projectId` | `String` | 是 | 项目 ID | 不应为空 |
| `name` | `String` | 是 | 项目名称 | 不应为空 |
| `subject` | `String` | 否 | 学科 | 可为空 |
| `gradeLevel` | `String` | 否 | 年级 | 可为空 |
| `semester` | `String` | 否 | 学期 | 可为空 |
| `chapterTitle` | `String` | 否 | 章节标题 | 可为空 |
| `description` | `String` | 否 | 项目描述 | 可为空 |
| `tags` | `List<String>` | 是 | 项目标签 | 允许空数组 |

### 4.4 `AiGenerationSummary`

| 字段名 | 类型 | 是否必填 | 含义 | 为空约定 |
| --- | --- | --- | --- | --- |
| `generationJobId` | `String` | 是 | generation job ID | 不应为空 |
| `jobType` | `String` | 是 | 任务类型 | 不应为空 |
| `outputType` | `String` | 是 | 输出类型 | 不应为空 |
| `title` | `String` | 是 | 任务标题 | 不应为空 |
| `status` | `String` | 是 | 当前任务状态 | 不应为空 |
| `createdBy` | `String` | 否 | 创建人 ID | 可为空 |
| `sourceSelection` | `GenerationSelectionSummary` | 是 | 当前来源选择摘要 | 不应为空 |

### 4.5 `GenerationSelectionSummary`

| 字段名 | 类型 | 是否必填 | 含义 |
| --- | --- | --- | --- |
| `materialIds` | `List<String>` | 是 | 选中的 material ID 列表 |
| `fragmentIds` | `List<String>` | 是 | 选中的 fragment ID 列表 |
| `transcriptionSessionIds` | `List<String>` | 是 | 选中的 transcription session ID 列表 |
| `transcriptSegmentIds` | `List<String>` | 是 | 选中的 transcript segment ID 列表 |
| `includeTranscript` | `boolean` | 是 | 是否并入转写内容 |
| `includeReferenceMaterial` | `boolean` | 是 | 是否并入参考资料 |
| `keywordRecallUsed` | `boolean` | 是 | 是否使用关键词召回 |
| `keyword` | `String` | 否 | 关键词 |
| `materialCount` | `int` | 是 | material 数量 |
| `fragmentCount` | `int` | 是 | fragment 数量 |
| `transcriptCount` | `int` | 是 | transcript segment 数量 |
| `totalSourceCount` | `int` | 是 | 总来源数量 |
| `warnings` | `List<String>` | 是 | 选择过程警告 |
| `resolutionMode` | `String` | 是 | 解析模式 |
| `searchBackend` | `String` | 是 | 搜索后端 |

### 4.6 `AiMaterialSummary`

| 字段名 | 类型 | 是否必填 | 含义 | 为空约定 |
| --- | --- | --- | --- | --- |
| `materialId` | `String` | 是 | material ID | 不应为空 |
| `materialType` | `String` | 是 | 资料类型 | 不应为空 |
| `title` | `String` | 否 | 资料标题 | 可为空 |
| `fileName` | `String` | 否 | 文件名 | 可为空 |
| `fileType` | `String` | 否 | 文件扩展类型 | 可为空 |
| `mimeType` | `String` | 否 | MIME 类型 | 可为空 |
| `language` | `String` | 否 | 语言 | 可为空 |
| `parseStatus` | `String` | 否 | 解析状态 | 可为空 |
| `description` | `String` | 否 | 描述 | 可为空 |
| `tags` | `List<String>` | 是 | 标签 | 允许空数组 |
| `pageCount` | `Integer` | 否 | 页数 | 可为空 |
| `slideCount` | `Integer` | 否 | 幻灯片数 | 可为空 |
| `durationSeconds` | `Integer` | 否 | 时长 | 可为空 |

### 4.7 `AiFragmentSummary`

| 字段名 | 类型 | 是否必填 | 含义 | 为空约定 |
| --- | --- | --- | --- | --- |
| `fragmentId` | `String` | 是 | fragment ID | 不应为空 |
| `materialId` | `String` | 否 | 来源 material ID | 可为空 |
| `materialTitle` | `String` | 否 | 来源 material 标题 | 可为空 |
| `sourceType` | `String` | 否 | 来源类型 | 可为空 |
| `fragmentType` | `String` | 否 | fragment 类型 | 可为空 |
| `sequenceNo` | `Integer` | 否 | 顺序号 | 可为空 |
| `snippet` | `String` | 否 | 短摘要 | 可为空 |
| `contentSummary` | `String` | 否 | 内容摘要 | 可为空 |
| `contentText` | `String` | 否 | 原文 | 可为空 |
| `anchorJson` | `String` | 否 | 定位锚点 JSON 字符串 | 可为空 |
| `locationLabel` | `String` | 否 | 位置标签 | 可为空 |
| `pageNumber` | `Integer` | 否 | 页码 | 可为空 |
| `slideNumber` | `Integer` | 否 | 幻灯片页码 | 可为空 |
| `timestampStartMs` | `Long` | 否 | 起始时间 | 可为空 |
| `timestampEndMs` | `Long` | 否 | 结束时间 | 可为空 |
| `score` | `Double` | 否 | 检索分数 | 可为空 |

### 4.8 `AiTranscriptSegmentSummary`

| 字段名 | 类型 | 是否必填 | 含义 | 为空约定 |
| --- | --- | --- | --- | --- |
| `segmentId` | `String` | 是 | 转写片段 ID | 不应为空 |
| `sessionId` | `String` | 否 | 所属 session ID | 可为空 |
| `sourceMaterialId` | `String` | 否 | 来源 material ID | 可为空 |
| `parseJobId` | `String` | 否 | parse job ID | 可为空 |
| `sequenceNo` | `Integer` | 否 | 顺序号 | 可为空 |
| `startMs` | `Long` | 否 | 起始时间 | 可为空 |
| `endMs` | `Long` | 否 | 结束时间 | 可为空 |
| `text` | `String` | 否 | 转写文本 | 可为空 |
| `isFinal` | `Boolean` | 否 | 是否最终稿 | 可为空 |
| `confidence` | `Double` | 否 | 置信度 | 可为空 |

### 4.9 `AiStyleRequirements`

| 字段名 | 类型 | 是否必填 | 含义 | 为空约定 |
| --- | --- | --- | --- | --- |
| `targetFormat` | `String` | 是 | 目标格式 | 不应为空 |
| `language` | `String` | 否 | 输出语言 | 可为空 |
| `audience` | `String` | 否 | 受众，如年级 | 可为空 |
| `tone` | `String` | 否 | 文风 | 可为空 |
| `lengthHint` | `String` | 否 | 长度提示 | 可为空 |
| `extraInstructions` | `String` | 否 | 额外说明 | 可为空 |

### 4.10 两类生成请求差异

| DTO | `styleRequirements.targetFormat` |
| --- | --- |
| `AiCoursewareGenerateRequest` | `MARKDOWN` |
| `AiInteractiveGenerateRequest` | `INTERACTIVE_RESOURCE` |

## 5. 响应 DTO 详细规范

### 5.1 `AiUnderstandingResult`

| 字段名 | 类型 | 是否必填 | 成功时如何使用 | 失败时如何使用 |
| --- | --- | --- | --- | --- |
| `success` | `boolean` | 是 | 必须为 `true` | 必须为 `false` |
| `structuredParams` | `JsonNode` | 成功时建议填 | 直接返回前端，供后续创建项目、generation job 或决定 MCP 调用链路 | 失败时应为 `null` |
| `resultSummary` | `String` | 否 | 记录理解摘要 | 可为空 |
| `warnings` | `List<String>` | 否 | 可返回歧义提醒、字段缺失提醒等 | 可返回失败附加说明 |
| `errorCode` | `String` | 失败时建议填 | 成功时应为 `null` | 表示失败类型 |
| `errorMessage` | `String` | 失败时建议填 | 成功时应为 `null` | 表示失败原因 |

AI 同学建议至少在 `structuredParams` 里返回：

- `intent`
- `targetType`
- `topic`
- `subject`
- `gradeLevel`
- 其他你们工具链真正需要的结构化字段

### 5.2 `AiSlideOutlineResponse` / `AiSlideContentResponse`

| 字段名 | 类型 | 是否必填 | 成功时如何使用 | 失败时如何使用 |
| --- | --- | --- | --- | --- |
| `success` | `boolean` | 是 | 必须为 `true` | 必须为 `false` |
| `outline` | `JSON` | 大纲响应成功时必填 | 课件大纲 `{deckTitle, language, slides:[{index, layout, title, points[], notes}]}` | 失败时应为 `null` |
| `resultSummary` | `String` | 否 | 记录生成摘要 | 可为空 |
| `warnings` | `List<String>` | 否 | 可返回额外警告 | 可返回失败附加说明 |
| `errorCode` | `String` | 失败时建议填 | 成功时应为 `null` | 表示失败类型 |
| `errorMessage` | `String` | 失败时建议填 | 成功时应为 `null` | 表示失败原因 |

`/slide-content` 响应字段为 `success`、`slide`（`{index, layout, title, slots:{name:{blocks:[...]}}, notes}`）、`warnings`、`errorCode`、`errorMessage`。

### 5.3 `AiInteractiveGenerateResponse`

| 字段名 | 类型 | 是否必填 | 成功时如何使用 | 失败时如何使用 |
| --- | --- | --- | --- | --- |
| `success` | `boolean` | 是 | 必须为 `true` | 必须为 `false` |
| `resource` | `AiInteractiveResourcePayload` | 成功时必填 | 转成 `InteractiveResourceCreateRequest` | 失败时应为 `null` |
| `resultSummary` | `String` | 否 | 记录生成摘要 | 可为空 |
| `warnings` | `List<String>` | 否 | 可返回额外警告 | 可返回失败附加说明 |
| `errorCode` | `String` | 失败时建议填 | 成功时应为 `null` | 表示失败类型 |
| `errorMessage` | `String` | 失败时建议填 | 成功时应为 `null` | 表示失败原因 |

### 5.4 `AiInteractiveResourcePayload`

| 字段名 | 类型 | 是否必填 | 含义 | 为空约定 |
| --- | --- | --- | --- | --- |
| `resourceType` | `String` | 是 | 资源类型 | 不应为空 |
| `title` | `String` | 是 | 资源标题 | 不应为空 |
| `description` | `String` | 否 | 描述 | 可为空 |
| `coverImageUrl` | `String` | 否 | 封面图地址 | 可为空 |
| `launchUrl` | `String` | 是 | 正式启动地址 | 不应为空 |
| `previewUrl` | `String` | 否 | 预览地址 | 可为空 |
| `previewMode` | `String` | 否 | 预览模式 | 为空时后端回退为 `IFRAME` |
| `previewSupported` | `Boolean` | 否 | 是否支持预览 | 可为空 |
| `previewAspectRatio` | `String` | 否 | 预览宽高比 | 可为空 |
| `previewTitle` | `String` | 否 | 预览标题 | 可为空 |
| `previewDescription` | `String` | 否 | 预览描述 | 可为空 |
| `embedAllowed` | `Boolean` | 否 | 是否允许嵌入 | 可为空 |
| `launchInNewTab` | `Boolean` | 否 | 是否新标签页打开 | 可为空 |
| `sourcePlatform` | `String` | 否 | 来源平台 | 为空时后端回退为 `EXTERNAL` |
| `tags` | `List<String>` | 否 | 标签 | 可为空或空数组 |
| `metadata` | `JsonNode` | 否 | 自定义元数据 | 可为空 |

### 5.5 `success=true/false` 的统一语义

| 场景 | 规范 |
| --- | --- |
| `success=true` | 对应结果字段必须可用；`errorCode` 与 `errorMessage` 应为 `null` |
| `success=false` | 对应结果字段应为 `null`；`errorCode` 与 `errorMessage` 应当给出明确失败原因 |

## 6. 后端如何消费 AI 返回结果

### 6.1 understand

消费路径：

1. 前端调用 `POST /api/v1/ai/understand`
2. `AiController` 调用 `AiService.understand(...)`
3. `AiProviderRouter` 调用当前 provider 的 `understand(...)`
4. `remote` 模式下，`RemoteAiGenerationProvider` 发起 `POST {AI_BASE_URL}/understand`
5. 后端将 `AiUnderstandingResult` 原样包装到成功响应中返回给前端

AI 同学必须保证：

- `success=true` 时 `structuredParams` 是可消费的 JSON 对象
- 结构化字段命名稳定，不要本轮叫 `subject`，下轮改成 `courseSubject`
- 如果理解失败，返回 `success=false` 并给出明确 `errorCode` / `errorMessage`

### 6.2 courseware

消费路径：

1. `RemoteAiGenerationProvider` 先通过 `/slide-outline` 返回 `AiSlideOutlineResponse`
2. `AiGenerationBridgeService.generateCoursewareSource(...)` 校验 `success=true` 且 `outline` 为 JSON 对象，并做大纲质检
3. `SlideDeckGenerationService` 逐页调用 `/slide-content` 生成槽位 JSON，汇总为整份 deck
4. 后端生成 `AiGeneratedSourceDraft`，`sourceType=COURSEWARE_DECK_JSON`
5. `DeckCoursewareRenderer` 通过 `PptMasterClient` 调用 pptmaster-service，产出 `COURSEWARE_PPTX`（主产物）与 `COURSEWARE_SVG_PAGES`（网页预览）

AI 同学必须保证：

- `outline` 是合法 JSON 对象，`slides` 非空
- 每页包含 `index`、`layout`、`title`、`points` 等字段
- 逐页槽位内容符合所选 layout，能通过 pptmaster-service 的模板检查

以下问题会导致后端失败或导出失败：

- outline 为空或结构严重不合法
- 槽位内容超出版式限制，无法通过模板检查
- 返回 pptx 二进制描述而不是 JSON

### 6.3 interactive

消费路径：

1. `RemoteAiGenerationProvider` 返回 `AiInteractiveGenerateResponse`
2. `AiGenerationBridgeService.generateInteractiveDraft(...)` 校验 `success=true` 且 `resource` 非空
3. 后端把 payload 转成 `InteractiveResourceCreateRequest`
4. 继续走现有 `InteractiveResourceService` 保存链路

字段映射规则：

| AI payload 字段 | 后端目标字段 |
| --- | --- |
| `resourceType` | `InteractiveResourceCreateRequest.resourceType` |
| `title` | `title` |
| `description` | `description` |
| `coverImageUrl` | `coverImageUrl` |
| `launchUrl` | `launchUrl` |
| `previewUrl` | `previewUrl` |
| `previewMode` | `previewMode` |
| `previewSupported` | `previewSupported` |
| `previewAspectRatio` | `previewAspectRatio` |
| `previewTitle` | `previewTitle` |
| `previewDescription` | `previewDescription` |
| `embedAllowed` | `embedAllowed` |
| `launchInNewTab` | `launchInNewTab` |
| `sourcePlatform` | `sourcePlatform` |
| `tags` | `tags` |
| `metadata` | `metadata` |

后端默认值：

- `previewMode` 为空时回退为 `IFRAME`
- `sourcePlatform` 为空时回退为 `EXTERNAL`
- `status` 固定写为 `DRAFT`

以下问题会导致后端失败：

- `resource` 为空
- `title` 为空
- `launchUrl` 为空

## 7. 错误语义与状态约定

### 7.1 remote 调用错误码

| 错误码 | 含义 | 常见原因 | 处理建议 |
| --- | --- | --- | --- |
| `AI_REMOTE_MISCONFIGURED` | remote provider 配置不完整 | 缺 `AI_BASE_URL` 或 `AI_API_KEY` | 先补配置 |
| `AI_REMOTE_UNREACHABLE` | 远端不可达 | DNS、端口、网关、服务未启动 | 先排网络与服务 |
| `AI_REMOTE_TIMEOUT` | 远端超时 | 网络慢、服务处理过慢、超时设置过小 | 调整超时或优化远端 |
| `AI_REMOTE_EMPTY_RESPONSE` | 远端返回空 body | 服务实现错误 | 修正远端响应 |
| `AI_REMOTE_INVALID_RESPONSE` | 远端返回非法 JSON | Content-Type/JSON 结构错误 | 修正远端响应格式 |
| `AI_REMOTE_UPSTREAM_ERROR` | 远端返回 4xx/5xx | AI 服务内部错误或业务拒绝 | 查看远端错误摘要 |

### 7.2 diagnostics 状态和错误码的关系

| diagnostics 状态 | 与业务调用的关系 |
| --- | --- |
| `MOCK` | 当前不是 remote 联调状态 |
| `MISSING_CONFIGURATION` | 业务调用通常会得到 `AI_REMOTE_MISCONFIGURED` |
| `CONFIGURED` | 远端可联调，但未实现 `/health` |
| `READY` | 可继续做业务调用 smoke test |
| `UNREACHABLE` | 业务调用通常会得到 `AI_REMOTE_UNREACHABLE` |
| `TIMEOUT` | 业务调用通常会得到 `AI_REMOTE_TIMEOUT` |
| `INVALID_RESPONSE` | 业务调用通常会得到 `AI_REMOTE_INVALID_RESPONSE` 或 `AI_REMOTE_EMPTY_RESPONSE` |

### 7.3 AI 同学和后端同学如何判断问题

AI 同学优先看：

- DTO 是否对齐
- 返回体是否是合法 JSON
- `success`、结果字段、`errorCode`、`errorMessage` 是否符合规范
- `/health` 是否存在且返回 JSON

后端同学优先看：

- `AI_PROVIDER` 是否为 `remote`
- `AI_BASE_URL`、`AI_API_KEY` 是否已注入
- `/api/v1/system/diagnostics/ai` 当前状态
- 后端日志里的 endpoint、elapsedMs、status、reason

## 8. 联调步骤说明

### 8.1 最小联调流程

1. 配置 `AI_PROVIDER=remote`
2. 配置 `AI_BASE_URL`
3. 配置 `AI_API_KEY`
4. 启动后端
5. 调用 `GET {AI_BASE_URL}/health`
6. 调用 `GET /api/v1/system/diagnostics/ai`
7. 确认 diagnostics 为 `READY` 或 `CONFIGURED`
8. 先跑 `POST /api/v1/ai/understand` 最小理解链路
9. 再跑 courseware 最小生成链路
10. 验证后端是否生成了可消费的 source / artifact / interactive draft

### 8.2 后端最小检查命令

```bash
curl -s http://127.0.0.1:8080/api/v1/system/diagnostics/ai
```

### 8.3 远端健康检查命令

```bash
curl -s -H "Authorization: Bearer $AI_API_KEY" "$AI_BASE_URL/health"
```

### 8.4 后端 remote smoke test

当前仓库可直接运行 remote 联调测试：

```bash
./mvnw -q -Dtest=RemoteAiGenerationProviderSuccessTest,RemoteAiGenerationProviderErrorTest,AiGenerationOrchestratorRemoteIntegrationTest,SystemDiagnosticsAiTest test
```

该测试会覆盖：

- 正常返回
- 远端 5xx
- 超时
- 不可达
- 空响应
- 非法 JSON
- orchestrator -> 现有 PPTX 消费链路

## 9. 样例 JSON 说明

样例目录：

- [docs/demo-samples/ai-contract/](../docs/demo-samples/ai-contract)

文件用途：

| 文件 | 对应 DTO | 说明 |
| --- | --- | --- |
| `understand-request.json` | `AiUnderstandingRequest` | instruction 理解请求样例 |
| `understand-response.json` | `AiUnderstandingResult` | instruction 理解成功响应样例 |
| `courseware-request.json` | `AiCoursewareGenerateRequest` | courseware 请求样例 |
| `slide-outline-response.json` / `slide-content-response.json` | `AiSlideOutlineResponse` / `AiSlideContentResponse` | 课件大纲与逐页内容成功响应样例 |
| `interactive-request.json` | `AiInteractiveGenerateRequest` | interactive 请求样例 |
| `interactive-response.json` | `AiInteractiveGenerateResponse` | interactive 成功响应样例 |

AI 同学使用方式：

- 直接按这些 request/response 样例实现 DTO 映射
- 先用样例 JSON 跑通 mock 或本地 stub server
- 再接入真实模型输出

后端同学使用方式：

- 用这些样例做契约核对
- 用这些样例构造 stub 返回
- 用这些样例做联调验收和回归测试

## 10. FAQ / 常见问题

### 10.1 为什么有 mock 和 remote 两种 provider

因为本地开发、契约联调和真实远端联调是两种不同场景。`mock` 保证后端主链路不依赖远端服务；`remote` 保证部署时可以真实联调。

### 10.2 为什么只需要提供 `AI_BASE_URL`、`AI_API_KEY` 和约定端点

这是后端当前真实实现需要的最小信息。后端会自动拼接 `/understand`、`/slide-outline`、`/slide-content`、`/interactive`，并自动带上 Bearer token 与 trace header。

### 10.3 为什么返回 JSON，而不是直接返回 pptx

因为 pptx 交付属于后端现有渲染链路职责。AI 同学只需要返回内容；后端负责把内容转成最终交付物。

### 10.4 什么时候看 `/system/diagnostics/ai`

在以下场景必须先看：

- 刚切到 `remote`
- 刚改了 `AI_BASE_URL` 或 `AI_API_KEY`
- 联调失败但不确定是配置问题还是远端问题
- 部署前检查

### 10.5 为什么联调时先跑 courseware，而不是一上来全量接入

因为 courseware 的消费链路最清晰，最适合先验证“远端返回 -> 后端消费”是否打通。interactive 适合作为后续补充验收。

## 11. 当前实现与未来扩展

当前实现：

- 只支持 `mock` 与 `remote`
- 只约定 `/health`、`/understand`、`/slide-outline`、`/slide-content`、`/interactive`
- 新增 `POST /api/v1/ai/understand` 作为对外 AI 理解转发 API

未来扩展：

- 如需新增远端路径或字段，应以代码和 DTO 变更为前提，再更新本文档
- 不应在当前联调阶段自行扩展未实现 endpoint
