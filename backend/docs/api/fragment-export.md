# Fragment Export API

本文档描述当前已实现的 fragments 导出接口，重点补充真实项目联调、部署验收和 AI 对接建议。

正式接口定义已收录到：

- [openapi.yaml](../../backend/docs/api/openapi.yaml)
- [apifox-openapi-restful-optimized-errors.yaml](../../backend/docs/api/apifox-openapi-restful-optimized-errors.yaml)

## 1. 接口概览

- 方法：`POST`
- 路径：`/projects/{projectId}/fragments/export`
- 鉴权：`Bearer Token`
- 用途：将指定 project 下已解析 fragments 导出为 `txt` 或 `json` 文件，上传到对象存储并返回签名访问链接

## 2. 请求参数

路径参数：

- `projectId`：项目 ID，必填

请求体：

```json
{
  "format": "txt",
  "materialIds": ["mat_xxx"],
  "fragmentIds": ["frag_xxx"],
  "fileName": "lesson-fragments",
  "includeMetadata": true
}
```

字段说明：

- `format`：必填，仅支持 `txt` 或 `json`
- `materialIds`：可选，限定导出资料范围
- `fragmentIds`：可选，限定导出 fragment 范围
- `fileName`：可选，默认 `fragments-export`，会自动清洗非法字符并补扩展名
- `includeMetadata`：可选，仅对 `json` 生效，默认 `true`

筛选规则：

- 两个筛选字段都不传：导出当前项目全部 fragments
- 只传 `materialIds`：导出这些资料下的全部 fragments
- 只传 `fragmentIds`：导出这些 fragment，但仍强制限定在当前项目内
- 同时传 `materialIds` 与 `fragmentIds`：按交集导出

## 3. 响应结构

```json
{
  "code": 0,
  "message": "success",
  "traceId": "trace-xxx",
  "data": {
    "fileName": "lesson-fragments.txt",
    "mimeType": "text/plain",
    "fileSize": 1234,
    "storageKey": "projects/proj_xxx/exports/exp_xxx/lesson-fragments.txt",
    "accessLink": "https://teaching-agent-materials.oss-cn-hangzhou.aliyuncs.com/projects/proj_xxx/exports/exp_xxx/lesson-fragments.txt?Expires=xxx&OSSAccessKeyId=xxx&Signature=xxx",
    "expiresAt": "2026-03-30T10:00:00Z"
  }
}
```

字段说明：

- `fileName`：最终导出文件名
- `mimeType`：`text/plain` 或 `application/json`
- `fileSize`：导出文件字节数
- `storageKey`：对象存储 key
- `accessLink`：签名下载链接；在 `deploy/prod` 的 real OSS 模式下应为可直接下载的完整 OSS 签名 URL
- `expiresAt`：链接过期时间，默认生成后 6 小时

## 4. 导出内容格式

### 4.1 TXT

示例：

```txt
===== 来源资料 =====
资料名称: 静夜思教案.docx
文件类型: DOCX
解析片段数: 2

===== 内容片段 =====

[片段 1] HEADING
床前明月光，疑是地上霜。

[片段 2] PARAGRAPH
举头望明月，低头思故乡。
```

说明：

- 按资料分组输出
- 每个分组带资料标题、来源类型和本次导出的片段数
- 每个 fragment 输出 `sequenceNo`、`fragmentType` 和 `contentText`

### 4.2 JSON

示例见：

- [fragment-export-sample.json](../../backend/docs/demo-samples/fragment-export-sample.json)

说明：

- 始终包含：`projectId`、`exportedAt`、`totalFragments`、`fragments`
- `includeMetadata=true` 时额外包含 `materials`，且每条 fragment 带 `anchor`
- `includeMetadata=false` 时仅保留核心片段数据，便于 AI 侧做轻量消费

## 5. 错误语义

常见错误：

- `42201 VALIDATION_ERROR`
  - `format` 为空
  - `format` 不是 `txt/json`
- `40413 NO_FRAGMENTS_FOUND`
  - 当前 project 下没有可导出的 fragments
  - 传入的 `materialIds/fragmentIds` 过滤后结果为空
- `50002 EXPORT_STORAGE_FAILED`
  - 导出文件上传对象存储失败

## 6. 存储与访问

- 存储路径格式：`projects/{projectId}/exports/{exportId}/{fileName}`
- `exportId` 使用随机 ID，避免并发导出互相覆盖
- 下载链接通过 `ObjectStorageAdapter.signGetLink()` 生成
- 当前默认过期时间：`6 小时`

真实项目联调要求：

- `app.providers.object-storage=oss`
- `GET /system/diagnostics/object-storage` 返回 `READY`
- 返回的 `accessLink` 应为完整外部可访问 URL，而不是本地 mock 路径
- 下载后的文件内容应与请求的 `format` 一致

本地回归说明：

- `local/test` 环境仍可使用 mock object storage 做自动化测试
- 但这只用于开发回归，不作为真实部署验收口径

## 7. 联调示例

导出 txt：

```bash
curl -X POST http://localhost:8080/api/v1/projects/{projectId}/fragments/export \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"format":"txt"}'
```

导出 json：

```bash
curl -X POST http://localhost:8080/api/v1/projects/{projectId}/fragments/export \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"format":"json","includeMetadata":true}'
```

导出指定 fragment 子集：

```bash
curl -X POST http://localhost:8080/api/v1/projects/{projectId}/fragments/export \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"format":"json","fragmentIds":["frag_a","frag_b"],"includeMetadata":false}'
```
