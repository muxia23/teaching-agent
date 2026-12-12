# Codex 任务：实现小游戏和CSS动画生成 MCP Server

## 1. 任务标题

**实现小游戏和CSS动画生成 MCP Server - 扩展现有generation模块支持互动练习和CSS动画**

---

## 2. 背景

本项目是"多模态 AI 互动式教学智能体"的 Java 后端（Spring Boot 3.3 + Java 17）。

当前已实现：
- **PPT MCP Server** (`mcp/ppt/`) - 5个工具，封装课件 deck JSON → PPTX 渲染
- **DeckCoursewareRenderer** - deck JSON 经 pptmaster-service 转 PPTX / SVG

当前需求：
- **小游戏 MCP Server** - 封装游戏规格描述 → HTML5互动练习
- **CSS动画 MCP Server** - 封装动画规格描述 → CSS动画HTML
- AI 负责生成JSON格式的游戏/动画规格描述
- 后端负责渲染生成可播放的HTML内容

---

## 3. 目标

### 3.1 小游戏 MCP

新增 `mcp/game/` 包，提供以下工具：

| 工具名称 | 描述 |
|----------|------|
| `create_game_job` | 创建游戏生成任务 |
| `upload_game_spec` | 上传游戏规格描述(JSON) |
| `get_game_status` | 查询游戏生成状态 |
| `get_game_artifacts` | 获取游戏产物列表 |

### 3.2 CSS动画 MCP

新增 `mcp/animation/` 包，提供以下工具：

| 工具名称 | 描述 |
|----------|------|
| `create_animation_job` | 创建动画生成任务 |
| `upload_animation_spec` | 上传动画规格描述(JSON) |
| `get_animation_status` | 查询动画生成状态 |
| `get_animation_artifacts` | 获取动画产物列表 |

---

## 4. 技术要求

### 4.1 技术栈

| 组件 | 选择 |
|------|------|
| Spring Boot | 3.3.x |
| Java | 17 |
| Spring AI MCP | `spring-ai-starter-mcp-server` |
| 传输协议 | STDIO (本地) |
| 构建工具 | Maven |

### 4.2 项目结构

```
src/main/java/com/teachingagent/
├── generation/
│   ├── renderer/
│   │   ├── GameRenderer.java              # 新增：游戏渲染器接口
│   │   ├── Html5GameRenderer.java        # 新增：HTML5游戏渲染实现
│   │   └── CssAnimationRenderer.java      # 新增：CSS动画渲染实现
│   ├── enums/
│   │   └── GenerationSourceType.java     # 扩展：新增 GAME_HTML5, ANIMATION_CSS
│   └── enums/
│       └── GenerationOutputType.java      # 扩展：新增 GAME, ANIMATION
│
├── mcp/
│   ├── common/                            # 已存在：复用
│   ├── ppt/                              # 已存在：复用
│   ├── game/                             # 新增
│   │   ├── GameMcpTools.java
│   │   └── GameBackendClient.java
│   └── animation/                         # 新增
│       ├── AnimationMcpTools.java
│       └── AnimationBackendClient.java
```

### 4.3 输出格式

| 类型 | 渲染器 | sourceType | outputType | 产物格式 |
|------|--------|------------|------------|----------|
| PPT课件 | DeckCoursewareRenderer | COURSEWARE_DECK_JSON | COURSEWARE | PPTX |
| 小游戏 | Html5GameRenderer | GAME_HTML5 | GAME | HTML |
| CSS动画 | CssAnimationRenderer | ANIMATION_CSS | ANIMATION | HTML |

---

## 5. 游戏规格详细定义

### 5.1 create_game_job

**描述**：创建一个新的游戏生成任务

**输入参数**：

| 参数名 | 类型 | 必填 | 说明 |
|--------|------|------|------|
| `projectId` | string | 是 | 项目ID，格式如 `proj_xxx` |
| `title` | string | 是 | 游戏标题，如"古诗配对练习" |
| `subject` | string | 否 | 学科，如"语文" |
| `grade` | string | 否 | 年级，如"高一" |

**返回结果**：

```json
{
  "success": true,
  "data": {
    "generationJobId": "gj_xxx",
    "status": "ACCEPTED",
    "title": "古诗配对练习"
  }
}
```

**说明**：
- `outputType` 设置为 `GAME`
- 调用后端 API：`POST /api/v1/projects/{projectId}/generation-jobs`

---

### 5.2 upload_game_spec

**描述**：上传游戏规格描述 JSON

**输入参数**：

| 参数名 | 类型 | 必填 | 说明 |
|--------|------|------|------|
| `generationJobId` | string | 是 | 生成任务ID |
| `gameSpec` | string | 是 | 游戏规格描述 JSON |

**gameSpec 示例**：

```json
{
  "gameType": "DRAG_MATCH",
  "title": "古诗配对练习",
  "items": [
    {
      "id": "q1",
      "question": "《静夜思》",
      "options": ["床前明月光，疑是地上霜", "举头望明月，低头思故乡", "春眠不觉晓"],
      "correctAnswer": "床前明月光，疑是地上霜",
      "type": "drag"
    },
    {
      "id": "q2",
      "question": "《春晓》",
      "options": ["春眠不觉晓", "处处闻啼鸟", "夜来风雨声", "花落知多少"],
      "correctAnswer": "春眠不觉晓",
      "type": "drag"
    }
  ],
  "settings": {
    "timeLimit": 300,
    "showScore": true,
    "shuffleQuestions": true,
    "passingScore": 60
  }
}
```

**支持的 gameType**：

| gameType | 说明 | 玩法 |
|----------|------|------|
| `DRAG_MATCH` | 拖拽配对 | 将问题拖拽到正确答案 |
| `MULTIPLE_CHOICE` | 多选题 | 选择所有正确答案 |
| `SINGLE_CHOICE` | 单选题 | 选择唯一正确答案 |
| `FILL_BLANK` | 填空题 | 输入正确答案 |
| `ORDER_SORT` | 排序题 | 按正确顺序排列 |

**返回结果**：

```json
{
  "success": true,
  "data": {
    "sourceId": "gsrc_xxx",
    "generationJobId": "gj_xxx",
    "sourceType": "GAME_HTML5",
    "status": "UPLOADED"
  }
}
```

---

### 5.3 get_game_status

**描述**：查询游戏生成任务的状态

**输入参数**：

| 参数名 | 类型 | 必填 | 说明 |
|--------|------|------|------|
| `generationJobId` | string | 是 | 生成任务ID |

**返回结果**：

```json
{
  "success": true,
  "data": {
    "generationJobId": "gj_xxx",
    "status": "SUCCEEDED",
    "progress": 100,
    "resultSummary": "Generated HTML5 drag-match game",
    "createdAt": "2026-04-11T10:00:00Z",
    "updatedAt": "2026-04-11T10:01:00Z"
  }
}
```

---

### 5.4 get_game_artifacts

**描述**：获取游戏生成任务关联的产物列表

**输入参数**：

| 参数名 | 类型 | 必填 | 说明 |
|--------|------|------|------|
| `generationJobId` | string | 是 | 生成任务ID |

**返回结果**：

```json
{
  "success": true,
  "data": {
    "items": [
      {
        "artifactId": "art_xxx",
        "artifactType": "GAME_HTML",
        "fileName": "古诗配对练习.html",
        "fileSize": 65536,
        "status": "SUCCESS",
        "createdAt": "2026-04-11T10:01:00Z"
      }
    ],
    "total": 1
  }
}
```

---

## 6. CSS动画规格详细定义

### 6.1 create_animation_job

**描述**：创建一个新的CSS动画生成任务

**输入参数**：

| 参数名 | 类型 | 必填 | 说明 |
|--------|------|------|------|
| `projectId` | string | 是 | 项目ID |
| `title` | string | 是 | 动画标题，如"标题淡入动画" |
| `subject` | string | 否 | 学科 |
| `grade` | string | 否 | 年级 |

**返回结果**：

```json
{
  "success": true,
  "data": {
    "generationJobId": "gj_xxx",
    "status": "ACCEPTED",
    "title": "标题淡入动画"
  }
}
```

**说明**：
- `outputType` 设置为 `ANIMATION`

---

### 6.2 upload_animation_spec

**描述**：上传CSS动画规格描述 JSON

**输入参数**：

| 参数名 | 类型 | 必填 | 说明 |
|--------|------|------|------|
| `generationJobId` | string | 是 | 生成任务ID |
| `animationSpec` | string | 是 | 动画规格描述 JSON |

**animationSpec 示例**：

```json
{
  "animationType": "ENTRANCE",
  "title": "古诗赏析动画",
  "elements": [
    {
      "id": "title",
      "selector": ".poem-title",
      "animation": "fadeInUp",
      "duration": "0.8s",
      "delay": "0s",
      "easing": "ease-out"
    },
    {
      "id": "author",
      "selector": ".poem-author",
      "animation": "fadeIn",
      "duration": "0.6s",
      "delay": "0.3s",
      "easing": "ease-in"
    },
    {
      "id": "content",
      "selector": ".poem-content",
      "animation": "slideInLeft",
      "duration": "1s",
      "delay": "0.6s",
      "easing": "ease-out"
    }
  ],
  "settings": {
    "loop": false,
    "autoplay": true,
    "backgroundColor": "#f5f5f5"
  }
}
```

**支持的 animationType**：

| animationType | 说明 |
|---------------|------|
| `ENTRANCE` | 入场动画 |
| `EXIT` | 退场动画 |
| `ATTENTION` | 强调动画 |
| `BACKGROUND` | 背景动画 |

**支持的 animation 值**：

| animation | 说明 |
|------------|------|
| `fadeIn` | 淡入 |
| `fadeInUp` | 向上淡入 |
| `fadeInDown` | 向下淡入 |
| `slideInLeft` | 从左滑入 |
| `slideInRight` | 从右滑入 |
| `bounce` | 弹跳 |
| `pulse` | 脉冲 |
| `shake` | 抖动 |

**返回结果**：

```json
{
  "success": true,
  "data": {
    "sourceId": "gsrc_xxx",
    "generationJobId": "gj_xxx",
    "sourceType": "ANIMATION_CSS",
    "status": "UPLOADED"
  }
}
```

---

### 6.3 get_animation_status

**描述**：查询CSS动画生成任务的状态

**输入参数**：

| 参数名 | 类型 | 必填 | 说明 |
|--------|------|------|------|
| `generationJobId` | string | 是 | 生成任务ID |

**返回结果**：

```json
{
  "success": true,
  "data": {
    "generationJobId": "gj_xxx",
    "status": "SUCCEEDED",
    "progress": 100,
    "resultSummary": "Generated CSS animation HTML",
    "createdAt": "2026-04-11T10:00:00Z",
    "updatedAt": "2026-04-11T10:01:00Z"
  }
}
```

---

### 6.4 get_animation_artifacts

**描述**：获取动画生成任务关联的产物列表

**输入参数**：

| 参数名 | 类型 | 必填 | 说明 |
|--------|------|------|------|
| `generationJobId` | string | 是 | 生成任务ID |

**返回结果**：

```json
{
  "success": true,
  "data": {
    "items": [
      {
        "artifactId": "art_xxx",
        "artifactType": "ANIMATION_HTML",
        "fileName": "标题淡入动画.html",
        "fileSize": 8192,
        "status": "SUCCESS",
        "createdAt": "2026-04-11T10:01:00Z"
      }
    ],
    "total": 1
  }
}
```

---

## 7. 实现要求

### 7.1 渲染器接口设计

**GameRenderer.java**：

```java
package com.teachingagent.generation.renderer;

public interface GameRenderer {
    boolean supports(String sourceType);

    RenderedArtifact render(GenerationRenderRequest request);

    // 支持的游戏类型
    default Set<String> supportedGameTypes() {
        return Set.of("DRAG_MATCH", "MULTIPLE_CHOICE", "SINGLE_CHOICE", "FILL_BLANK", "ORDER_SORT");
    }
}
```

**CssAnimationRenderer.java**：

```java
package com.teachingagent.generation.renderer;

public interface CssAnimationRenderer {
    boolean supports(String sourceType);

    RenderedArtifact render(GenerationRenderRequest request);
}
```

### 7.2 Html5GameRenderer 实现要点

生成的HTML必须：
- 包含完整的 `<!DOCTYPE html>` 结构
- 内嵌所有 CSS 和 JavaScript
- 支持触摸屏和鼠标操作
- 支持答题计时
- 支持分数统计
- 生成可离线运行的单HTML文件

输出示例结构：

```html
<!DOCTYPE html>
<html>
<head>
  <style>/* 游戏样式 */</style>
</head>
<body>
  <div id="game-container">
    <!-- 游戏内容 -->
  </div>
  <script>/* 游戏逻辑 */</script>
</body>
</html>
```

### 7.3 CssAnimationRenderer 实现要点

生成的HTML必须：
- 包含完整的 CSS Keyframes 动画定义
- 使用 HTML + CSS 实现动画效果
- 支持 autoplay 和 loop 配置
- 生成可嵌入其他页面的 HTML 片段

输出示例结构：

```html
<!DOCTYPE html>
<html>
<head>
  <style>
    @keyframes fadeInUp { ... }
    @keyframes slideInLeft { ... }
    .poem-title { animation: fadeInUp 0.8s ease-out; }
  </style>
</head>
<body>
  <!-- 动画元素 -->
</body>
</html>
```

### 7.4 枚举扩展

**GenerationSourceType.java 新增**：

```java
GAME_HTML5,      // HTML5游戏
ANIMATION_CSS,   // CSS动画
```

**GenerationOutputType.java 新增**：

```java
GAME,       // 游戏
ANIMATION,  // 动画
```

### 7.5 代码复用

| 组件 | 可复用 | 说明 |
|------|--------|------|
| `GenerationBackendClientSupport` | ✅ | 复用公共后端调用 |
| `GenerationToolModels` | ✅ | 复用通用模型 |
| `McpBackendProperties` | ✅ | 复用配置 |
| `McpToolException` | ✅ | 复用异常 |
| `ToolCallbackProvider` | ✅ | 扩展注册 |

### 7.6 配置扩展

在 `application-mcp.yml` 中新增：

```yaml
app:
  mcp:
    ppt:
      # 已存在配置...
    game:
      max-spec-bytes: ${GAME_MCP_MAX_SPEC_BYTES:1048576}   # 1MB
    animation:
      max-spec-bytes: ${ANIMATION_MCP_MAX_SPEC_BYTES:524288}  # 512KB
```

---

## 8. 禁止事项

1. **不要**修改现有的 `ppt` MCP 代码
2. **不要**修改 `GenerationBackendClientSupport` 的公共接口
3. **不要**创建新的数据库表
4. **不要**修改后端 API 接口路径
5. **不要**直接在 MCP Server 中实现游戏/动画渲染逻辑

---

## 9. 验收标准

### 9.1 小游戏验收

| 验收条件 |
|----------|
| `create_game_job` 能成功创建任务，outputType 为 GAME |
| `upload_game_spec` 能上传游戏规格 JSON |
| `get_game_status` 能查询生成状态 |
| `get_game_artifacts` 能获取产物列表 |
| 生成的 HTML5 游戏可正常加载和游玩 |

### 9.2 CSS动画验收

| 验收条件 |
|----------|
| `create_animation_job` 能成功创建任务，outputType 为 ANIMATION |
| `upload_animation_spec` 能上传动画规格 JSON |
| `get_animation_status` 能查询生成状态 |
| `get_animation_artifacts` 能获取产物列表 |
| 生成的 CSS 动画可正常播放 |

### 9.3 共存验收

| 验收条件 |
|----------|
| PPT、游戏、动画 MCP 同时可用 |
| 工具总数应为 13 个（PPT 5 + 游戏 4 + 动画 4） |

---

## 10. 风险提醒

1. **JSON解析**：游戏/动画规格是字符串格式的JSON，需要验证 JSON 合法性
2. **异步生成**：游戏/动画生成是异步的，需要轮询状态
3. **大小限制**：需要验证规格 JSON 不超过配置限制
4. **浏览器兼容**：生成的 HTML5 游戏需要兼容主流浏览器
5. **移动端支持**：需要支持触摸屏操作

---

## 11. 输出要求

完成代码后，请输出：

1. **新增文件列表**
2. **修改文件列表**（枚举扩展等）
3. **启动验证命令**
4. **测试用例**（可选）
5. **已知问题**（如有）
