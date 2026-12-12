# 课程学习笔记协同与智能摘要平台

> 《高级软件工程》课程项目实践提交仓库  
> 仓库地址：<https://github.com/Chengxing5/CollaborativeCourseStudyNotesAndSmartSummaryPlatform>

## 项目概述

高校课程学习中，课堂笔记普遍面临**散落孤立、课后整理成本高、复习检索困难**等痛点。本项目围绕高校课程场景，构建了一套面向学生协作的「笔记 + 实时协同 + AI 辅助」一体化学习平台，旨在形成 **“一起写、AI 帮着理、随时查得到”** 的课程知识沉淀闭环：

- **课程级知识组织**：以课程、章节目录树、标签与课件资料为骨架组织学习内容，支持邀请码/链接加入与 `OWNER / EDITOR / VIEWER` 角色管理。
- **无锁多人实时协同**：基于 TipTap（ProseMirror）与 Yjs（CRDT）构建协同编辑体验，通过独立 Node.js（Hocuspocus）协同服务实现在线成员与光标同步、冲突自动合并、防抖快照落库及断线单人降级编辑。
- **精细权限与增量版本**：笔记默认 `PRIVATE`（私有），支持 `PRIVATE / COURSE / SELECTED / PUBLIC` 四级可见性与资源级鉴权；采用“全量基线 + 增量 Diff 补丁”版本链，支持差异对比与安全回滚（并通过 Redis 发布订阅通知在线房间重载）。
- **结构化智能摘要与可溯源 RAG 问答**：通过统一 AI 网关（OpenAI 兼容协议）与 Redis Stream 异步任务队列，提供单篇结构化摘要、关键词建议、思维导图大纲、复习卡片与课程聚合综述；基于 `pgvector` 与 MySQL `ngram` 混合召回实现流式课程问答，回答附带原文来源定位并在无依据时明确拒答。
- **工程化治理与一键部署**：内置配额限流、SHA-256 结果缓存、连续失败熔断、站内通知、学习统计、后台内容审核与只追加审计日志，提供 Docker Compose 全栈一键编排。

---

## 小组成员及分工

本小组共 4 名成员。项目采用“主力开发攻坚 + 纵向业务分工建模与验收”的协作模式，确保全员参与需求分析、建模评审、测试与文档沉淀全流程：

| 成员姓名 | 角色定位 | 主要职责与纵向负责模块 |
| --- | --- | --- |
| **孙佳琦** | 组长、主力开发 | 统筹项目进度与整体架构定型，牵头编写需求草案、系统设计文档（含 13 条 ADR）与任务清单；完成项目绝大部分代码编写工作，涵盖 Spring Boot 3 后端 12 个业务模块、Node.js（Hocuspocus + Yjs）实时协同服务、Vue 3 + TipTap 前端全部核心页面、Flyway 数据库迁移脚本、Docker Compose 部署编排及核心单元测试；负责代码集成、仓库管理与项目实践报告统稿。 |
| **徐瑞** | 需求分析与前端走查 | 纵向负责“账号认证、课程组织、笔记基础编辑”板块的需求细化、用户痛点梳理与用例规格说明撰写；跟进课程列表、章节管理、编辑器双模式等前端页面交互走查，负责项目实践报告第 1 章系统概述、第 2 章产品分析及第 3 章部分用例文档整理。 |
| **马晨玺** | 系统建模与文档校对 | 纵向负责“实时协同编辑、版本管理、评论批注、全文检索与通知”板块的静态分析与动态交互建模；协助整理类设计说明、顺序图逻辑核对及数据库表结构说明文档，参与多浏览器窗口协同编辑验证，负责项目实践报告第 4 章系统分析与设计及相关图表校对。 |
| **周威** | AI 业务分析与测试整理 | 纵向负责“智能摘要、课程 RAG 问答、AI 治理、学习统计与管理后台”板块的用例分析与测试方案制定；梳理单元测试与 Playwright 端到端测试清单，核对安全与验收条目，负责项目实践报告第 6 章系统测试、第 7 章部分总结及附录资料汇总。 |

---

## 项目文档与实践报告

- **项目实践报告（Word 版）**：[`docs/report/《高级软件工程》项目实践报告.docx`](docs/report/《高级软件工程》项目实践报告.docx)
- **项目实践报告（Markdown 版）**：[`docs/report/《高级软件工程》项目实践报告.md`](docs/report/《高级软件工程》项目实践报告.md)
- **需求提案**：[`design/proposal.md`](design/proposal.md)
- **系统设计（含 13 条 ADR）**：[`design/design.md`](design/design.md)
- **用例图源码**：[`design/use-case.puml`](design/use-case.puml)
- **任务拆解清单**：[`design/task.md`](design/task.md)
- **接口文档**：[`docs/api.md`](docs/api.md)
- **数据库结构说明**：[`docs/schema.md`](docs/schema.md)
- **部署与运维说明**：[`docs/deploy.md`](docs/deploy.md)
- **验收标准对照**：[`docs/acceptance.md`](docs/acceptance.md)

---

## 技术栈

| 层次 | 选型 |
| --- | --- |
| 前端 | Vue 3.5 + TypeScript 5.6 + Vite 5.4 + Pinia + Element Plus + TipTap（ProseMirror） |
| 实时协同 | Yjs 13（CRDT）+ Hocuspocus 2（Node.js 协同服务） |
| 后端 | Spring Boot 3.3（JDK 17）+ Spring Security + JWT（JJWT）+ MyBatis-Plus 3.5 |
| 数据库 | MySQL 8.0（Flyway 自动迁移，FULLTEXT ngram 中文分词） |
| 缓存与队列 | Redis 7（JWT 黑白名单、限流、配额、AI 任务 Stream、Pub/Sub 重载广播） |
| 对象存储 | MinIO（S3 兼容，5 分钟预签名直传与下载） |
| 向量检索 | PostgreSQL 16 + pgvector（不可用时自动降级 MySQL 关键词召回） |
| 测试与压测 | JUnit 5 + Mockito、Vitest + jsdom、Playwright E2E、k6 压测 |
| 部署运维 | Docker Compose + Nginx（静态资源、API/SSE 反代、WebSocket 协议升级） |

---

## 目录结构

```text
CollaborativeCourseStudyNotesAndSmartSummaryPlatform/
├── backend/       # Spring Boot 3 后端应用（12 个业务领域模块 + Flyway 迁移 + 19 个单元测试）
├── frontend/      # Vue 3 单页应用（12 个业务视图 + 5 个核心组件 + Vitest / Playwright）
├── collab/        # Node.js 实时协同服务（Hocuspocus + Yjs + 后端内部回调接口）
├── deploy/        # Nginx 反向代理与 WebSocket 转发配置
├── design/        # 需求文档、系统设计文档（含 13 条 ADR）、用例图与任务拆解
├── docs/          # API 文档、数据库说明、部署手册、验收对照与项目实践报告（docs/report/）
├── scripts/       # 初始化 init.sh、备份 backup.sh 与 k6 压测脚本 load-test.js
├── docker-compose.yml
└── .env.example
```

---

## 快速开始（Docker Compose）

```bash
cp .env.example .env          # 修改数据库、Redis、MinIO、JWT、大模型 API Key 等配置
docker compose up -d --build  # 首次构建约 5-10 分钟
bash scripts/init.sh          # 等待服务就绪并校验初始管理员
```

- **访问入口**：<http://localhost>
- **初始管理员**：`admin@example.com` / `Admin@123456`（支持通过 `ADMIN_EMAIL` / `ADMIN_PASSWORD` 覆盖，首次登录后请立即修改密码）
- **协同 WebSocket**：由 Nginx `/collab` 路径自动协议升级并转发至 `collab:1234`
- **无密钥降级**：未配置 `AI_API_KEY` 时，AI 摘要与问答会返回明确提示，笔记编辑、实时协同、版本管理与全文检索等其余功能不受影响

> 暴露端口：`web` 80、`app` 8080、`MinIO` 控制台 9001。MySQL、Redis 与 pgvector 默认仅在 Docker 内网通信，不对外暴露。

---

## 本地开发

依赖环境：JDK 17+、Maven 3.9+、Node.js 20+、Docker（用于拉起 MySQL / Redis / MinIO / pgvector）。

```bash
# 1. 启动基础设施
docker compose up -d mysql redis minio pgvector

# 2. 启动后端（:8080）
cd backend && mvn spring-boot:run

# 3. 启动协同服务（:1234）
cd collab && npm install && npm start

# 4. 启动前端（:5173，内置 /api 与 /collab 代理）
cd frontend && npm install && npm run dev
```

---

## 功能模块与源码位置

| 功能模块 | 源码位置 |
| --- | --- |
| 注册、登录、JWT 双令牌、强制下线 | `backend/.../auth`、`backend/.../security` |
| 课程、邀请码、成员角色、章节树、资料直传 | `backend/.../course` |
| 笔记 CRUD、四级可见性、标签、草稿、回收站 | `backend/.../note`、`frontend/src/views/NoteEditorView.vue` |
| 实时协同编辑、在线光标、断线重连与降级 | `collab/server.js`、`backend/.../collab`、`frontend/src/components/RichEditor.vue` |
| 增量版本快照、Diff 对比、回滚、评论批注、收藏 | `backend/.../version`、`frontend/src/components/VersionPanel.vue` |
| 单篇摘要、关键词、课程综述、导图、复习卡片 | `backend/.../summary`、`frontend/src/components/AiSummaryPanel.vue` |
| 课程 RAG 问答、向量召回与原文引用溯源 | `backend/.../qa`、`frontend/src/components/QaPanel.vue` |
| 统一 AI 网关、异步队列、配额、缓存与熔断 | `backend/.../aigate` |
| 中文全文检索（ngram）、站内通知中心 | `backend/.../search` |
| 学习数据统计、管理后台与只追加审计日志 | `backend/.../stats`、`backend/.../admin` |

---

## 测试与验证

```bash
# 后端单元测试（19 个用例：JWT、权限矩阵、增量版本链还原、AI 缓存键）
cd backend && mvn test

# 前端单元测试（6 个用例：XSS 转义、搜索高亮、文本与时间格式化）
cd frontend && npm test

# 前端类型检查与构建
cd frontend && npm run build

# 端到端核心链路测试（需启动完整环境）
cd frontend && npx playwright install chromium && npm run e2e

# 200 并发性能压测（需安装 k6）
k6 run scripts/load-test.js -e BASE_URL=http://localhost
```

---

## 关键环境变量

| 变量名 | 说明 |
| --- | --- |
| `JWT_SECRET` | 至少 32 字节，Spring Boot 与协同服务共用 |
| `INTERNAL_TOKEN` | 后端与协同服务内部接口鉴权令牌 |
| `AI_BASE_URL` / `AI_API_KEY` / `AI_CHAT_MODEL` / `AI_EMBEDDING_MODEL` | OpenAI 兼容模型服务配置 |
| `VECTOR_ENABLED` | 关闭后 RAG 问答自动降级为 MySQL 关键词召回 |
| `QUOTA_DAILY_SUMMARY` / `QUOTA_DAILY_QA` | 每用户每日摘要与问答配额上限 |
| `WORKER_ENABLED` / `SCHEDULER_ENABLED` | 控制 AI 异步消费与定时任务运行进程 |

---

## 已知简化与边界说明

- **图片与附件上传**：后端已提供 MinIO 预签名直传与存储能力，编辑器内嵌可视化插图按钮留待后续接入（当前可通过 Markdown 链接引用）。
- **课程资料预览**：支持课程资料预签名上传与下载，未内置 Office 文档在线格式转换。
- **回滚协同同步**：版本回滚后通过 Redis `collab:reload` 通知协同服务断开房间触发客户端重新加载，极端并发下可能出现短暂画面刷新。
- **协同快照窗口**：协同状态按 30 秒防抖回写数据库（ADR-003），极端双节点同时断电情况下最多丢失一个快照周期的增量。
