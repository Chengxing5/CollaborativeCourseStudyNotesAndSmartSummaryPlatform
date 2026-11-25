# 课程学习笔记协同与智能摘要平台 —— 系统设计文档（Design）

| 项目 | 内容 |
| --- | --- |
| 文档版本 | v1.0（设计草案） |
| 对应需求 | `proposal.md` v1.1 |
| 对应用例 | `use-case.puml`（总体用例图，覆盖 proposal §3.1–§3.4） |
| 编写日期 | 2026-11-25 |
| 仓库地址 | https://github.com/Sunjq159/CollaborativeCourseStudyNotesAndSmartSummaryPlatform |

---

## 1. 设计目标与约束

### 1.1 目标

| 设计目标 | 来源 | 在架构上的落点 |
| --- | --- | --- |
| 多人实时协同编辑无冲突 | G1 | Yjs（CRDT）客户端合并 + 协同服务广播，服务端不做冲突仲裁 |
| 一键生成结构化摘要与综述 | G2 | AI 适配层 + 异步任务队列 + Map-Reduce + 结果缓存 |
| 问答可追溯到原文 | G3 | 分块向量化 + 向量/关键词混合召回 + 来源编号回填 |
| 课程级知识库与全文检索 | G4 | 课程/章节/标签三级组织 + MySQL FULLTEXT（ngram） |
| 默认私有、显式授权 | G5 | 笔记四级可见性 + 统一资源鉴权切面 + 版本快照 |

### 1.2 约束

- **部署约束**：单台服务器（个人服务器），`docker compose up -d` 一键启动，30 分钟内可复现（proposal §4-8）。
- **团队与工期约束**：课程项目规模，无法承担微服务的运维与联调成本。
- **技术栈约束**：以 proposal §5 为准；如需偏离，必须在下文 ADR 中记录理由与代价。
- **规模约束**：200 并发用户、1 万篇笔记；首屏 P90 < 2s、普通接口 P90 < 300ms、搜索 P90 < 500ms、摘要 P90 < 30s。
- **数据约束**：中文为主（v1.0 仅中文），检索与分词需按中文优化。

### 1.3 设计原则

1. **先单体、后拆分**：模块内高内聚，模块间只通过接口（Service/事件）交互，保留未来拆分为独立服务的可能。
2. **把复杂度放在边界**：协同交给 CRDT 库、AI 交给适配层，业务代码不感知底层实现。
3. **降级优先于报错**：协同服务不可用 → 单人编辑 + 乐观锁；向量库不可用 → 关键词召回；模型不可用 → 排队重试 + 明确提示。
4. **所有 AI 产出可溯源、可编辑、可丢弃**：摘要/问答结果都带来源与「AI 生成」标识，落库前不做不可逆加工。

---

## 2. 架构总览

### 2.1 系统上下文

```mermaid
flowchart TB
    subgraph Browser["浏览器（Vue 3 SPA）"]
        UI["业务页面<br/>Element Plus"]
        ED["编辑器<br/>TipTap（ProseMirror）"]
        YC["Yjs 文档<br/>+ 本地缓存"]
        UI --- ED --- YC
    end

    subgraph Edge["接入层"]
        NGX["Nginx<br/>TLS · 静态资源 · 限流 · WebSocket 升级"]
    end

    subgraph Runtime["应用层"]
        API["Spring Boot 3<br/>REST /api/v1 · SSE"]
        WSS["协同服务（Node.js）<br/>/ws/collab · y-websocket"]
        WRK["AI Worker<br/>异步任务消费"]
    end

    subgraph Data["数据层"]
        MYSQL[("MySQL 8.0<br/>业务主数据 · FULLTEXT")]
        REDIS[("Redis 7<br/>会话 · 缓存 · 协同状态 · Stream")]
        MINIO[("MinIO<br/>图片 · 附件 · 课程资料")]
        VEC[("pgvector<br/>笔记分块向量")]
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
    WSS --> REDIS
    WSS --> MYSQL
    API -. 任务入队 .-> REDIS
    REDIS -. 任务消费 .-> WRK
    WRK --> MYSQL
    WRK --> REDIS
    WRK --> VEC
    WRK --> LLM
```

### 2.2 分层与模块划分

后端采用 **模块化单体（Modular Monolith）**：一个 Spring Boot 进程，按领域分包，包之间只能通过 `service` 接口或领域事件（Redis Stream / Spring Event）交互，禁止跨模块直接访问 Mapper。

| 层 | 内容 | 职责 |
| --- | --- | --- |
| 接入层 | `controller`、`websocket`、`sse` | 参数校验、鉴权、限流、协议适配，不含业务逻辑 |
| 应用层 | `service`（应用服务） | 用例编排、事务边界、权限判定、事件发布 |
| 领域层 | `domain`（实体、值对象、领域服务） | 不变量：可见性、成员角色、快照保留策略、配额计算 |
| 基础设施层 | `repository`、`client`（LLM/MinIO）、`cache`、`mq` | MyBatis-Plus 持久化、Redis、对象存储、模型调用 |

业务模块（与 proposal §3.2 一一对应）：

```
com.example.notes
├── auth          账号与权限：注册登录、JWT、个人中心
├── course        课程组织：课程、成员、章节、资料
├── note          笔记编辑：笔记 CRUD、自动保存、标签、回收站
├── collab        实时协同：协同会话编排、协作者授权、快照触发
├── version       版本与协作交流：版本列表、对比、回滚、评论、批注、@提及、收藏
├── summary       智能摘要：单篇摘要、关键词、综述、导图、复习卡片
├── qa            智能问答：RAG 检索、回答生成、引用定位
├── aigate         AI 治理：任务、配额、缓存、降级、调用日志
├── search        检索与消息：全文检索、通知中心
├── stats         学习统计：个人统计、课程统计与排行
├── admin         管理后台：用户、内容、AI 配置、系统参数、审计
├── ops           部署运维：健康检查、迁移、监控端点
└── common        通用：统一响应、异常、鉴权切面、分页、文件、字体
```

### 2.3 运行时视图

| 进程 / 组件 | 形态 | 说明 |
| --- | --- | --- |
| `web` | Nginx 容器 | 静态资源、反向代理、`/ws/collab` 的 Upgrade 转发 |
| `app` | Spring Boot 容器 | 业务 API、SSE、定时任务（快照补偿、清理、统计） |
| `collab` | Node.js 容器 | Yjs 文档房间、在线成员与光标、增量广播（见 ADR-002） |
| `worker` | Spring Boot 容器（可与应用同镜像、不同 profile） | 消费 Redis Stream 的 AI 任务，调用模型与向量库 |
| `mysql` / `redis` / `minio` / `pgvector` | 容器或宿主机服务 | 数据层；pgvector 可与 MySQL 同机独立实例 |

> 课程项目阶段允许 `app + worker` 合并为一个进程，通过 profile 切换；容器边界在 compose 中已预留。

---

## 3. 模块设计

### 3.1 账号与权限（auth）

- 注册：邮箱 + 密码（Argon2id 加密），支持公开注册（Q1 默认假设）；邀请码用于加入课程而非注册。
- 登录：签发 Access Token（JWT，2h）+ Refresh Token（7d，Redis 白名单）；登出即将 JTI 写入 Redis 黑名单直至过期（ADR-004）。
- 个人中心：昵称、头像（MinIO）、密码修改、注销会话。
- 鉴权：`@RequirePermission(resource, action)` 注解 + `PermissionInterceptor`，统一判定「角色 + 资源归属 + 可见性」，不通过统一返回 403。

### 3.2 课程组织（course）

- 课程创建者自动成为 `OWNER`；成员角色 `OWNER / EDITOR / VIEWER`。
- 加入方式：邀请码（可设有效期与使用上限）或邀请链接（签名 token）。
- 章节：树形结构（`parent_id` + 物化 sort 路径），支持拖拽排序。
- 课程资料：上传到 MinIO（预签名直传），元数据入库；预览走预签名 URL（PDF/图片/Office 转换不纳入 v1.0）。

### 3.3 笔记编辑（note）

- 笔记 = `note`（元信息）+ `note_doc`（协同文档状态/内容）+ `note_version`（历史快照）。
- 双模式：TipTap 富文本为主，Markdown 通过同一 ProseMirror Schema 的 markdown 序列化/反序列化实现，避免两套文档模型。
- 自动保存：客户端每 2–5s 或失焦时提交一次 Yjs 增量（已由协同服务承担）；草稿在本地 IndexedDB + 服务端 `note_draft` 双保险。
- 回收站：软删除 `deleted_at`，30 天后由定时任务物理清理，期间可恢复。

### 3.4 实时协同（collab）

- 协同服务按 `noteId` 维护房间；连接前必须携带短期协同令牌（由 app 签发，内含 `noteId / userId / permission`）。
- 增量更新（Yjs update，二进制）广播给房间内其他成员；在线成员与光标使用 Yjs Awareness 协议。
- 快照：文档空闲 30s、或累计 500 次更新、或有人离开时触发；由协同服务回写 Redis 中的 `state`，并按周期（或版本策略）落库 `note_version`（ADR-003、ADR-011）。
- 降级：协同服务不可用 → 前端退回单人模式（乐观锁 `version` 字段），恢复后按 Yjs 历史合并且提示冲突（极端情况下以快照为准）。

### 3.5 版本与协作交流（version）

- 版本快照：内容哈希去重；存储「基础版本 + 增量」以控制体积（ADR-011）。
- 对比：服务端生成结构化 diff（段落级 + 字符级），前端并排渲染。
- 回滚：将历史快照作为新的 Yjs 更新写回协同文档（不删除历史），生成新版本。
- 评论/批注：定位锚点使用 ProseMirror 位置 + 相对偏移（`anchor_start/end` 与内容哈希），文档变化后按模糊匹配重定位，锚点失效则降级为「引用原文」展示。
- @提及：解析评论内容中的 `@昵称`，产生通知与站内信。

### 3.6 智能摘要（summary）

- 输入：单篇笔记 / 一章 / 一门课的全部笔记（按权限过滤后）。
- 分块：500–800 tokens、重叠 80；长文档与多笔记汇总采用 Map-Reduce（分块摘要 → 汇总 → 结构化 JSON）。
- 输出结构固定（概述 / 要点 / 关键词 / 来源片段编号），便于前端渲染与「采纳、编辑、丢弃」。
- 思维导图/大纲：模型输出 Markdown 大纲，前端转换为树形图；复习卡片输出「问题-答案」对，可导出。

### 3.7 智能问答（qa）

- 流程：问题改写 → 混合召回（向量 Top-K + 关键词 BM25）→ 去重与重排 → 拼装上下文 → 流式生成 → 附带来源编号。
- 无相关片段时明确回答「未在课程笔记中找到依据」，不编造（proposal §4-5）。
- 回答中的 `[1][2]` 标记映射到 `note_id + block_id + 偏移`，点击跳转原文并高亮。

### 3.8 AI 治理（aigate）

- 统一入口 `AiGateway`：配额检查 → 缓存查询 → 限流 → 模型调用 → 后置内容安全过滤 → 用量记账 → 结果缓存。
- 异步任务：`ai_task` 表 + Redis Stream；状态 `PENDING / RUNNING / SUCCESS / FAILED / CANCELLED`，前端轮询或 SSE 订阅进度。
- 缓存：键 = `H(内容哈希 + 风格 + 长度 + 提示词版本)`，TTL 7 天；笔记内容变化后原摘要标记「已过期」而非直接删除（可对比新旧）。
- 降级：模型超时/报错 → 指数退避重试 3 次 → 任务失败并返回可读原因；连续失败触发熔断，暂停入队并提示管理员。

### 3.9 检索与消息（search）

- 全文检索：MySQL FULLTEXT（ngram 解析器）+ 结构化过滤（课程、章节、作者、标签、时间）；排序综合相关度与更新时间。
- 通知：站内信（评论、@提及、邀请、任务完成、配额预警），支持已读/未读与批量处理。

### 3.10 学习统计（stats）

- 个人：笔记数、字数、活跃天数、连续编辑天数。
- 课程：笔记分布（章节/成员）、贡献排行（按编辑量，脱敏显示昵称）。
- 计算：T+1 离线聚合到 `stats_daily`，实时数据由 Redis 计数器补充，避免每次查询扫全表。

### 3.11 管理后台（admin）

- 用户管理（禁用/重置/角色）、内容审核（举报队列、下架）、AI 模型与配额、系统参数、审计日志。
- 审计：所有管理操作写 `audit_log`（操作者、对象、前后值摘要、IP、traceId），只读不可删。

### 3.12 部署运维（ops）

- Docker Compose 编排（MySQL、Redis、MinIO、pgvector、app、worker、collab、nginx）；配置通过 `.env` + 环境变量外置。
- Flyway 管理库结构，启动即迁移；健康检查 `/actuator/health`（区分 liveness/readiness）。
- 监控：Micrometer → Prometheus（可选）+ 结构化 JSON 日志，统一 `traceId`。

---

## 4. 数据设计

### 4.1 核心实体关系

```mermaid
erDiagram
    USER ||--o{ COURSE_MEMBER : "加入"
    COURSE ||--o{ COURSE_MEMBER : "包含"
    COURSE ||--o{ CHAPTER : "划分"
    CHAPTER ||--o{ NOTE : "归档"
    COURSE ||--o{ MATERIAL : "拥有"
    COURSE ||--o{ NOTE : "归属"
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

### 4.2 关键表

| 表 | 关键字段 | 说明 |
| --- | --- | --- |
| `user` | `id, email, password_hash, nickname, avatar_key, status, created_at` | 账号；`status` 支持禁用 |
| `course` | `id, owner_id, name, invite_code, invite_expire_at, join_mode` | 邀请码与加入方式 |
| `course_member` | `course_id, user_id, role(OWNER/EDITOR/VIEWER), joined_at` | 联合主键 |
| `chapter` | `id, course_id, parent_id, title, sort_path` | 树形章节，`sort_path` 支持范围查询 |
| `material` | `id, course_id, uploader_id, object_key, size, mime, checksum` | 对象存储元数据 |
| `note` | `id, course_id, chapter_id, author_id, title, visibility, version, deleted_at, updated_at` | `visibility` = PRIVATE/COURSE/SELECTED/PUBLIC |
| `note_permission` | `note_id, user_id, level(READ/WRITE)` | SELECTED 可见性的授权明细 |
| `note_doc` | `note_id, state(longblob), state_hash, updated_at` | 协同文档最新状态（快照压缩后） |
| `note_version` | `id, note_id, version_no, kind(AUTO/MANUAL/ROLLBACK), base_version_id, patch, content_hash, created_by, created_at` | 增量存储 + 哈希去重 |
| `comment` | `id, note_id, author_id, parent_id, anchor_start, anchor_end, anchor_hash, content, status` | 批注复用评论表，`anchor_*` 为空表示普通评论 |
| `tag` / `note_tag` | `id, course_id, name` / `note_id, tag_id` | 课程维度标签 |
| `ai_task` | `id, user_id, note_id, type, params(json), status, progress, result_ref, error_code, created_at` | 异步任务 |
| `ai_cache` | `cache_key(varchar 64, PK), result(json), model, prompt_version, expire_at` | 与 `ai_task` 分离，便于统计命中率 |
| `ai_usage` | `user_id, day, model, prompt_tokens, completion_tokens, cost` | 用量与配额（按日聚合） |
| `notification` | `id, user_id, type, payload, read_at, created_at` | 站内通知 |
| `audit_log` | `id, operator_id, action, target_type, target_id, before, after, ip, trace_id` | 只追加 |

### 4.3 存储选型

| 数据 | 位置 | 理由 |
| --- | --- | --- |
| 业务主数据、版本、评论 | MySQL | 事务一致性强，课程项目够用 |
| 协同实时状态（Yjs） | Redis（`collab:{noteId}`） | 高频读写、掉线即失效，周期性落库 |
| 摘要/问答缓存、会话、限流计数 | Redis | 低延迟，带 TTL |
| 附件与课程资料 | MinIO | 与业务库解耦，S3 兼容便于迁移 |
| 笔记分块向量 | pgvector | 与业务库同生态、单机可维护（ADR-008） |
| 全文索引 | MySQL FULLTEXT（ngram） | 万级笔记足够；数据量增长后迁 ES（ADR-007） |

---

## 5. 关键流程设计

### 5.1 协同编辑会话

```mermaid
sequenceDiagram
    autonumber
    participant U as 浏览器 Yjs
    participant N as Nginx
    participant C as 协同服务
    participant A as Spring Boot
    participant R as Redis
    participant M as MySQL

    U->>A: POST /api/v1/notes/{id}/collab-token
    A->>M: 校验课程成员/笔记可见性
    A-->>U: 短期协同令牌（含 noteId/userId/permission）
    U->>N: WS /ws/collab/{noteId}?token=...
    N->>C: Upgrade 转发
    C->>C: 校验令牌与权限、加入房间
    C->>R: GET collab:{noteId} 取最新状态
    C-->>U: 同步初始状态（update）
    U->>C: 本地增量 update（二进制）
    C->>C: 服务端合并 + 更新 state
    C-->>U: 广播 update / awareness（光标、在线成员）
    Note over C,R: 空闲 30s 或累计 500 次更新
    C->>R: 写回压缩后的 state
    C->>A: 触发快照（HTTP 内部调用，带签名）
    A->>M: 版本策略命中则写 note_version
```

### 5.2 AI 摘要任务

```mermaid
sequenceDiagram
    autonumber
    participant U as 用户
    participant A as Spring Boot
    participant G as AiGateway
    participant Q as Redis Stream
    participant W as AI Worker
    participant L as 大模型服务
    participant M as MySQL

    U->>A: POST /api/v1/notes/{id}/summary
    A->>A: 鉴权 + 配额检查
    A->>G: 计算 cache_key（内容哈希+风格+长度+提示词版本）
    G->>M: 查询 ai_cache
    alt 命中且未过期
        G-->>U: 直接返回缓存结果（标记 cached）
    else 未命中
        A->>M: 创建 ai_task(PENDING)
        A->>Q: XADD ai:summary {taskId}
        A-->>U: 202 + taskId（前端订阅 /tasks/{id}/events）
        Q->>W: 消费任务
        W->>W: 分块（500-800 tokens，重叠 80）
        W->>L: Map：分块摘要
        W->>L: Reduce：汇总为结构化 JSON
        W->>W: 内容安全过滤 + 结构校验
        W->>M: 写 ai_cache、更新 ai_task(SUCCESS)、记账 ai_usage
        A-->>U: SSE 推送完成事件（结果 + 来源编号）
    end
```

### 5.3 RAG 问答

```mermaid
sequenceDiagram
    autonumber
    participant U as 用户
    participant A as Spring Boot
    participant V as pgvector
    participant R as Redis
    participant L as 大模型服务

    U->>A: POST /api/v1/courses/{cid}/qa（流式）
    A->>A: 问题改写 + 课程可见性过滤（PRIVATE/SELECTED 仅本人）
    A->>V: 向量检索 Top-K（笔记分块）
    A->>R: 关键词召回（全文索引结果缓存）
    A->>A: 合并去重 + 重排，取前 N 片段并编号
    A->>L: 生成（流式，上下文带 [1][2] 编号）
    L-->>U: SSE 分片返回
    A-->>U: 结束事件携带来源映射（note_id/block_id/offset）
    Note over A: 无命中片段 → 直接返回「未找到依据」
```

### 5.4 版本回滚

1. 读取目标 `note_version` 的完整内容（按 `base_version_id` 链还原，或使用落库快照）。
2. 生成「当前内容 → 目标内容」的 Yjs 更新，写入协同文档（在线用户即时看到回滚结果）。
3. 新建 `note_version(kind=ROLLBACK, base_version_id=目标版本)`，不删除任何历史版本。
4. 写审计日志与通知（协同中的其他成员收到提示）。

---

## 6. 接口约定

### 6.1 REST

- 前缀 `/api/v1`，统一响应 `{ code, message, data, traceId }`；分页 `{ page, size, total, items }`。
- 认证：`Authorization: Bearer <jwt>`；刷新 `POST /auth/refresh`。
- 幂等：写接口支持 `Idempotency-Key` 头（AI 任务、上传完成回调必需）。
- 错误码分段：`4xx01x` 账号、`4xx02x` 课程、`4xx03x` 笔记、`4xx04x` 协同、`4xx05x` AI、`5xxxx` 系统。

主要端点（节选）：

```
POST   /auth/register | /auth/login | /auth/logout
GET    /users/me                         PATCH /users/me
POST   /courses                          POST  /courses/join
POST   /courses/{id}/chapters            POST  /courses/{id}/materials
POST   /notes                            GET   /notes/{id}
POST   /notes/{id}/collab-token          GET   /notes/{id}/versions
GET    /notes/{id}/versions/{v}/diff     POST  /notes/{id}/rollback
POST   /notes/{id}/summary               POST  /notes/{id}/summary/adopt
POST   /courses/{id}/qa                  GET   /tasks/{id}  /tasks/{id}/events(SSE)
GET    /search?q=&courseId=&chapterId=&tagId=
GET    /admin/users | /admin/reports | /admin/ai/config | /admin/audit-logs
```

### 6.2 WebSocket（协同）

- 路径 `/ws/collab/{noteId}?token=`，子协议 `yjs`。
- 消息：`sync`（状态同步）、`update`（增量）、`awareness`（光标/在线成员）、`permission-revoked`（服务端主动踢出）。
- 心跳 30s；断线重连采用指数退避（1s→2s→5s→10s），重连后重新同步状态（对应验收「断网 30 秒重连内容一致」）。

---

## 7. 安全设计

| 面 | 措施 |
| --- | --- |
| 认证 | JWT（HS256，密钥外置 ≥ 32 字节）；Refresh Token 存 Redis 白名单；登出/改密即失效 |
| 授权 | 统一鉴权切面，默认拒绝；按 `visibility + note_permission + course_member.role` 判定；越权一律 403，不返回资源存在性差异 |
| 密码 | Argon2id（`memory=64MB, iterations=3, parallelism=1`），不落明文日志 |
| XSS | 前端渲染白名单（ProseMirror Schema 约束 HTML）；后端入库前用 DOMPurify 等价策略清洗，禁止 `script/iframe/on*` |
| 上传 | 类型白名单 + MIME 嗅探 + 大小限制（图片 10MB、附件 50MB）；对象名为随机 UUID；预签名 URL 5 分钟有效 |
| 限流 | Redis 令牌桶：登录 5 次/分钟/IP、AI 调用按用户配额、普通接口 60 次/分钟/用户 |
| 内容安全 | AI 输入输出双向过滤（敏感词 + 模型侧审核），命中则任务失败并记录 |
| 审计 | 管理操作与权限变更全量记录，日志脱敏（手机号/邮箱中间位掩码） |
| 传输 | Nginx 强制 HTTPS，HSTS；WebSocket 走 wss |

---

## 8. 非功能设计

### 8.1 性能

- **数据库**：`note(course_id, chapter_id, updated_at)`、`note(course_id, visibility)`、`comment(note_id, created_at)` 建联合索引；列表查询禁止 `%like%`；大字段（`note_doc.state`）单独表，列表查询不触碰。
- **缓存分层**：热点课程/笔记元信息 Redis（TTL 5 分钟 + 更新时主动失效）；全文检索与统计结果短 TTL 缓存。
- **协同**：单个房间上限 20 人（超出提示只读）；增量消息二进制、批量合并后广播（16ms 合帧）。
- **AI**：分块并发 Map（线程池 4）、Reduce 单次；超长笔记限制（单任务 ≤ 5 万字，超出分批）。
- **目标校准**：首屏 P90 < 2s（路由懒加载 + 首屏接口合并）、普通接口 P90 < 300ms（无 N+1）、搜索 P90 < 500ms（FULLTEXT + 过滤下推）。

### 8.2 可用性与一致性

- 协同服务与业务服务解耦：协同挂掉不影响笔记读接口；恢复后由快照与 Yjs 历史合并。
- AI 任务至少一次消费 + `task_id` 幂等；失败可见、可重试。
- 每日 MySQL 全量备份 + binlog（保留 7 天）；MinIO 开启版本化或定期同步。

### 8.3 可观测性

- 日志：JSON 结构化，字段 `traceId/userId/module/cost`；AI 调用额外记录 `model/promptTokens/completionTokens/cached`。
- 指标：接口 P50/P90/P99、协同房间数与消息速率、AI 任务成功率与排队时长、缓存命中率。
- 告警：5xx 率 > 1%、AI 失败率 > 10%、磁盘/内存阈值。

---

## 9. 部署拓扑

```mermaid
flowchart LR
    subgraph Host["单台服务器（Docker Compose）"]
        NG2["nginx<br/>:443"]
        APP2["app<br/>:8080"]
        WRK2["worker"]
        COL2["collab<br/>:1234"]
        DB2[("mysql<br/>:3306")]
        RD2[("redis<br/>:6379")]
        S32[("minio<br/>:9000")]
        PG2[("pgvector<br/>:5432")]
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

- 启动顺序：`mysql/redis/minio/pgvector` → `app`（Flyway 迁移 + 初始化管理员）→ `worker`、`collab` → `nginx`。
- 配置项通过 `.env` 注入：数据库、Redis、MinIO、模型 `base_url/api_key/model`、JWT 密钥、配额默认值。
- 资源基线：2C4G 可运行（含 AI Worker）；并发 200 时建议 4C8G。

---

## 10. 演进路线

| 阶段 | 范围 | 架构影响 |
| --- | --- | --- |
| M1（2 周） | 认证、课程、笔记 CRUD、标签、搜索 | 单体基础骨架、Flyway、统一鉴权 |
| M2（2 周） | 协同编辑、版本、评论批注、共享 | 引入 collab 服务、快照与版本链路 |
| M3（2 周） | 摘要、问答、任务与配额、缓存 | 引入 Worker、AiGateway、pgvector |
| M4（1 周） | 统计、通知、管理后台、审计 | 统计物化表、后台权限 |
| M5（1 周） | 部署、压测、验收 | compose 固化、监控与告警 |

拆分阈值（何时才考虑微服务）：单库 QPS 持续 > 2000、AI Worker 与 API 争抢资源影响 P90、或协同房间数 > 500；在此之前保持模块化单体。

---

## 11. 架构决策记录（ADR）

> 格式：状态 / 背景 / 决策 / 备选方案 / 后果。状态为「已采纳」的决策即为本文档其余部分的依据。

### ADR-001 采用模块化单体，而非微服务

- **状态**：已采纳
- **背景**：功能覆盖 12 个领域，但部署目标是单台个人服务器，团队规模小、工期约 8 周；验收要求一键部署、30 分钟可复现。
- **决策**：单一 Spring Boot 应用按领域分包，模块间只通过 `service` 接口与事件通信；`worker` 复用同一镜像以独立 profile 启动。
- **备选**：(a) 微服务（Spring Cloud）——服务发现、配置中心、链路追踪带来数倍运维成本，与单机部署冲突；(b) 纯单体大包——后期难以拆分，模块边界容易腐化。
- **后果**：部署与调试简单、事务天然一致；代价是模块边界靠约定与评审维持，需用包依赖检查（ArchUnit）守住；单点资源争抢时只能整体扩容。

### ADR-002 实时协同采用 Yjs CRDT，并由独立 Node 协同服务承担房间与广播

- **状态**：已采纳（偏离 proposal §5 的「纯 Java 运行时」，需评审确认）
- **背景**：协同要求无锁、冲突自动合并、断线重连（G1、验收 §4-2）。服务端需要合并 Yjs 增量、维护 Awareness、为新加入者提供完整状态——这些能力来自 Yjs 官方 JS 实现；Java 侧没有成熟的 Y 协议实现。
- **决策**：新增 `collab` 容器（Node.js + y-websocket/Hocuspocus 风格），负责房间管理、增量合并、Awareness 广播与状态回写；Spring Boot 只负责签发短期协同令牌、权限判定、快照入库与版本策略。
- **备选**：(a) Spring WebSocket 仅转发二进制增量、由客户端上报快照——服务端无法校验状态、存在客户端作恶与丢快照风险；(b) OT 自研——实现与测试成本远超课程项目范围；(c) 使用商业协同 SDK——成本与可控性不符。
- **后果**：多一个运行时与容器，需要 Node 基础镜像与日志接入；换来协同正确性由成熟库保证。若坚持纯 Java，可退化为方案 (a)，但需接受快照可信度下降。

### ADR-003 协同状态放 Redis，周期性落库 MySQL 作为版本

- **状态**：已采纳
- **背景**：协同更新频率高（秒级多次），直接写 MySQL 会造成写放大；但验收要求服务重启后内容可恢复。
- **决策**：房间活跃状态存 `collab:{noteId}`（Redis，含压缩后的 Yjs state 与最近增量）；空闲 30s / 500 次更新 / 最后一人离开时触发回写；按版本策略落 `note_version`，`note_doc` 保存最新完整 state。
- **备选**：每次更新直写 MySQL（写放大、延迟高）；纯内存 + 定时全量（重启丢数据）。
- **后果**：正常路径低延迟；极端情况（Redis 与协同服务同时宕机）最多丢失一个快照周期内的增量（≤30s），需在文档中标注该恢复窗口。

### ADR-004 认证使用 JWT + Redis 会话控制，而非服务端 Session

- **状态**：已采纳
- **背景**：前后端分离、WebSocket 连接需要轻量鉴权；需要支持强制下线（管理后台禁用用户）。
- **决策**：Access Token 2h + Refresh Token 7d；`jti` 存 Redis 白名单，登出/改密/禁用时删除并可即时失效；协同令牌为独立的 60s 短期 JWT。
- **备选**：Spring Session + Redis（每次请求查 Redis，WebSocket 握手不便）；纯 JWT 无状态（无法即时失效）。
- **后果**：请求鉴权零存储访问（仅登出与刷新走 Redis）；需注意密钥轮换与时钟偏移。

### ADR-005 笔记权限采用四级可见性枚举 + 资源级鉴权

- **状态**：已采纳
- **背景**：proposal §3.1 明确 PRIVATE / COURSE / SELECTED / PUBLIC；验收要求越权一律 403。
- **决策**：`note.visibility` 四级 + `note_permission` 明细表；鉴权统一在 `PermissionInterceptor` 完成，判定顺序：作者 → PUBLIC → COURSE（成员）→ SELECTED（授权）→ 拒绝。检索、问答、统计等间接访问同样经过该判定。
- **备选**：基于角色（RBAC）粗粒度——无法表达单篇授权；ACL 全量表——写入复杂。
- **后果**：规则集中、易审计；所有涉及笔记的查询必须带权限过滤条件，遗漏会导致越权，需以单测与集成测试覆盖（含「检索不可见笔记」「问答引用不可见笔记」用例）。

### ADR-006 文件存储使用 MinIO（S3 兼容）

- **状态**：已采纳
- **背景**：图片、附件、课程资料需容量扩展、权限隔离与预签名访问；单机部署但希望可迁移。
- **决策**：MinIO 单节点 + 桶分离（`avatars`、`note-assets`、`materials`）；上传走预签名直传，下载走短时预签名 URL。
- **备选**：本地磁盘 + Nginx 静态服务（扩容与备份困难、无权限粒度）；云对象存储（增加外部依赖与成本）。
- **后果**：多一个容器与备份对象；未来可无缝切到任意 S3 兼容服务。

### ADR-007 全文检索先用 MySQL FULLTEXT（ngram），数据量增长后迁 Elasticsearch

- **状态**：已采纳
- **背景**：目标规模 1 万篇笔记、搜索 P90 < 500ms；中文需要 ngram 分词。
- **决策**：`note` 建立 `FULLTEXT(title, content_text) WITH PARSER ngram`，配合结构化过滤与短 TTL 缓存；将检索封装为 `SearchPort` 接口，为未来迁 ES 留出替换点。
- **备选**：直接上 ES（多一个组件、运维复杂、课程项目收益低）；LIKE 模糊查询（无法满足性能与相关性）。
- **后果**：万级数据足够；相关度排序能力弱于 ES，复杂查询（同义词、高亮片段）受限。

### ADR-008 RAG 向量存储选用 pgvector，降级为关键词召回

- **状态**：已采纳
- **背景**：问答需要语义召回；proposal 允许 pgvector / Milvus，且要求服务不可用时降级。
- **决策**：独立 PostgreSQL + pgvector 实例，按课程分库表维度过滤；若 pgvector 不可用或 embedding 失败，自动降级为 MySQL 全文召回，并在回答中标注「仅关键词检索」。
- **备选**：Milvus（能力更强但资源占用大，单机 2C4G 吃紧）；纯关键词（语义召回缺失，问答质量差）。
- **后果**：多一个数据库类型需备份；向量索引需随笔记更新增量写入，并在删除/权限变更时同步清理（否则越权召回）。

### ADR-009 AI 调用通过 OpenAI 兼容适配层，模型可配置切换

- **状态**：已采纳
- **背景**：proposal Q2 待定供应商，需要可切换、可灰度、可回退。
- **决策**：`AiGateway` 对上暴露统一能力（chat/embedding/streaming），对下按 `provider` 配置选择 `base_url / model / api_key`；提示词模板集中管理并带版本号，参与缓存键计算。
- **备选**：直连某厂商 SDK（切换成本高）；自建模型（成本与运维不可行）。
- **后果**：能力差异（如 JSON 稳定性、流式、上下文长度）需在适配层归一化；缓存键必须包含 `model + prompt_version`，避免跨模型串味。

### ADR-010 AI 任务异步化，使用 Redis Stream + SSE/轮询

- **状态**：已采纳
- **背景**：单篇摘要 P90 < 30s；长文与多笔记汇总可能超过 HTTP 超时；proposal 指定 Redis Stream（可换 RabbitMQ）。
- **决策**：提交即返回 `202 + taskId`；Worker 消费并更新进度；前端优先 SSE（`/tasks/{id}/events`），失败回退轮询（2s 起）。任务幂等键 = `(type, note_id, content_hash, params_hash)`。
- **备选**：同步 HTTP（易超时、网关限制）；RabbitMQ（多一个中间件，当前规模不必要）；Spring `@Async`（进程内，重启丢任务）。
- **后果**：多一层状态与前端订阅逻辑；换来可重试、可观测、可限流。

### ADR-011 版本采用「快照 + 增量 diff」存储，定时/手动/关键操作触发

- **状态**：已采纳
- **背景**：协同编辑会产生大量中间态，若每次全量存储，1 万篇笔记的历史会迅速膨胀；同时需要满足「版本对比与回滚正确」（验收 §4-3）。
- **决策**：首次写入全量；后续版本存相对上一版本的段落级 patch（JSON Patch 风格），每 20 个版本或每 7 天做一次全量基线；内容哈希相同则跳过。
- **备选**：全量存每个版本（简单、体积大）；只存最终版本（无法对比回滚）。
- **后果**：还原需要沿链回放（限制链长 ≤ 20），对比时需先还原两侧；存储成本可控。

### ADR-012 部署采用 Docker Compose + Nginx + 配置外置 + Flyway

- **状态**：已采纳
- **背景**：验收要求干净机器 30 分钟内启动并创建管理员；单机部署。
- **决策**：Compose 编排全部组件；`.env` 注入配置；Flyway 随应用启动迁移；Nginx 负责 TLS、静态资源、WebSocket Upgrade 与基础限流；提供 `scripts/init.sh` 初始化管理员。
- **备选**：K8s（资源与复杂度不匹配）；手工部署脚本（不可复现）。
- **后果**：单机故障即整体不可用（课程项目可接受）；未来平滑迁移 K8s 只需改写编排。

### ADR-013 编辑器以 TipTap（ProseMirror）+ y-prosemirror 为核心，Markdown 作为同构序列化

- **状态**：已采纳
- **背景**：需要富文本与 Markdown 双模式、公式/表格/代码块、与 Yjs 深度集成。
- **决策**：统一使用 ProseMirror Schema；富文本直接编辑，Markdown 模式通过 markdown ↔ ProseMirror 双向转换实现，共用同一份协同文档，避免双模型同步问题。
- **备选**：双编辑器（TipTap 与 Milkdown 各存一份）——两份文档难以合并；纯 Markdown 编辑器——富文本体验与协同光标定位受限。
- **后果**：Markdown 往返转换存在有损边界（需标注不支持语法）；换来单一数据源与一致的协同语义。

---

## 12. 风险与待确认

| 编号 | 风险 / 待确认 | 影响 | 应对 |
| --- | --- | --- | --- |
| R1 | 引入 Node 协同服务，与 proposal §5 技术栈表述不一致（ADR-002） | 评审需确认；多一个运行时 | 在评审中说明理由；若否决，退化为「Spring 纯转发 + 客户端快照」 |
| R2 | 模型供应商未定（Q2） | 影响上下文长度、JSON 稳定性、成本 | 适配层 + 参数化配置；提示词与缓存键解耦 |
| R3 | 中文全文检索相关性 | 搜索体验 | ngram + 结构化过滤；预留 ES 替换点（ADR-007） |
| R4 | 批注锚点在长文档频繁编辑后漂移 | 批注错位 | 位置 + 内容哈希重定位，失效降级为引用原文 |
| R5 | 协同与 Redis 同时故障时的增量丢失窗口（≤30s） | 数据完整性 | 提高快照频率、加强监控；在验收中明确该窗口 |
| R6 | 单机资源上限（2C4G） | 并发 200 时 AI Worker 与 API 争抢 | Worker 限并发、任务排队、必要时独立扩容 |
| R7 | 公开注册带来的滥用 | 配额与内容安全 | 注册限流、邮箱验证、AI 配额按用户、内容审核 |
