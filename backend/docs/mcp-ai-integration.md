# MCP AI 对接说明

本文面向“要把 Teaching Agent 的 MCP Server 接入到 AI 客户端或 Agent”的对接方，重点说明：

- MCP Server 提供哪些工具
- AI 应该按什么顺序调用
- 哪些参数必填
- 何时需要鉴权
- 成功与失败时应该如何处理
- MCP 与 `/ai/understand` 的边界分别是什么

如果你先关注 Docker 部署和启动方式，看：

- [mcp-docker.md](../docs/mcp-docker.md)

## 1. Server 形态

当前 MCP Server 的特点：

- 传输方式：`stdio`
- 类型：同步工具型 MCP Server
- 启动入口：`com.teachingagent.mcp.ppt.PptGenerationMcpServerApplication`

这意味着 AI 客户端不能把它当成普通 HTTP API 服务来接。  
正确方式是：

1. 由客户端通过本地命令拉起 MCP 进程
2. 通过 MCP `list tools / call tool` 协议调用

## 2. 先看边界：MCP 和 `/ai/understand` 不是一回事

当前项目里同时存在两条 AI 相关链路：

### 2.1 前端自然语言理解链路

这条链路走普通 REST，不走 MCP：

1. 前端调用 `POST /api/v1/ai/understand`
2. 后端把用户原始 `instruction` 转发给当前 AI provider
3. AI provider 返回结构化理解结果
4. 后端把结果返回前端

这条链路的目标是：

- 把自然语言理解成结构化参数
- 帮前端判断用户意图、目标类型、主题、学科、年级等
- 为后续创建项目、generation job 或决定下一步交互提供输入

这条链路本身：

- 不创建 generation job
- 不上传 source
- 不轮询渲染状态
- 不直接触发 MCP 工具链

### 2.2 外部 AI / Agent 工具调用链路

这条链路走 MCP，不走 `/ai/understand`：

1. 外部 AI 客户端把 Teaching Agent 配成一个 MCP server
2. AI 客户端通过本地命令拉起 MCP stdio 进程
3. AI 客户端先 `list tools`
4. AI 客户端再 `call tool`
5. MCP server 内部再转调 Teaching Agent 后端已有 REST API

这条链路的目标是：

- 创建 generation job
- 上传 markdown / html / gameSpec / animationSpec
- 轮询任务状态
- 获取 artifacts
- 获取下载链接

### 2.3 两条链路的关系

它们不是同一个工作流，而是两个并列入口：

- `/ai/understand` 负责“理解用户想做什么”
- MCP 负责“让外部 Agent 主动调用 Teaching Agent 的工具能力”

它们可以服务于同一个更大的业务目标，但当前实现里没有把它们自动串成一条固定流水线。

## 3. 从前端、后端、AI 三个角色理解调用方式

### 3.1 前端视角

前端当前应把 Teaching Agent 当成普通 REST 后端来接：

1. 调 `POST /api/v1/ai/understand`
2. 根据结构化理解结果决定界面和下一步动作
3. 再调用项目、资料、解析、generation job、artifact 等 REST 接口

前端不直接连接 MCP server。

### 3.2 后端视角

后端同时提供两类能力：

- 面向前端的 REST API
- 面向外部 AI / Agent 的 MCP stdio server

其中：

- 当收到 `/ai/understand` 时，后端会主动以 HTTP 请求方式调用 AI provider
- 当收到 MCP tool 调用时，MCP server 会主动以 HTTP 请求方式调用后端自己的业务 REST API

### 3.3 AI 视角

AI 在当前架构里有两种角色：

- 作为被调用的上游 AI provider：
  后端主动 HTTP 调用它的 `/understand`、`/courseware`、`/interactive`
- 作为主动调用方的外部 Agent：
  它通过 MCP client 主动调用 Teaching Agent 暴露出来的工具

因此，“AI 是被后端 HTTP 调用，还是主动调用”这个问题在当前项目里的答案是：

- 对 `/ai/understand` 这条链路：AI 是被后端 HTTP 调用
- 对 MCP 这条链路：外部 AI / Agent 是主动调用 Teaching Agent

## 4. 端到端调用总览

### 4.1 `/ai/understand` 链路

```text
前端
  -> POST /api/v1/ai/understand
后端 REST
  -> 当前 AI provider HTTP 接口
AI provider
  -> 返回结构化理解结果
后端 REST
  -> 返回给前端
```

### 4.2 MCP 链路

```text
外部 AI / Agent
  -> MCP client
  -> 启动 Teaching Agent MCP stdio server
  -> list tools / call tool
Teaching Agent MCP server
  -> 调用 Teaching Agent 后端 REST API
Teaching Agent 后端
  -> 创建任务 / 上传 source / 查询状态 / 返回 artifact / 返回 access link
Teaching Agent MCP server
  -> 把结构化结果回给外部 AI / Agent
```

## 5. 当前工具清单

### 5.1 PPT 课件

- `create_ppt_generation_job`
- `upload_ppt_markdown_source`
- `get_generation_job_status`
- `get_ppt_artifacts`
- `get_ppt_download_url`

### 5.2 游戏

- `create_game_job`
- `upload_game_spec`
- `get_game_status`
- `get_game_artifacts`
- `get_game_download_url`

### 5.3 动画

- `create_animation_job`
- `upload_animation_spec`
- `get_animation_status`
- `get_animation_artifacts`
- `get_animation_download_url`

## 6. AI 应遵循的调用顺序

### 6.1 PPT

标准顺序：

1. `create_ppt_generation_job`
2. `upload_ppt_markdown_source`
3. 轮询 `get_generation_job_status`
4. `get_ppt_artifacts`
5. `get_ppt_download_url`

### 6.2 游戏

标准顺序：

1. `create_game_job`
2. `upload_game_spec`
3. 轮询 `get_game_status`
4. `get_game_artifacts`
5. `get_game_download_url`

### 6.3 动画

标准顺序：

1. `create_animation_job`
2. `upload_animation_spec`
3. 轮询 `get_animation_status`
4. `get_animation_artifacts`
5. `get_animation_download_url`

不要跳过 `status` 轮询后直接拿下载链接。  
只有任务成功并且产物已生成后，`artifacts` 和 `download_url` 才有意义。

## 7. 参数约定

### 7.1 create 类工具

公共字段：

- `projectId`：后端已存在的项目 ID，必填
- `title`：本次生成任务标题，必填
- `subject`：可选
- `grade`：可选

PPT 额外支持：

- `lessonTitle`：可选

### 7.2 upload 类工具

#### `upload_ppt_markdown_source`

- `generationJobId`：必填
- `markdownContent`：必填，纯 Markdown 文本

#### `upload_game_spec`

- `generationJobId`：必填
- `gameSpec`：必填，合法 JSON 字符串

最低要求：

- 必须是可解析 JSON
- 不要传注释
- 不要传单引号 JSON

#### `upload_animation_spec`

- `generationJobId`：必填
- `animationSpec`：必填，合法 JSON 字符串

同样要求：

- 必须是合法 JSON 字符串

### 7.3 status / artifacts / download_url

- `get_*_status`：传 `generationJobId`
- `get_*_artifacts`：传 `generationJobId`
- `get_*_download_url`：传 `artifactId`

## 8. 轮询建议

AI 调用 `status` 时，应该按下面规则处理：

- 如果 `status=PENDING` 或 `PROCESSING`，继续轮询
- 如果 `status=SUCCEEDED`，进入 `artifacts`
- 如果 `status=FAILED` 或 `CANCELED`，停止流程并把错误结果返回给用户

建议：

- 轮询间隔：`1s` 左右
- 单次任务轮询上限：`30s` 到 `60s`
- 超时后应明确告诉用户“任务仍未完成”，而不是伪造成功

## 9. 返回值理解

### 9.1 create

通常返回：

- `generationJobId`
- `status`
- `title`

### 9.2 upload

通常返回：

- `generationSourceId`
- `generationJobId`
- `sourceType`
- `status`
- `fileName`

### 9.3 status

通常返回：

- `generationJobId`
- `status`
- `progress`
- `resultSummary`
- `createdAt`
- `updatedAt`

### 9.4 artifacts

通常返回：

- `items`
- `total`

每个 item 一般包含：

- `artifactId`
- `artifactType`
- `fileName`
- `status`
- `previewSupported`
- `createdAt`
- `updatedAt`

### 9.5 download_url

通常返回：

- `url`
- `expiresAt`
- `provider`

AI 一般不需要自行下载文件内容，只需要把可用下载链接返回给调用方。

## 10. MCP 与后端 REST 的对应关系

MCP tool 本身不是最终业务实现，它只是对后端现有 REST API 的工具化封装。

典型对应关系如下：

- `create_*_job` -> `POST /projects/{projectId}/generation-jobs`
- `upload_*_source` / `upload_*_spec` -> `POST /generation-jobs/{generationJobId}/sources`
- `get_*_status` -> `GET /generation-jobs/{generationJobId}`
- `get_*_artifacts` -> `GET /generation-jobs/{generationJobId}/artifacts`
- `get_*_download_url` -> `GET /artifacts/{artifactId}/access-link`

这意味着：

- MCP 不是另一套独立渲染后端
- MCP 不是直接操作数据库
- MCP 只是把既有后端能力以工具形式暴露给外部 AI / Agent

## 11. 鉴权

当前 MCP 实际上是调用后端 REST API。  
如果后端要求 Bearer Token，那么 MCP 也必须带 token。

对应配置：

- `app.mcp.ppt.auth.bearer-enabled`
- `app.mcp.ppt.auth.bearer-token`

或环境变量：

- `PPT_MCP_BEARER_ENABLED=true`
- `PPT_MCP_BEARER_TOKEN=...`

如果未配置而后端要求鉴权，AI 会收到 `401` 相关错误。

## 12. 错误处理建议

AI 对接时应把错误分成三类：

### 12.1 用户输入错误

例如：

- `projectId` 为空
- `markdownContent` 为空
- `gameSpec` 不是合法 JSON
- `animationSpec` 不是合法 JSON

这类错误应直接反馈给用户，让用户修改输入。

### 12.2 后端状态错误

例如：

- generation job 不存在
- artifact 不存在
- 任务尚未完成就请求 download_url

这类错误应按真实后端消息返回，不要自行猜测。

### 12.3 环境或部署错误

例如：

- Bearer Token 缺失
- 后端不可达
- 超时

这类错误通常不是用户内容问题，而是部署或配置问题。

## 13. AI 最佳实践

推荐 AI 遵守以下策略：

- 在创建任务前，先确认 `projectId` 已存在
- upload 时只传一种 source，不要重复上传多份互相冲突的内容
- 先等任务成功，再请求 artifacts
- 只在 artifacts 非空时请求 download_url
- 把最终下载链接作为结果返回，而不是虚构文件内容
- 不要把失败任务说成成功

## 14. 推荐工作方式

如果你的 Agent 同时拥有“自然语言理解能力”和“MCP 工具调用能力”，推荐按下面方式组织：

1. 先在 Agent 内部完成意图理解和参数整理
2. 确认 `projectId`、标题、学科、年级、源内容都已齐备
3. 再通过 MCP 调 Teaching Agent 的工具链
4. 最后把真实任务状态和下载链接返回给用户

如果你的系统已经依赖 Teaching Agent 的前端页面，则更常见的方式是：

1. 前端调用 `/ai/understand`
2. 前端或后端业务逻辑根据理解结果决定后续 REST 调用
3. 不要求前端自己理解或接入 MCP

## 15. 对接示例

### 15.1 游戏生成

1. 调 `create_game_job`
2. 拿到 `generationJobId`
3. 调 `upload_game_spec`
4. 轮询 `get_game_status`
5. 成功后调 `get_game_artifacts`
6. 取第一个 `artifactId`
7. 调 `get_game_download_url`
8. 返回下载链接

### 15.2 动画生成

1. 调 `create_animation_job`
2. 拿到 `generationJobId`
3. 调 `upload_animation_spec`
4. 轮询 `get_animation_status`
5. 成功后调 `get_animation_artifacts`
6. 取第一个 `artifactId`
7. 调 `get_animation_download_url`
8. 返回下载链接

## 16. 推荐客户端配置

如果 AI 客户端支持 JSON 形式的 MCP 配置，可以参考：

- [mcp-client-config.example.json](../docs/examples/mcp-client-config.example.json)

如果你使用 Docker 部署，再结合：

- [mcp-docker.md](../docs/mcp-docker.md)
