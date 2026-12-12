# 需求功能与接口覆盖分析报告

## 1. 分析范围

本报告基于以下内容交叉分析：

- 当前 Controller 暴露的 REST 接口
- 当前 OpenAPI 文档 `docs/api/openapi.yaml`
- 当前阶段边界文档 `docs/api/current-stage-alignment.md`
- 需求与架构文档：
  - `docs/系统设计逻辑与数据库结构设计.md`
  - `docs/后端模块划分与任务分工设计.md`
  - `README.md`

本报告判断标准不是“功能越多越好”，而是：

1. 当前技术方案要求对外提供的业务能力，是否已经有正式接口承载。
2. 某项能力是否本来就应当是内部编排或底层适配，而不是外部 REST API。
3. OpenAPI / Apifox / README / 阶段说明是否会误导使用者认为接口缺失或路径错误。

## 2. 总体结论

当前项目公开业务接口总体是齐全的，已经覆盖当前阶段主链路：

- 认证与当前用户
- 项目管理
- 资料接入与访问
- 解析任务
- 片段检索与详情
- 转写会话与转写结果
- 生成任务与生成源
- 产物查询与访问
- 互动资源与互动文件
- 系统健康、能力与诊断

没有发现“需求文档明确要求对外提供、但当前完全没有 Controller 暴露”的核心业务接口缺口。

当前仓库中：

- HTTP 路由总数：`61`
- 其中内部调试用 mock-storage 路由：`2`
- 应纳入正式业务/API 文档的公开 REST 接口：`59`
- WebSocket 消息入口：`3`

本轮发现并修复的是文档层问题，而不是业务接口缺失：

1. `docs/api/README.md` 的建议联调顺序里，解析任务路径写错成了 `POST /materials/{materialId}/parse-jobs`，实际正确路径是 `POST /projects/{projectId}/parse-jobs`。
2. `docs/api/current-stage-alignment.md` 过旧，遗漏了大量已经实现并对外开放的接口，容易让人误判“接口没做完”。

## 3. 当前接口盘点

### 3.1 公开 REST 接口总表

| 模块 | 公开接口数 | 说明 |
| --- | ---: | --- |
| auth | 6 | 验证码发送、注册、登录、token 登录、refresh、logout |
| user | 1 | 当前用户信息 |
| project | 5 | 项目列表、创建、详情、更新、删除 |
| material | 6 | 资料列表、上传、详情、更新、删除、access-link |
| parse | 4 | 解析任务列表、创建、详情、更新 |
| fragment | 2 | 项目级检索、片段详情 |
| transcription | 7 | 转写会话列表/创建、离线音频转写、实时会话创建、详情、删除、segments |
| generation-job | 4 | 列表、创建、详情、更新 |
| generation-source | 3 | 上传 source、列表、详情 |
| artifact | 4 | 项目列表、按生成任务列表、详情、access-link |
| interactive-resource | 7 | 列表、创建、详情、更新、删除、access-link、preview-config |
| interactive-resource-file | 4 | 上传文件、列表、详情、access-link |
| health / diagnostics | 6 | health、capabilities、object-storage、ppt、media、ai |

合计：`57`

### 3.2 WebSocket 实时转写入口

这部分不是 REST OpenAPI 接口，但属于当前系统的真实对外交互入口：

- `transcribe/start`
- `transcribe/audio`
- `transcribe/stop`

它们与 `POST /projects/{projectId}/transcription-sessions/realtime` 配合使用，属于 STOMP/WebSocket 交互，不应伪装进 OpenAPI REST 列表。

## 4. 按需求功能的覆盖分析

### 4.1 认证与用户

需求文档要求：

- 认证与会话管理
- 当前登录用户识别

当前接口覆盖：

- `POST /users/register/email-verification-codes`
- `POST /users/register`
- `POST /sessions`
- `POST /session-tokens`
- `POST /sessions/refresh`
- `DELETE /sessions/current`
- `GET /users/me`

判断：已覆盖当前阶段需求。

说明：

- 邮箱验证码注册已开放，bootstrap 首账号仍保留给首个管理员初始化。
- deploy/prod 不应误判为“只能依赖公开注册”，两条链路同时存在。

### 4.2 项目管理

需求文档要求：

- 项目的创建、查询、更新、删除

当前接口覆盖：

- `GET /projects`
- `POST /projects`
- `GET /projects/{projectId}`
- `PATCH /projects/{projectId}`
- `DELETE /projects/{projectId}`

判断：已完整覆盖。

### 4.3 资料管理

需求文档要求：

- 教学资料上传
- 资料主数据维护
- 访问链接生成

当前接口覆盖：

- `GET /projects/{projectId}/materials`
- `POST /projects/{projectId}/materials`
- `GET /materials/{materialId}`
- `PATCH /materials/{materialId}`
- `DELETE /materials/{materialId}`
- `GET /materials/{materialId}/access-link`

判断：已覆盖当前阶段需求。

说明：

- `material` 当前公开边界到 `access-link` 为止。
- `/materials/{materialId}/parse-summary` 与 `/materials/{materialId}/fragments` 不是当前阶段必需接口，且此前已从 OpenAPI 移除；不应再视为“缺失未补”。

### 4.4 解析任务

需求文档要求：

- 解析任务创建
- 状态查询
- 结果摘要追踪
- 任务状态更新/取消

当前接口覆盖：

- `GET /projects/{projectId}/parse-jobs`
- `POST /projects/{projectId}/parse-jobs`
- `GET /parse-jobs/{parseJobId}`
- `PATCH /parse-jobs/{parseJobId}`

判断：已覆盖当前阶段需求。

说明：

- 当前模型采用 job resource，符合“长耗时流程不做动作型接口”的设计约束。

### 4.5 片段检索

需求文档要求：

- fragment 持久化
- 按项目进行检索、筛选、回溯
- 片段详情查看

当前接口覆盖：

- `GET /projects/{projectId}/fragments`
- `GET /fragments/{fragmentId}`

判断：已覆盖当前阶段需求。

说明：

- 当前设计是“项目级 fragment 检索 + fragment 详情”，而不是给 material 单独再暴露一套片段接口。

### 4.6 转写能力

需求文档要求：

- 实时语音转写
- 音频资料转写
- 视频音轨转写结果承接
- 转写段结果查询

当前接口覆盖：

- `GET /projects/{projectId}/transcription-sessions`
- `POST /projects/{projectId}/transcription-sessions`
- `POST /projects/{projectId}/transcription-jobs/from-audio`
- `POST /projects/{projectId}/transcription-sessions/realtime`
- `GET /transcription-sessions/{transcriptionSessionId}`
- `DELETE /transcription-sessions/{transcriptionSessionId}`
- `GET /transcription-sessions/{transcriptionSessionId}/segments`

补充交互入口：

- WebSocket: `transcribe/start`
- WebSocket: `transcribe/audio`
- WebSocket: `transcribe/stop`

判断：已覆盖当前阶段需求。

说明：

- WebSocket 消息入口属于消息协议，不应硬塞成 REST 接口。
- OpenAPI 当前主要覆盖 REST 资源；实时会话创建接口里已包含 `wsUrl`、topic/destination 相关连接信息。

### 4.7 生成任务与生成源

需求文档要求：

- generation-job 创建、查询、状态管理
- 生成输入组装
- source 上传与管理

当前接口覆盖：

- `GET /projects/{projectId}/generation-jobs`
- `POST /projects/{projectId}/generation-jobs`
- `GET /generation-jobs/{generationJobId}`
- `PATCH /generation-jobs/{generationJobId}`
- `POST /generation-jobs/{generationJobId}/sources`
- `GET /generation-jobs/{generationJobId}/sources`
- `GET /generation-sources/{generationSourceId}`

判断：已覆盖当前阶段需求。

说明：

- AI 编排目前主要是内部 service 能力，不是当前必须新增的外部 REST API。

### 4.8 产物交付

需求文档要求：

- artifact 元数据查询
- access-link 获取
- 与 generation-job 解耦

当前接口覆盖：

- `GET /projects/{projectId}/artifacts`
- `GET /generation-jobs/{generationJobId}/artifacts`
- `GET /artifacts/{artifactId}`
- `GET /artifacts/{artifactId}/access-link`

判断：已覆盖当前阶段需求。

### 4.9 互动资源

需求文档要求：

- H5P / Rive 等链接型资源管理
- 与项目 / 生成任务 / 产物建立绑定关系
- 资源文件管理与访问

当前接口覆盖：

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

判断：已覆盖当前阶段需求。

### 4.10 健康检查与部署诊断

需求文档要求：

- 服务健康状态
- provider 就绪度判断
- deploy 诊断能力

当前接口覆盖：

- `GET /health`
- `GET /system/capabilities`
- `GET /system/diagnostics/object-storage`
- `GET /system/diagnostics/ppt`
- `GET /system/diagnostics/media`
- `GET /system/diagnostics/ai`

判断：已覆盖当前阶段需求。

## 5. 缺失接口判断

### 5.1 当前没有发现必须新增的公开业务接口

结合当前技术方案、当前阶段边界和现有主链路，未发现以下类型缺口：

- 需求文档明确要求存在，但当前完全没有 Controller 的资源接口
- 业务主链路依赖该接口才能闭环，但当前只能靠手工数据库操作
- OpenAPI 仍宣称可用、而代码中完全没有对应实现

### 5.2 当前不属于缺失的内容

以下项目不应被判定为“本轮需要补 REST 接口”：

- material 级 parse-summary / fragments
- AI 编排 service 的外部业务 API
- mock-storage 内部调试访问接口
- WebSocket 转写消息入口的 OpenAPI REST 化

这些要么是当前阶段明确后置，要么属于内部能力，而不是对外 REST 资源缺口。

## 6. 本轮已修正文档问题

### 6.1 已修正的错误路径

已修正 `docs/api/README.md` 中的错误调用路径：

- 错误：`POST /materials/{materialId}/parse-jobs`
- 正确：`POST /projects/{projectId}/parse-jobs`

### 6.2 已修正的阶段边界说明

`docs/api/current-stage-alignment.md` 已更新为当前真实实现边界，不再只列一小部分旧接口。

## 7. 建议的后续动作

如果你的目标是“接口是否够前后端联调”，现在更应该做的是：

1. 重新导入最新 OpenAPI 到 Apifox。
2. 按模块分组跑一轮接口验收，而不是继续补新路径。
3. 如果后续产品范围变化，再单独评估以下是否要新增公开接口：
   - public register
   - material 级 parse-summary
   - material 级 fragments
   - AI 编排触发接口

## 8. 结论

当前项目的公开业务接口，对于当前阶段目标已经是完整的；本轮未发现必须新增的核心公开接口。  
实际需要补的是文档对齐和使用说明准确性，这部分已经同步修正。
