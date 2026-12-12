# 配置结构说明

本文说明当前项目的真实配置层次，重点是把“Spring Boot 配置”和“Docker 部署编排配置”拆清楚。  
当前项目现在推荐完全走 YAML-first：

- Spring Boot 侧配置以 `application*.yml` 为主
- 敏感配置统一收口到 `application-secrets.yml`
- Docker 部署编排以 `docker-compose.yml` 为主
- `.env` 只作为 Docker Compose 变量替换的可选辅助，不是唯一配置入口

## 1. 配置文件分层

### 1.1 Spring Boot 基础配置

- [src/main/resources/application.yml](../src/main/resources/application.yml)

职责：

- 声明基础默认值
- 定义 `server.servlet.context-path`
- 定义 `spring.config.import`
- 引入 `application-secrets.yml`

当前会自动尝试加载：

- `./application-secrets.yml`
- `./application-secrets.yaml`
- `./config/application-secrets.yml`
- `./config/application-secrets.yaml`

这意味着：

- 本地直接运行时，可以放在仓库根目录
- Docker 运行时，推荐挂载到 `config/application-secrets.yml`

### 1.2 Spring Boot profile 配置

- [src/main/resources/application-local.yml](../src/main/resources/application-local.yml)
- [src/main/resources/application-local-real.yml](../src/main/resources/application-local-real.yml)
- [src/main/resources/application-docker.yml](../src/main/resources/application-docker.yml)
- [src/main/resources/application-deploy.yml](../src/main/resources/application-deploy.yml)
- [src/main/resources/application-mcp.yml](../src/main/resources/application-mcp.yml)

职责：

- `local`：本地基础默认值
- `local-real`：本地真实 provider 组合
- `docker`：容器内部运行默认值
- `deploy`：真实部署优先的 provider 组合
- `mcp`：MCP stdio server 配置

建议理解为：

- `application.yml` 负责“全局骨架”
- `application-*.yml` 负责“场景化默认值”
- `application-secrets.yml` 负责“你自己的真实参数”

### 1.3 敏感配置

- [application-secrets.example.yml](../application-secrets.example.yml)

真实部署时建议复制为：

- `config/application-secrets.yml`

这里适合放：

- OSS 密钥
- ASR 密钥
- AI base-url / api-key
- bootstrap 管理员
- 你希望统一写进 YAML 的 Spring Boot 覆盖项

### 1.4 Docker 编排配置

- [docker-compose.yml](../docker-compose.yml)
- [docker-compose.deploy.yml](../docker-compose.deploy.yml)

职责：

- `docker-compose.yml`：单机主入口，也是当前推荐服务器入口
- `docker-compose.deploy.yml`：兼容旧脚本的等价入口

这两份文件属于“部署编排 YAML”，不是 Spring Boot 配置文件，但仍是你项目 YAML 配置体系的一部分。

## 2. 推荐配置职责划分

推荐按下面方式维护：

### 2.1 写进 `docker-compose*.yml` 的内容

- 容器服务编排
- 端口映射
- 容器名
- volume 挂载
- 基础依赖服务名
- 非敏感运行参数
- profile 组合

例如：

- `SPRING_PROFILES_ACTIVE`
- `DB_HOST`
- `REDIS_HOST`
- `ELASTICSEARCH_ENDPOINT`
- `APP_PORT`

### 2.2 写进 `config/application-secrets.yml` 的内容

- OSS `access-key-id / access-key-secret`
- ASR `api-key`
- AI `api-key`
- bootstrap 用户
- 需要统一保存在 YAML 中的敏感覆盖项

### 2.3 `.env` 的角色

`.env` 不是必须。  
当前仓库里保留 `.env.docker.example` 和 `.env.deploy.example`，更适合作为：

- Docker Compose 变量替换模板
- 多环境快速切换模板
- 团队协作时的参数清单

如果你坚持“统一以 YAML 为主”，完全可以：

1. 直接维护 `docker-compose.yml` / `docker-compose.deploy.yml`
2. 只保留 `config/application-secrets.yml`
3. 不依赖 `.env`

## 3. MCP 配置放在哪里

MCP 相关默认值定义在：

- [src/main/resources/application-mcp.yml](../src/main/resources/application-mcp.yml)

包括：

- `app.mcp.ppt.backend-base-url`
- `app.mcp.ppt.connect-timeout`
- `app.mcp.ppt.read-timeout`
- `app.mcp.ppt.max-source-bytes`
- `app.mcp.ppt.artifact-page-size`
- `app.mcp.ppt.auth.*`
- `app.mcp.game.max-spec-bytes`
- `app.mcp.animation.max-spec-bytes`

推荐策略：

- 默认值保持在 `application-mcp.yml`
- 如果需要针对真实环境覆盖，优先在启动 MCP 的命令参数或环境变量中传入
- 如果你要把这些值统一收口到 YAML，也可以在 `config/application-secrets.yml` 中显式维护同名配置

MCP Docker 接入细节见：

- [mcp-docker.md](../docs/mcp-docker.md)

## 4. 推荐的 YAML-first 部署方式

最贴合当前项目结构的方式是：

1. 维护 `docker-compose.yml`
2. 需要更强部署边界时叠加 `docker-compose.deploy.yml`
3. 维护 `config/application-secrets.yml`
4. 用 `docker compose up -d --build` 启动

也就是：

```text
docker-compose.yml
config/application-secrets.yml
```

这两处就是当前服务器部署最核心的 YAML 配置面。`docker-compose.deploy.yml` 只保留给旧脚本兼容。
