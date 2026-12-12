# Deploy Test Checklist

这份清单用于真实部署前后的最小验收，不替代 [deploy.md](deploy.md) 的完整说明。

## 1. 启动前确认

- 容器部署使用 `SPRING_PROFILES_ACTIVE=docker,deploy`；宿主机部署使用 `deploy` 或 `prod`
- 数据库、Redis 已可访问
- 如启用全文检索，Elasticsearch 已可访问，并设置 `SEARCH_PROVIDER=elasticsearch`
- 本地 secrets 文件已存在：仓库根目录 `config/application-secrets.yml`
- 默认低内存 stub 模式只需 bootstrap 管理员；真实验收模式需配置 OSS、ASR、AI、pptmaster-service（`COURSEWARE_RENDERER_PROVIDER=pptmaster`）
- 机器已安装：
  - `ffmpeg`
  - pptmaster-service 已启动且后端可访问（`PPTMASTER_BASE_URL` / `PPTMASTER_TOKEN`）

## 2. 启动应用

```bash
./mvnw spring-boot:run -Dspring-boot.run.profiles=deploy
```

## 3. 基础健康检查

```bash
curl -s http://127.0.0.1:8080/api/v1/health
curl -s http://127.0.0.1:8080/api/v1/system/capabilities
curl -s http://127.0.0.1:8080/api/v1/system/diagnostics/object-storage
curl -s http://127.0.0.1:8080/api/v1/system/diagnostics/ppt
curl -s http://127.0.0.1:8080/api/v1/system/diagnostics/media
```

目标结果：

- `health.dependencies.database=UP`
- `health.dependencies.redis=UP`
- 默认低内存模式允许 `searchEngine / object-storage / ppt / media` 为 stub/demo 状态
- 真实验收模式要求 `health.dependencies.searchEngine=UP`
- 真实验收模式要求 `system/diagnostics/object-storage.status=READY`
- 真实验收模式要求 `system/diagnostics/ppt.realPptxReady=true`
- 真实验收模式要求 `system/diagnostics/media.status=READY`

## 4. 管理员登录与刷新

本地 secrets 模板里的 bootstrap 管理员示例：

- username: `admin`
- password: `StrongPassword123!`

建议首次登录成功后立即改成你自己的正式密码。

```bash
LOGIN_RESPONSE=$(curl -s -X POST http://127.0.0.1:8080/api/v1/sessions \
  -H 'Content-Type: application/json' \
  -d '{"username":"admin","password":"StrongPassword123!"}')
echo "$LOGIN_RESPONSE"
```

登录成功后继续验证：

- `GET /users/me`
- `POST /sessions/refresh`
- `DELETE /sessions/current`

## 5. OSS 验收

至少完成一条：

- 上传 material 后拿 `GET /materials/{materialId}/access-link`
- 或生成 artifact 后拿 `GET /artifacts/{artifactId}/access-link`
- 或导出 fragments 后调用 `POST /projects/{projectId}/fragments/export`

验收点：

- 数据库里已落 `storageKey`
- access-link 可返回 `url`
- 目标对象可被下载
- fragments 导出时，返回的 `accessLink` 应是可下载的真实 OSS 签名 URL
- 下载后的 txt/json 内容与请求格式一致

建议补充一条 fragments 导出验收：

```bash
curl -X POST http://127.0.0.1:8080/api/v1/projects/{projectId}/fragments/export \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"format":"json","includeMetadata":true}'
```

## 6. PPTX 验收

至少完成一条：

- `COURSEWARE_MARKDOWN -> COURSEWARE_PPTX`

验收点：

- artifact type 为 `COURSEWARE_PPTX`
- access-link 可下载
- 下载文件可被 PowerPoint / Keynote 正常打开

## 7. FFmpeg / ASR 验收

至少完成一条：

- 音频文件 -> transcript segments
- 或 视频文件 -> 抽音频 -> transcript segments

验收点：

- transcript segments 非空
- 时间戳字段存在
- 失败时错误信息明确

## 8. Flyway 验收

- clean schema 下启动成功
- `deploy` 对已知 legacy checksum 漂移版本可默认自动 repair
- `prod` 默认不自动 repair
- `prod` 如需 repair，显式开启 `FLYWAY_AUTO_REPAIR_ENABLED=true` 前先备份并确认目标库状态

## 9. MCP 验收

如果服务器部署后还要对外提供 MCP 能力，至少补一条：

- 使用 [scripts/docker-mcp-stdio.sh](../scripts/docker-mcp-stdio.sh) 成功拉起 stdio MCP 进程
- MCP 客户端 `list tools` 可看到课件、游戏、动画三类工具
- 工具列表中包含 `get_game_download_url`
- 工具列表中包含 `get_animation_download_url`
- 至少完成一次 `create -> upload -> status -> artifacts -> download_url`

详细接入方式见：

- [mcp-docker.md](mcp-docker.md)

## 10. 测试完成后建议

- 立即轮换当前临时管理员密码
- 立即轮换聊天中暴露过的 OSS / ASR 密钥
