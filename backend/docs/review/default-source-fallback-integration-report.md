# 默认源文件回退功能 — 前端联调测试报告

**测试时间**：2026-04-17  
**测试人员**：Kimi Code CLI (自动化联调脚本)  
**后端版本**：teaching-agent-backend 0.0.1-SNAPSHOT (local profile)  
**测试脚本**：`scripts/default-source-fallback-integration-test.py`

---

## 1. 测试目的

模拟前端联调，验证后端 **"默认源文件回退"** 功能是否正常工作：

- 当前端调用 `POST /generation-jobs/{id}/sources` **不上传 file** 时，系统应自动加载预置的默认源文件；
- 默认源文件的主题应为 **"红黑树"**；
- 各类生成任务（COURSEWARE / GAME / ANIMATION）应能正常渲染并产出对应产物；
- 产物 sourceType 与任务类型应保持一致。

---

## 2. 测试环境

| 组件 | 版本 / 说明 |
|------|-------------|
| JDK | OpenJDK 17.0.15 (Homebrew) |
| Spring Boot | 3.3.5 |
| 数据库 | MySQL 8.4 (Docker Compose) |
| 缓存 | Redis 7.2 (Docker Compose) |
| 对象存储 | Mock (stub provider) |
| 生成引擎 | Mock (stub provider) |
| 服务端点 | `http://localhost:8080/api/v1` |


---

## 3. 测试步骤

脚本按以下顺序串行执行（同一项目内不允许并发运行中的生成任务）：

1. **登录**：`POST /sessions` → 获取 `accessToken`（账号：`teacher01` / `123456`）
2. **创建项目**：`POST /projects`
3. **创建生成任务**：`POST /projects/{projectId}/generation-jobs`
   - 分别创建 3 类任务：`COURSEWARE`、`GAME`、`ANIMATION`
   - 请求体均包含 `sourceSelection: {"mode": "UPLOAD"}` 与 `renderOptions: {"theme": "stage2"}`
4. **触发默认源回退**：`POST /generation-jobs/{jobId}/sources`
   - **不上传 `file`**，仅提交 `multipart/form-data` 字段 `autoStartRender=true`
   - `sourceType` 字段**不传**（验证后端自动推断）
5. **轮询任务状态**：`GET /generation-jobs/{jobId}`，每 2 秒一次，直到状态为终态
6. **查询产物**：`GET /generation-jobs/{jobId}/artifacts`
7. **下载并校验产物内容**：通过 `GET /artifacts/{artifactId}/access-link` 获取下载链接，验证内容是否包含 "红黑树"

---

## 4. 验证结果

### 4.1 汇总

| 检查项 | 结果 |
|--------|------|
| COURSEWARE 默认文件名 = `courseware.md` | ✅ 通过 |
| GAME 默认文件名 = `game.html` | ✅ 通过 |
| ANIMATION 默认文件名 = `animation.html` | ✅ 通过 |
| 默认内容主题 = "红黑树" | ✅ 通过 |
| 任务最终状态 = `SUCCEEDED` | ✅ 通过 (3/3) |
| 返回的 sourceType 与产物类型匹配 | ✅ 通过 |

### 4.2 详细记录

#### COURSEWARE

- **Job ID**：`gj_536f4aec0739`
- **Source ID**：`gsrc_07da82aab9a4`
- **默认源文件名**：`courseware.md`
- **默认 sourceType**：`COURSEWARE_MARKDOWN`
- **任务状态**：`SUCCEEDED`（轮询 2 次，约 4 秒）
- **产物数量**：1
- **产物 MIME**：`text/html`
- **内容主题校验**：✅ 通过（文本内容包含 "红黑树"）
- **产物 sourceType**：`COURSEWARE_MARKDOWN` ✅ 匹配

#### GAME

- **Job ID**：`gj_9c16bff1a088`
- **Source ID**：`gsrc_789e00b8bf47`
- **默认源文件名**：`game.html`
- **默认 sourceType**：`GAME_HTML`
- **任务状态**：`SUCCEEDED`（轮询 2 次，约 4 秒）
- **产物数量**：1
- **产物 MIME**：`text/html`
- **内容主题校验**：✅ 通过（文本内容包含 "红黑树"）
- **产物 sourceType**：`GAME_HTML` ✅ 匹配

#### ANIMATION

- **Job ID**：`gj_1a56794511ff`
- **Source ID**：`gsrc_82dd84824885`
- **默认源文件名**：`animation.html`
- **默认 sourceType**：`ANIMATION_HTML`
- **任务状态**：`SUCCEEDED`（轮询 2 次，约 4 秒）
- **产物数量**：1
- **产物 MIME**：`text/html`
- **内容主题校验**：✅ 通过（文本内容包含 "红黑树"）
- **产物 sourceType**：`ANIMATION_HTML` ✅ 匹配

---

## 5. 发现问题与修复

### 5.1 编译错误（已修复）

在重新启动应用时，遇到 `pdfbox` 3.x API 变更导致的编译失败：

```
Loader.loadPDF(java.io.InputStream) 方法不存在
```

**修复方式**：将 `TikaParseEngineAdapter.java` 和 `PdfBoxPageExtractorAdapter.java` 中的 `Loader.loadPDF(inputStream)` 改为 `Loader.loadPDF(inputStream.readAllBytes())`。

同时修复了相关测试代码中 `any()` 匹配器因方法重载导致的引用不明确问题。

---

## 6. 结论

**默认源文件回退功能验证通过。**

后端在接收到 `POST /generation-jobs/{id}/sources` 且 **未上传 file** 的请求时，能够正确回退到系统预置的默认源文件：

- `COURSEWARE` → `courseware.md` (`COURSEWARE_MARKDOWN`)
- `GAME` → `game.html` (`GAME_HTML`)
- `ANIMATION` → `animation.html` (`ANIMATION_HTML`)

所有 3 类任务均能在数秒内渲染成功，产物内容主题确认为 **"红黑树"**，任务终态均为 `SUCCEEDED`，产物 `sourceType` 与任务类型一致。

---

## 7. 附件

- 联调脚本：`scripts/default-source-fallback-integration-test.py`
- 应用日志：`/tmp/teaching-agent-app.log`
