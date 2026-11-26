# 课程学习笔记协同与智能摘要平台 — 任务清单

## 元信息

- 关联规范：`design/proposal.md`、`design/design.md`、`design/use-case.puml`
- 任务总数：17
- 预计总执行时间：约 75h（含测试；关键路径约 55h，可并行组见下）
- 执行策略：按依赖关系顺序执行，独立任务可并行执行

**依赖关系（DAG）**

```
Task 1 → 2 → 3 ─┬→ 4 → 5 → 6 ─┬→ 7        （7 / 8 / 10 可并行）
                │              ├→ 8 → 9
                │              └→ 10 → 11、12 （11 / 12 可并行）
                │                      └→ 14 （另需 4）
                ├→ 13（另需 9）
                └→ 15（依赖 4–14 完成后统一集成）
Task 16（依赖 15） → 17（依赖全部）
```

**并行建议**：Task 7 与 Task 8 可分别由两人并行；Task 11 与 Task 12 共用 `AiGateway` 但互不依赖，可并行；Task 13、Task 14 在 M3 完成后可与 Task 11/12 并行收尾。

---

## Task 1: 创建项目结构与基础配置

描述：初始化仓库骨架，建立后端、前端、协同服务、部署与脚本五部分目录；锁定依赖版本；提供配置模板与本地启动说明。

输入：`design/design.md` §2（分层与模块划分）、§9（部署拓扑）；`design/proposal.md` §5（技术栈）

输出：
- `backend/`（Spring Boot 3 + JDK 17 + Maven，包含 `auth/course/note/collab/version/summary/qa/aigate/search/stats/admin/ops/common` 包）
- `frontend/`（Vue 3 + TS + Vite + Pinia + Vue Router + Element Plus）
- `collab/`（Node.js 协同服务骨架）
- `deploy/`（docker-compose 骨架、nginx.conf）、`scripts/`、`.env.example`、`README.md`

依赖：无

验收标准：
- [ ] 目录结构与 design.md §2.2 的模块划分一致，13 个业务包均已建立
- [ ] `mvn -q -DskipTests package`、`npm run build`、`docker compose config` 均成功
- [ ] `.env.example` 覆盖数据库、Redis、MinIO、pgvector、模型 `base_url/api_key/model`、JWT 密钥
- [ ] README 写明本地启动顺序与端口约定

---

## Task 2: 数据模型与迁移脚本

描述：用 Flyway 落库 design.md §4 的全部核心表、联合索引、中文全文索引与初始数据。

输入：`design/design.md` §4（ER 与关键表）、ADR-007、ADR-011

输出：
- `backend/src/main/resources/db/migration/V1__schema.sql`（16 张表 + 索引 + `FULLTEXT ... WITH PARSER ngram`）
- `V2__seed.sql`（初始管理员、默认系统参数、默认 AI 配额）
- `docs/schema.md`（表与 design.md §4 的对照）

依赖：Task 1

验收标准：
- [ ] 空库启动自动迁移，重复启动幂等（Flyway 校验通过）
- [ ] 所有表 `utf8mb4`，`note_doc.state` 为大字段且独立于列表查询
- [ ] `note` 的 FULLTEXT 可命中中文关键词；`note(course_id, chapter_id, updated_at)` 索引存在
- [ ] `note_version` 支持 `base_version_id` 链式还原，`ai_cache.cache_key` 为主键

---

## Task 3: 通用基础设施

描述：实现跨模块共享的技术底座，避免各业务模块重复造轮子。

输入：`design/design.md` §2.2、§6、§7；ADR-004、ADR-005、ADR-006

输出：
- `common`：统一响应 `{code, message, data, traceId}`、异常体系与错误码分段、分页、`traceId` 过滤器
- 鉴权切面：`@RequirePermission` + `PermissionInterceptor`（默认拒绝）
- `MinIO` 客户端（预签名上传/下载）、Redis 封装（缓存/令牌桶/Stream 生产者）、`Idempotency-Key` 支持

依赖：Task 1、Task 2

验收标准：
- [ ] 未标注权限的接口默认拒绝，越权统一 403 且不泄露资源存在性
- [ ] `traceId` 贯穿日志与响应体
- [ ] 预签名上传可用，URL 5 分钟后失效
- [ ] 相同 `Idempotency-Key` 重复提交只产生一次副作用

---

## Task 4: 账号与认证（auth）

描述：实现注册、登录、登出、刷新、个人中心与强制下线机制。

输入：`design/design.md` §3.1；ADR-004

输出：`/auth/register|login|refresh|logout`、`/users/me`、JWT 过滤器、Redis `jti` 白名单、头像上传、登录限流、前端登录/注册/个人中心页

依赖：Task 3

验收标准：
- [ ] Access 2h、Refresh 7d；登出后旧 Access Token 立即 401
- [ ] 管理员禁用用户后，该用户下一次请求即 401
- [ ] 密码 Argon2id 存储；登录失败与限流（5 次/分/IP）返回统一错误
- [ ] 个人信息修改与头像上传闭环可用，单测覆盖鉴权分支

---

## Task 5: 课程组织（course）

描述：实现课程、成员、章节与课程资料的全流程。

输入：`design/design.md` §3.2；`design/proposal.md` §3.2-2

输出：课程 CRUD、邀请码/签名链接加入、成员角色管理、章节树（拖拽排序）、资料预签名上传与预览、前端课程列表/详情/成员/章节页

依赖：Task 4

验收标准：
- [ ] `OWNER/EDITOR/VIEWER` 权限矩阵与用例一致，非成员访问一律 403
- [ ] 邀请码可设有效期与使用上限，过期/超限明确报错
- [ ] 章节重排后 `sort_path` 正确持久化，刷新顺序不变
- [ ] 资料上传 ≤ 50MB，类型白名单与 MIME 嗅探生效，预览走 5 分钟预签名 URL

---

## Task 6: 笔记编辑（note）

描述：实现笔记的创建、编辑、可见性、自动保存草稿、标签与回收站，并接入 TipTap 编辑器。

输入：`design/design.md` §3.3；ADR-013

输出：笔记 CRUD 接口、`visibility` 四级、`note_draft` 草稿、标签体系、软删除与 30 天清理任务、前端编辑器页（富文本/Markdown 双模式）、笔记列表与筛选

依赖：Task 5

验收标准：
- [ ] 富文本与 Markdown 模式共用同一文档模型，切换不丢内容
- [ ] 断网/刷新后草稿可恢复（IndexedDB + `note_draft` 双保险）
- [ ] PRIVATE/SELECTED 笔记对其他用户不可见、不可检索
- [ ] 删除后进入回收站，可恢复；30 天清理任务命中

---

## Task 7: 全文检索与消息（search）

描述：实现中文全文检索与站内通知中心。

输入：`design/design.md` §3.9；ADR-007

输出：`SearchPort` 接口与 MySQL FULLTEXT 实现、`/search` 接口、通知中心（评论/@/邀请/任务完成/配额预警）、前端搜索页与通知铃铛

依赖：Task 6

验收标准：
- [ ] 1 万条笔记数据集下搜索 P90 < 500ms
- [ ] 结果仅包含当前用户可见笔记；支持课程、章节、标签、时间过滤
- [ ] 通知未读计数准确，支持单条/批量已读
- [ ] `SearchPort` 实现与调用方解耦，便于后续替换 ES

---

## Task 8: 协同服务与编辑器集成（collab）

描述：搭建 Yjs 协同服务，完成协同令牌、房间、增量广播、Awareness 与快照回写，并接入前端编辑器。

输入：`design/design.md` §3.4、§5.1、§6.2；ADR-002、ADR-003

输出：
- `collab/`：按 `noteId` 建房间、令牌校验、增量合并与广播、Awareness、状态回写 Redis、快照触发调用后端
- `backend`：`POST /notes/{id}/collab-token`、内部快照接口、`note_doc` 持久化
- 前端：y-prosemirror 集成、在线成员/光标、断线重连、协同不可用降级为单人编辑

依赖：Task 6

验收标准：
- [ ] 3 个浏览器会话同时编辑 10 分钟，内容完全一致、无丢失
- [ ] 强制断网 30 秒后重连，内容与在线成员状态一致
- [ ] 无权限/令牌过期无法建立 WS 连接；被撤销权限时连接被踢出
- [ ] 快照条件（空闲 30s / 500 次更新 / 最后一人离开）生效，重启后内容可恢复
- [ ] 协同服务停止时前端自动降级为单人编辑 + 乐观锁

---

## Task 9: 版本与协作交流（version）

描述：实现版本快照、对比、回滚，以及评论、段落批注、@提及与收藏。

输入：`design/design.md` §3.5、§5.4；ADR-011

输出：版本列表/详情/diff/回滚接口、`note_version` 增量存储与基线段、评论与批注（锚点重定位）、@提及通知、收藏、前端版本对比页与评论区

依赖：Task 8

验收标准：
- [ ] 内容哈希相同的快照被跳过；每 20 版或 7 天生成全量基线
- [ ] diff 正确展示段落与字符级差异；回滚生成 `kind=ROLLBACK` 新版本且历史不删
- [ ] 文档大幅改动后批注锚点可重定位，失败时降级为引用原文
- [ ] @提及产生站内通知；收藏操作幂等

---

## Task 10: AI 治理（aigate）

描述：实现统一 AI 网关、异步任务队列、配额、缓存、重试与降级。

输入：`design/design.md` §3.8、§5.2；ADR-009、ADR-010

输出：
- `AiGateway`（chat/embedding/streaming 适配、provider 配置化、提示词版本管理）
- `ai_task` 状态机 + Redis Stream 生产/消费 + Worker 骨架
- 配额校验与记账、`ai_cache` 读写、SSE 进度订阅、重试与熔断
- `/tasks/{id}`、`/tasks/{id}/events`

依赖：Task 3、Task 6

验收标准：
- [ ] 缓存键包含 `model + prompt_version`，命中时不重复计费
- [ ] 提交返回 `202 + taskId`；SSE 可收进度，断线可回退轮询
- [ ] 模型超时重试 3 次后失败并返回可读原因；连续失败触发熔断
- [ ] 配额超限返回明确错误码与提示

---

## Task 11: 智能摘要（summary）

描述：实现单篇摘要、关键词与标签建议、章节/课程综述、思维导图/大纲、复习卡片，以及 AI 内容的采纳/编辑/丢弃。

输入：`design/design.md` §3.6、§5.2

输出：分块（500–800 tokens，重叠 80）、Map-Reduce 处理器、结构化 JSON 校验、四类生成任务、结果过期标记、前端摘要面板与卡片/导图视图

依赖：Task 10

验收标准：
- [ ] 单篇摘要端到端 P90 < 30s（超出时排队并展示进度）
- [ ] 输出结构合法（概述 + 要点 + 关键词 + 来源编号），来源可跳转原文
- [ ] 笔记内容变更后原摘要标记「已过期」，可重新生成
- [ ] 采纳后写入笔记并与原内容可区分；编辑/丢弃不产生残留

---

## Task 12: 智能问答与向量检索（qa）

描述：实现笔记分块向量化、混合召回与流式 RAG 问答。

输入：`design/design.md` §3.7、§5.3；ADR-008

输出：分块与 embedding 同步任务、pgvector 检索、关键词召回、去重重排、`/courses/{id}/qa` 流式接口、引用映射与跳转、降级策略、前端问答页

依赖：Task 10

验收标准：
- [ ] 回答附带来源编号，点击跳转到原文片段并高亮
- [ ] 无相关片段时明确回答「未找到依据」，不编造
- [ ] 不可见笔记不参与召回（含权限变更后的清理）
- [ ] pgvector 不可用时自动降级为关键词召回并标注

---

## Task 13: 学习统计（stats）

描述：实现个人与课程维度的学习统计与贡献排行。

输入：`design/design.md` §3.10

输出：统计接口、T+1 聚合任务（`stats_daily`）、Redis 实时计数、脱敏排行、前端统计页（图表）

依赖：Task 6、Task 9

验收标准：
- [ ] 聚合任务可重复执行且结果一致（幂等）
- [ ] 排行展示脱敏昵称，不泄露用户标识
- [ ] 统计口径与明细可对账，接口 P90 < 300ms

---

## Task 14: 管理后台与审计（admin）

描述：实现用户、内容审核、AI 配置与用量、系统参数与审计日志。

输入：`design/design.md` §3.11、§7

输出：`/admin/users|reports|ai/config|ai/usage|settings|audit-logs`、审计切面、前端管理后台

依赖：Task 4、Task 10

验收标准：
- [ ] 仅管理员角色可访问，越权 403
- [ ] 审计记录包含操作者、对象、前后值摘要、IP、traceId，且只追加
- [ ] AI 模型与配额修改后热生效；用量统计与 `ai_usage` 一致
- [ ] 下架内容后，普通用户立即不可见

---

## Task 15: 前端整体集成与体验

描述：统一前端工程化与交互体验，串起 4–14 的全部页面。

输入：`design/design.md` §2.1、§8

输出：路由与权限守卫、全局状态与错误处理、统一空态/加载态/失败重试、响应式布局（≥ 400px）、首屏性能优化

依赖：Task 4–14

验收标准：
- [ ] 未登录访问受限路由跳转登录，登录后回跳原页面
- [ ] 首屏 P90 < 2s（路由懒加载 + 首屏接口合并）
- [ ] 400px 宽度下无横向滚动，核心流程可完成
- [ ] 接口异常有统一提示，网络恢复后关键页面可重试

---

## Task 16: 部署与运维（ops）

描述：交付可复现的一键部署与运维能力。

输入：`design/design.md` §9；ADR-012

输出：完整 `docker-compose.yml`（nginx、app、worker、collab、mysql、redis、minio、pgvector）、`nginx.conf`（TLS/静态资源/WS Upgrade/限流）、`scripts/init.sh`（初始化管理员）、健康检查与备份脚本、部署文档

依赖：Task 15

验收标准：
- [ ] 干净机器按 README 执行 `docker compose up -d`，30 分钟内完成启动并创建管理员
- [ ] WebSocket 经 Nginx 正常升级；HTTPS 与 wss 生效
- [ ] 服务重启后笔记内容与最近版本完整恢复
- [ ] `/actuator/health` 正确区分 liveness / readiness

---

## Task 17: 测试与验收

描述：补齐自动化测试与验收证据，覆盖 proposal §4 的九条标准。

输入：`design/proposal.md` §4；`design/design.md` §8

输出：后端单测与集成测试（JUnit 5 + Mockito）、前端单测（Vitest）、E2E（Playwright）核心链路、压测脚本（200 并发 / 1 万笔记）、安全测试清单与报告

依赖：Task 1–16

验收标准：
- [ ] E2E 覆盖「注册登录 → 建课 → 写笔记 → 多人协同 → 共享评论 → 生成摘要 → 搜索复习」全链路
- [ ] 压测达到 proposal §4-6 的性能指标并留存报告
- [ ] 越权、XSS、恶意上传、限流、配额超限用例通过
- [ ] proposal §4 的 1–9 条验收标准逐条有对应证据（截图/日志/报告）
