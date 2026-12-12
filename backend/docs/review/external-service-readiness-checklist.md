# 外部服务接入前检查清单

## 1. 文档目的

本清单用于判断当前代码是否已经具备“进入真实外部服务接入阶段”的工程前提。

这里判断的不是“业务是否全部做完”，而是判断：
- 抽象是否正确
- 边界是否清楚
- 异步是否安全
- 回退是否存在
- 配置是否可切换
- 后续接 OSS / Elasticsearch / Tika / pptmaster-service / docx4j 时，是否会大面积返工

---

## 2. 基础可运行性检查

### 检查项
1. 项目能否编译通过
2. Spring 容器是否可启动
3. 关键配置是否能加载
4. MyBatis / Flyway / Redis / MySQL 基础链路是否未被破坏
5. 是否保留默认本地开发可运行路径

### 通过标准
- `./mvnw -q -DskipTests compile` 可通过
- 至少一组基础测试可运行
- 没有明显 Bean 冲突、循环依赖、配置缺失导致的硬失败

### 常见阻塞
- provider 装配冲突
- 配置写死
- 某个外部 SDK 被强绑定为必需依赖
- service 相互循环依赖

---

## 3. Source of Truth 一致性检查

### 检查项
1. Controller 路径是否与 OpenAPI 一致
2. 返回结构是否与统一响应模型一致
3. 长耗时流程是否仍按 job resource 建模
4. materials / parse-jobs / fragments / generation-jobs / artifacts / interactive-resources / transcription-sessions 的资源边界是否清楚

### 通过标准
- 不擅自新增动作型接口
- 不破坏既有资源语义
- 主要 DTO 字段命名与 OpenAPI 一致

### 常见阻塞
- controller 路径和 OpenAPI 不一致
- response 字段命名与文档脱节
- 用 `/doParse`、`/startGenerate` 这类动作接口替代 job resource

---

## 4. 模块边界检查

### 检查项
1. `infra` 是否承担外部接入边界
2. `material / parse / fragment / generation / artifact / transcription / interactive` 是否职责明确
3. controller 是否只负责请求接入，不承担复杂业务编排
4. 第三方实现是否散落在业务模块内部

### 通过标准
- 业务模块依赖抽象接口
- 外部 provider 实现优先落在 `infra`
- 模块之间通过 service / domain 边界协作，不直接越层

### 常见阻塞
- material 直接写 OSS 逻辑
- parse 直接写 Tika / OCR / FFmpeg 细节
- generation 直接耦合 docx4j 或 pptmaster-service 的实现细节
- fragment 既负责数据库查询又负责 ES 索引管理且没有分层

---

## 5. Storage 接入前检查

### 检查项
1. 是否已有 StorageProvider 抽象
2. 是否存在 local/mock fallback
3. material、artifact、parse、generation 是否通过统一存储抽象访问文件
4. 是否具备 access-link 的统一生成能力
5. 是否有统一的 objectKey / path / file metadata 管理方式

### 通过标准
- local 可运行
- OSS 可以作为后续新增实现，而不是推翻现有结构
- 文件元数据至少可追踪文件名、MIME 类型、大小、存储位置

### 常见阻塞
- 文件路径硬编码
- material 和 artifact 各自实现一套文件读写
- parse 直接读本地绝对路径
- generation 输出文件没有统一回存储入口

---

## 6. Search 接入前检查

### 检查项
1. 是否已有 FragmentSearchProvider 或等价抽象
2. fragment 主数据是否稳定
3. fragment 查询和 fragment 检索是否职责分开
4. sequenceNo 或等价排序字段是否可预测
5. 检索结果是否保留来源追踪字段

### 通过标准
- fragment 数据库结构可以作为 ES 可重建数据源
- 检索结果能追踪到 fragmentId、materialId、parseJobId、sequenceNo、锚点信息
- parse 失败不会遗留旧 fragment

### 常见阻塞
- fragment 只有纯文本，没有来源字段
- 检索结果无法回溯
- 排序不稳定
- 查询和检索混在一个 service 中且没有抽象边界

---

## 7. Parse 接入前检查

### 检查项
1. parse-job 是否资源化建模
2. 创建任务和执行任务是否解耦
3. 是否在事务提交后再启动异步
4. 解析结果是否统一落为 fragment
5. parse 失败时是否清理本次旧数据
6. 不同文件类型的解析路由是否清楚

### 通过标准
- createParseJob 只负责建任务
- 执行逻辑由 async runner 或调度器推进
- fragment 持久化入口统一
- 为 Tika / POI / OCR / FFmpeg / ASR 预留接入位

### 常见阻塞
- 事务内直接触发异步
- parse service 中散落大量文件类型分支
- 失败重试导致重复 fragment
- 旧 fragment 与新 fragment 混杂

---

## 8. Transcription 接入前检查

### 检查项
1. transcription-session 是否独立建模
2. 会话状态机是否清晰
3. segment 是否独立持久化
4. 是否预留 AsrProvider 抽象
5. 实时 WebSocket 接入是否与业务层解耦

### 通过标准
- fun-asr-realtime 可以后续落到 infra.transcription
- 业务层只处理 session 和结果，不直接耦合 ASR SDK 细节

### 常见阻塞
- transcription service 直接持有底层 SDK 长连接逻辑
- session 和 segment 混写
- 缺乏清晰状态字段和错误处理

---

## 9. Generation 接入前检查

### 检查项
1. generation-job 是否与 artifact 分离
2. generation 输入来源是否可追踪
3. 是否有 mock renderer
4. 生成结果是否统一由 artifact 记录
5. 是否预留课件渲染器抽象

### 通过标准
- generation-job 负责状态与输入摘要
- artifact 负责结果元数据与访问方式
- mock -> pptmaster-service / docx4j 的演进路径清晰

### 常见阻塞
- generation-job 和 artifact 混成一张表或一组对象
- 输出文件没有独立记录
- 生成器直接改业务数据表
- 没有 mock fallback

---

## 10. Interactive 交付检查

### 检查项
1. interactive-resource 是否以链接资源建模
2. 是否支持与 project / generation-job / artifact 绑定
3. 是否不把 H5P / Rive 嵌入文件导出链路

### 通过标准
- interactive-resource 是交付资源，而不是生成引擎内部步骤
- 链接型交付与文档型产物边界清楚

---

## 11. 配置与 profile 检查

### 检查项
1. provider 是否支持配置切换
2. 默认本地开发是否不依赖云密钥
3. application 配置是否有清晰命名
4. 外部能力是否可选启用

### 通过标准
- local/mock 为默认安全路径
- 真实 provider 接入后仍能退回本地运行
- 不存在“不开通 OSS/ES 就无法启动”的设计

### 常见阻塞
- provider 写死
- 没有 profile
- 配置命名混乱
- 某个外部依赖初始化即失败

---

## 12. 测试与验证检查

### 检查项
1. provider 抽象是否有最小测试
2. 关键 service 是否可验证
3. 事务 / 异步链路是否有回归测试或最小验证
4. 当前是否有可执行验证命令

### 通过标准
- 至少可以验证编译、基础测试、关键链路测试
- 高风险链路可复现，不完全依赖人工推断

### 常见阻塞
- 只有代码没有验证方式
- 修改了事务链路但没任何回归测试
- provider 增加后缺乏装配测试