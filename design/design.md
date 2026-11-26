# 课程学习笔记协同与智能摘要平台 —— 系统设计文档（Design）

| 项目 | 内容 |
| --- | --- |
| 文档版本 | v1.0（设计草案） |
| 对应需求 | `proposal.md` v1.1 |
| 对应用例 | `use-case.puml`（覆盖 proposal §3.1–§3.4） |
| 编写日期 | 2026-11-25 |

---

## 1. 目标与约束

| 目标 | 架构落点 |
| --- | --- |
| G1 实时协同无冲突 | Yjs（CRDT）客户端合并 + 协同服务广播，服务端不做冲突仲裁 |
| G2 摘要与综述 | AI 适配层 + 异步队列 + Map-Reduce + 结果缓存 |
| G3 问答可溯源 | 分块向量化 + 混合召回 + 来源编号回填 |
| G4 课程知识库与检索 | 课程 / 章节 / 标签三级组织 + MySQL FULLTEXT（ngram） |
| G5 默认私有、显式授权 | 笔记四级可见性 + 统一资源鉴权切面 + 版本快照 |

**约束**：单机部署（`docker compose up -d`，30 分钟可复现）；小团队、工期约 8 周；技术栈以 proposal §5 为准，偏离须记 ADR；200 并发 / 1 万篇笔记（首屏 < 2s、接口 < 300ms、搜索 < 500ms、摘要 < 30s）；中文优先。

**原则**：先单体后拆分；复杂度放在边界（协同交给 CRDT 库、AI 交给适配层）；降级优先于报错；AI 产出可溯源、可编辑、可丢弃。

---

## 2. 架构总览

```mermaid
flowchart TB
    subgraph Browser["浏览器（Vue 3 SPA）"]
        UI["业务页面<br/>Element Plus"]
        ED["编辑器<br/>TipTap（ProseMirror）"]
        YC["Yjs 文档<br/>+ 本地缓存"]
        UI --- ED --- YC
    end

    subgraph Edge["接入层"]
        NGX["Nginx<br/>TLS · 静态资源 · 限流 · WS 升级"]
    end

    subgraph Runtime["应用层"]
        API["Spring Boot 3<br/>REST /api/v1 · SSE"]
        WSS["协同服务（Node.js）<br/>/ws/collab"]
        WRK["AI Worker<br/>异步任务消费"]
    end

    subgraph Data["数据层"]
        MYSQL[("MySQL 8.0<br/>业务主数据 · FULLTEXT")]
        REDIS[("Redis 7<br/>会话 · 缓存 · 协同状态 · Stream")]
        MINIO[("MinIO<br/>图片 · 附件 · 资料")]
        VEC[("pgvector<br/>分块向量")]
    end

    subgraph Ext["外部服务"]
        LLM["大模型服务<br/>OpenAI 兼容协议"]
    end

    Browser --> NGX
    NGX --> API
    NGX --> WSS
    API --> MYSQL
    API --> REDIS
    API --> MINIO
    API --> VEC
    API -. 入队 .-> REDIS
    REDIS -. 消费 .-> WRK
    WSS --> REDIS
    WSS --> MYSQL
    WRK --> MYSQL
    WRK --> VEC
    WRK --> LLM
```

**分层**：`controller`（校验、鉴权、限流）→ `service`（用例编排、事务、权限判定）→ `domain`（不变量：可见性、角色、配额）→ `repository / client / cache / mq`。模块间只经 service 接口或领域事件交互，禁止跨模块直连 Mapper（ArchUnit 守卫）。

```
auth    账号与权限      course  课程组织        note    笔记编辑
collab  实时协同        version 版本与协作交流  summary 智能摘要
qa      智能问答        aigate  AI 治理         search  检索与消息
stats   学习统计        admin   管理后台        ops     部署运维
common  统一响应/异常/鉴权切面/分页/文件
```

**运行时**：`web`（Nginx）· `app`（API、SSE、定时任务）· `collab`（Node，Yjs 房间与广播，见 ADR-002）· `worker`（AI 任务消费，可与 `app` 同镜像不同 profile）· `mysql / redis / minio / pgvector`。

---

## 3. 模块设计

| 模块 | 关键设计 |
| --- | --- |
| auth 账号与权限 | Argon2id 存密码；Access Token 2h + Refresh 7d（Redis 白名单，可强制下线）；`@RequirePermission` + 拦截器统一判定「角色 + 归属 + 可见性」，越权一律 403 |
| course 课程组织 | 创建者即 `OWNER`，成员角色 `OWNER/EDITOR/VIEWER`；邀请码或签名链接加入；章节树（`parent_id` + `sort_path`）；资料走 MinIO 预签名直传与预览 |
| note 笔记编辑 | `note` 元信息 + `note_doc` 最新状态 + `note_version` 历史；TipTap 为主，Markdown 走同一 ProseMirror Schema 序列化；自动保存 + IndexedDB/`note_draft` 双保险；软删除 30 天后清理 |
| collab 实时协同 | 按 `noteId` 建房间，连接前取短期协同令牌（含 noteId/userId/permission）；增量二进制广播，光标用 Awareness；快照条件：空闲 30s / 500 次更新 / 有人离开；协同不可用降级为单人编辑 + 乐观锁 |
| version 版本与协作交流 | 快照哈希去重、增量存储（ADR-011）；服务端 diff（段落 + 字符），前端并排对比；回滚写回协同文档并生成新版本；批注锚点 = 位置 + 内容哈希，失效降级为引用原文 |
| summary 智能摘要 | 输入单篇/一章/一门课（按权限过滤）；分块 500–800 tokens 重叠 80，Map-Reduce 输出固定 JSON（概述/要点/关键词/来源编号）；导图输出 Markdown 大纲，卡片输出问答对 |
| qa 智能问答 | 改写 → 混合召回（向量 Top-K + BM25）→ 去重重排 → 流式生成；`[1][2]` 映射到 `note_id + block_id + 偏移`，可跳转高亮；无命中直接答「未找到依据」 |
| aigate AI 治理 | `AiGateway` 统一入口：配额 → 缓存 → 限流 → 调用 → 安全过滤 → 记账 → 回写缓存；任务状态机 `PENDING/RUNNING/SUCCESS/FAILED/CANCELLED`；缓存键含提示词版本，内容变更后标记「已过期」；重试 3 次后熔断 |
| search 检索与消息 | FULLTEXT（ngram）+ 结构化过滤，排序综合相关度与更新时间；站内信覆盖评论、@、邀请、任务完成、配额预警 |
| stats 学习统计 | 个人（笔记数、字数、活跃天数）与课程（分布、脱敏排行）；T+1 聚合到 `stats_daily`，实时值用 Redis 计数 |
| admin 管理后台 | 用户、内容审核、AI 配置与配额、系统参数；管理操作全量写 `audit_log`（只追加） |
| ops 部署运维 | Compose 编排 + `.env` 外置配置；Flyway 启动迁移；`/actuator/health` 区分 liveness/readiness；Micrometer + JSON 日志统一 `traceId` |

---

## 4. 数据设计

```mermaid
erDiagram
    USER ||--o{ COURSE_MEMBER : "加入"
    COURSE ||--o{ COURSE_MEMBER : "包含"
    COURSE ||--o{ CHAPTER : "划分"
    COURSE ||--o{ NOTE : "归属"
    CHAPTER ||--o{ NOTE : "归档"
    COURSE ||--o{ MATERIAL : "拥有"
    USER ||--o{ NOTE : "创建"
    NOTE ||--o{ NOTE_VERSION : "产生"
    NOTE ||--o{ NOTE_PERMISSION : "授权"
    NOTE ||--o{ COMMENT : "被评论"
    NOTE ||--o{ NOTE_TAG : "打标"
    TAG ||--o{ NOTE_TAG : "关联"
    USER ||--o{ COMMENT : "发表"
    USER ||--o{ AI_TASK : "发起"
    NOTE ||--o{ AI_TASK : "关联"
    USER ||--o{ NOTIFICATION : "接收"
```

- **核心**：`user` / `course` / `course_member(role)` / `chapter(sort_path)` / `material(object_key)`。
- **笔记**：`note`（`visibility` 四级、`deleted_at` 软删、`version` 乐观锁）/ `note_doc`（协同 state，大字段单独表）/ `note_version`（`kind` + `base_version_id` + patch + 哈希）/ `note_permission`（SELECTED 明细）/ `comment`（复用批注，`anchor_*` 为空即普通评论）/ `tag`、`note_tag`。
- **AI**：`ai_task`（params/status/progress）/ `ai_cache`（cache_key 主键，含 model 与 prompt_version）/ `ai_usage`（按日聚合 token 与成本）。
- **其他**：`notification`、`audit_log`（只追加）。

**存储选型**：业务与版本数据 → MySQL（事务一致）；协同实时状态 → Redis `collab:{noteId}`（高频、周期落库）；缓存/会话/限流 → Redis；附件 → MinIO；分块向量 → pgvector（ADR-008）；全文索引 → MySQL FULLTEXT（ADR-007）。

---

## 5. 关键流程

**协同编辑**

```mermaid
sequenceDiagram
    autonumber
    participant U as 浏览器 Yjs
    participant C as 协同服务
    participant A as Spring Boot
    participant R as Redis
    participant M as MySQL

    U->>A: POST /notes/{id}/collab-token
    A->>M: 校验成员与可见性
    A-->>U: 短期协同令牌
    U->>C: WS /ws/collab/{noteId}?token
    C->>R: 取 collab:{noteId} 状态
    C-->>U: 初始 state
    U->>C: 增量 update
    C-->>U: 广播 update / awareness
    Note over C,R: 空闲 30s / 500 次更新 / 离开
    C->>R: 写回压缩 state
    C->>A: 触发快照（内部签名调用）
    A->>M: 版本策略命中则写 note_version
```

**AI 摘要任务**

```mermaid
sequenceDiagram
    autonumber
    participant U as 用户
    participant A as Spring Boot
    participant Q as Redis Stream
    participant W as AI Worker
    participant L as 大模型服务

    U->>A: POST /notes/{id}/summary
    A->>A: 鉴权 + 配额 + 查 ai_cache
    alt 缓存命中
        A-->>U: 直接返回（cached）
    else 未命中
        A->>A: 创建 ai_task(PENDING)
        A->>Q: XADD ai:summary {taskId}
        A-->>U: 202 + taskId（SSE 订阅进度）
        Q->>W: 消费
        W->>L: Map 分块摘要 → Reduce 汇总 JSON
        W->>W: 安全过滤 + 结构校验
        W->>A: 写 ai_cache、更新任务、记账
        A-->>U: SSE 推送结果 + 来源编号
    end
```

**RAG 问答**：问题改写 → 按可见性过滤 → 向量 Top-K + 关键词召回 → 去重重排取前 N 片段并编号 → 流式生成 → 结束事件携带来源映射；无命中直接返回「未找到依据」。

**版本回滚**：按 `base_version_id` 链还原目标内容 → 生成「当前 → 目标」的 Yjs 更新写回协同文档 → 新建 `note_version(kind=ROLLBACK)`（历史不删）→ 审计 + 通知在线成员。

---

## 6. 接口约定

- 前缀 `/api/v1`；响应 `{ code, message, data, traceId }`，分页 `{ page, size, total, items }`；写接口支持 `Idempotency-Key`（AI 任务、上传回调必填）。
- 错误码分段：`4xx01x` 账号、`4xx02x` 课程、`4xx03x` 笔记、`4xx04x` 协同、`4xx05x` AI、`5xxxx` 系统。
- 主要端点：

```
POST /auth/register|login|logout        GET/PATCH /users/me
POST /courses  /courses/join  /courses/{id}/chapters|materials
POST /notes  GET /notes/{id}  POST /notes/{id}/collab-token
GET  /notes/{id}/versions  /versions/{v}/diff  POST /notes/{id}/rollback
POST /notes/{id}/summary  /summary/adopt  POST /courses/{id}/qa
GET  /tasks/{id}  /tasks/{id}/events(SSE)  GET /search?q=&courseId=&tagId=
GET  /admin/users|reports|ai/config|audit-logs
```

- **WebSocket** `/ws/collab/{noteId}?token=`，子协议 `yjs`；消息 `sync / update / awareness / permission-revoked`；心跳 30s，断线指数退避重连后重新同步状态。

---

## 7. 安全设计

| 面 | 措施 |
| --- | --- |
| 认证 | JWT（HS256，密钥外置）；Refresh 存 Redis 白名单，登出/改密即失效；协同令牌独立且 60s 过期 |
| 授权 | 统一切面、默认拒绝；按 `visibility + note_permission + role` 判定；越权一律 403，不泄露资源存在性 |
| 密码 | Argon2id（64MB / 3 轮），不落日志 |
| XSS | ProseMirror Schema 约束 + 入库前 DOMPurify 等价清洗，禁 `script/iframe/on*` |
| 上传 | 类型白名单 + MIME 嗅探 + 大小限制（图片 10MB / 附件 50MB），对象名随机 UUID，预签名 URL 5 分钟 |
| 限流 | Redis 令牌桶：登录 5 次/分/IP、AI 按配额、普通接口 60 次/分/用户 |
| 其他 | AI 输入输出双向内容过滤；管理操作与权限变更全量审计并脱敏；Nginx 强制 HTTPS + HSTS，WS 走 wss |

---

## 8. 非功能设计

- **性能**：联合索引 `note(course_id, chapter_id, updated_at)`、`comment(note_id, created_at)`；列表不碰大字段、禁止 `%like%`；热点元信息 Redis 5 分钟 + 主动失效；协同房间上限 20 人、16ms 合帧；AI Map 并发 4、单任务 ≤ 5 万字。
- **可用性**：协同挂掉不影响笔记读接口；AI 任务至少一次消费 + `task_id` 幂等，失败可见可重试；MySQL 每日全备 + binlog 7 天，MinIO 定期同步。
- **可观测性**：JSON 日志带 `traceId/userId/cost`，AI 额外记录 model、tokens、cached；指标含接口 P90/P99、房间数、任务成功率与排队时长；告警看 5xx 率、AI 失败率、磁盘内存。

---

## 9. 部署拓扑

```mermaid
flowchart LR
    subgraph Host["单台服务器（Docker Compose）"]
        NG2["nginx :443"]
        APP2["app :8080"]
        WRK2["worker"]
        COL2["collab :1234"]
        DB2[("mysql :3306")]
        RD2[("redis :6379")]
        S32[("minio :9000")]
        PG2[("pgvector :5432")]
        NG2 --> APP2
        NG2 --> COL2
        APP2 --> DB2
        APP2 --> RD2
        APP2 --> S32
        APP2 --> PG2
        WRK2 --> DB2
        WRK2 --> RD2
        WRK2 --> PG2
        COL2 --> RD2
        COL2 --> DB2
    end
    Internet["用户浏览器"] --> NG2
```

- 启动顺序：数据层 → `app`（Flyway 迁移 + 初始化管理员）→ `worker`/`collab` → `nginx`。
- `.env` 注入数据库、Redis、MinIO、模型 `base_url/api_key/model`、JWT 密钥与默认配额。
- 2C4G 可运行；并发 200 建议 4C8G。

---

## 10. 演进路线

| 阶段 | 范围 | 架构影响 |
| --- | --- | --- |
| M1（2 周） | 认证、课程、笔记、标签、搜索 | 单体骨架、Flyway、统一鉴权 |
| M2（2 周） | 协同、版本、评论批注、共享 | 引入 collab、快照与版本链路 |
| M3（2 周） | 摘要、问答、任务与配额 | 引入 Worker、AiGateway、pgvector |
| M4（1 周） | 统计、通知、后台、审计 | 统计物化表、后台权限 |
| M5（1 周） | 部署、压测、验收 | compose 固化、监控告警 |

拆分阈值：单库 QPS 持续 > 2000、Worker 与 API 争抢影响 P90、协同房间 > 500；在此之前保持模块化单体。

---

## 11. 架构决策记录（ADR）

> 状态为「已采纳」的决策即本文档其余部分的依据。

### ADR-001 模块化单体，而非微服务｜已采纳

- **背景**：12 个领域、单机部署、小团队、8 周工期，需一键可复现。
- **决策**：单 Spring Boot 进程按领域分包，模块间只经 service 接口与事件；`worker` 同镜像不同 profile。
- **备选**：微服务（运维与单机目标冲突）；大一统单体（边界易腐化）。
- **后果**：部署调试简单、事务天然一致；边界靠 ArchUnit 与评审维持，扩容只能整体。

### ADR-002 Yjs CRDT + 独立 Node 协同服务｜已采纳（偏离 proposal §5 纯 Java 表述，待评审确认）

- **背景**：需要服务端合并增量、维护 Awareness、为新加入者提供完整状态；Java 侧无成熟 Y 协议实现。
- **决策**：新增 `collab` 容器（Node + y-websocket/Hocuspocus 风格）负责房间、合并、广播与回写；Spring 只签发协同令牌、判权、落快照。
- **备选**：Spring 仅转发二进制 + 客户端上报快照（状态不可信）；自研 OT（成本过高）；商业 SDK（不可控）。
- **后果**：多一个运行时；协同正确性由成熟库保证。若否决，退化为转发方案并接受快照可信度下降。

### ADR-003 协同状态存 Redis，周期落库 MySQL｜已采纳

- **背景**：秒级更新直写 MySQL 造成写放大，但重启必须可恢复。
- **决策**：`collab:{noteId}` 存压缩 state，空闲 30s / 500 次更新 / 最后一人离开时回写；`note_doc` 存最新完整态，按版本策略写 `note_version`。
- **备选**：每次直写 MySQL（写放大）；纯内存（重启丢数据）。
- **后果**：正常路径低延迟；极端故障最多丢一个快照周期（≤30s）的增量，需在验收中标注。

### ADR-004 JWT + Redis 会话控制，而非 Session｜已采纳

- **背景**：前后端分离、WS 握手需轻量鉴权，且需支持管理后台强制下线。
- **决策**：Access 2h + Refresh 7d，`jti` 白名单存 Redis，登出/改密/禁用即时失效；协同令牌为 60s 独立 JWT。
- **备选**：Spring Session（每请求查 Redis，WS 不便）；纯无状态 JWT（无法即时失效）。
- **后果**：鉴权零存储访问；需处理密钥轮换与时钟偏移。

### ADR-005 四级可见性 + 资源级鉴权｜已采纳

- **背景**：proposal §3.1 定义 PRIVATE/COURSE/SELECTED/PUBLIC，验收要求越权一律 403。
- **决策**：`note.visibility` + `note_permission` 明细，`PermissionInterceptor` 按「作者 → PUBLIC → COURSE 成员 → SELECTED 授权 → 拒绝」判定；检索、问答、统计同样过此判定。
- **备选**：RBAC（无法表达单篇授权）；全量 ACL（写入复杂）。
- **后果**：规则集中易审计；任何带笔记的查询漏加过滤即越权，需测试覆盖。

### ADR-006 文件存储用 MinIO｜已采纳

- **背景**：图片、附件、资料需容量扩展、权限隔离与可迁移。
- **决策**：单节点多桶（`avatars`/`note-assets`/`materials`），上传预签名直传，下载短时预签名 URL。
- **备选**：本地磁盘（扩容与备份差）；云存储（外部依赖与成本）。
- **后果**：多一个容器与备份对象；可无缝切换任意 S3 兼容服务。

### ADR-007 全文检索先用 MySQL FULLTEXT（ngram）｜已采纳

- **背景**：1 万篇笔记、搜索 P90 < 500ms，中文需 ngram。
- **决策**：`FULLTEXT(title, content_text) WITH PARSER ngram` + 结构化过滤 + 短 TTL 缓存；封装 `SearchPort` 预留 ES。
- **备选**：直接上 ES（组件与运维成本高）；LIKE（性能与相关性均不达标）。
- **后果**：万级数据够用；相关度与高亮能力弱于 ES。

### ADR-008 RAG 向量库选 pgvector，降级关键词召回｜已采纳

- **背景**：问答需语义召回，proposal 允许 pgvector/Milvus 且要求可降级。
- **决策**：独立 PostgreSQL + pgvector，按课程过滤；不可用时降级 MySQL 全文召回，并在回答中标注「仅关键词检索」。
- **备选**：Milvus（资源占用大，2C4G 吃紧）；纯关键词（语义缺失）。
- **后果**：多一类数据库需备份；删除与权限变更时必须同步清理向量，否则越权召回。

### ADR-009 OpenAI 兼容适配层，模型可切换｜已采纳

- **背景**：供应商未定（Q2），需要可切换、可灰度、可回退。
- **决策**：`AiGateway` 统一 chat/embedding/streaming，按 `provider` 配置 `base_url/model/api_key`；提示词集中管理并带版本号。
- **备选**：直连厂商 SDK（切换成本高）；自建模型（不可行）。
- **后果**：能力差异在适配层归一化；缓存键必须含 `model + prompt_version`。

### ADR-010 AI 任务异步化（Redis Stream + SSE/轮询）｜已采纳

- **背景**：摘要 P90 < 30s，长文汇总可能超 HTTP 超时；proposal 指定 Redis Stream。
- **决策**：提交返回 `202 + taskId`，Worker 消费并更新进度；前端优先 SSE，回退 2s 轮询；幂等键 `(type, note_id, content_hash, params_hash)`。
- **备选**：同步 HTTP（超时）；RabbitMQ（当前规模不必要）；`@Async`（重启丢任务）。
- **后果**：多一层任务状态与订阅逻辑，换来可重试、可观测、可限流。

### ADR-011 版本「快照 + 增量 diff」存储｜已采纳

- **背景**：协同产生大量中间态，全量存会迅速膨胀，但要支持对比与回滚。
- **决策**：首版全量，后续存段落级 patch；每 20 版或每 7 天做全量基线；内容哈希相同则跳过。
- **备选**：每版全量（体积大）；只存最终版（无法回溯）。
- **后果**：还原需沿链回放（链长 ≤ 20），对比前先还原两侧；存储可控。

### ADR-012 Docker Compose + Nginx + 配置外置 + Flyway｜已采纳

- **背景**：验收要求干净机器 30 分钟启动并可复现。
- **决策**：Compose 编排全部组件，`.env` 注入配置，Flyway 随启动迁移，Nginx 负责 TLS/静态/WS 升级/限流，`scripts/init.sh` 初始化管理员。
- **备选**：K8s（不匹配）；手工脚本（不可复现）。
- **后果**：单机即单点故障（课程项目可接受）；未来迁 K8s 只需改编排。

### ADR-013 编辑器以 TipTap（ProseMirror）+ y-prosemirror 为核心｜已采纳

- **背景**：需富文本/Markdown 双模式、公式/表格/代码块，并与 Yjs 深度集成。
- **决策**：统一 ProseMirror Schema，Markdown 走双向转换共用同一协同文档。
- **备选**：双编辑器各存一份（难以合并）；纯 Markdown（富文本与光标定位受限）。
- **后果**：Markdown 往返有损边界需标注；换来单一数据源与一致协同语义。

---

## 12. 风险与待确认

| 编号 | 风险 | 应对 |
| --- | --- | --- |
| R1 | 引入 Node 协同服务，与 proposal §5 不一致（ADR-002） | 评审说明；被否决则退化为 Spring 转发 + 客户端快照 |
| R2 | 模型供应商未定（Q2） | 适配层 + 参数化配置，提示词与缓存键解耦 |
| R3 | 中文检索相关度不足 | ngram + 结构化过滤，保留 ES 替换点 |
| R4 | 批注锚点漂移 | 位置 + 内容哈希重定位，失效降级为引用原文 |
| R5 | 协同与 Redis 同时故障丢 ≤30s 增量 | 提高快照频率、加强监控，验收中标注窗口 |
| R6 | 单机 2C4G 资源争抢 | Worker 限并发、排队，必要时独立扩容 |
| R7 | 公开注册被滥用 | 注册限流、邮箱验证、AI 配额、内容审核 |
