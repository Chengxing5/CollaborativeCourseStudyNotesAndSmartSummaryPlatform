# 课程学习笔记协同与智能摘要平台

面向课程场景的「笔记 + 协同 + AI」平台：学生在浏览器中协作编写课程笔记，平台基于笔记提供结构化摘要、课程综述与可溯源的 RAG 问答。

- 需求：`design/proposal.md`
- 设计（含 13 条 ADR）：`design/design.md`
- 用例图：`design/use-case.puml`
- 任务拆分：`design/task.md`

## 技术栈

| 层次 | 选型 |
| --- | --- |
| 前端 | Vue 3 + TypeScript + Vite + Pinia + Element Plus + TipTap（ProseMirror） |
| 实时协同 | Yjs（CRDT）+ Hocuspocus（Node.js 协同服务） |
| 后端 | Spring Boot 3（JDK 17）+ Spring Security + JWT + MyBatis-Plus |
| 数据库 | MySQL 8（Flyway 迁移，FULLTEXT ngram） |
| 缓存/队列 | Redis 7（会话、协同状态、AI 任务 Stream、限流、配额） |
| 对象存储 | MinIO（S3 兼容，预签名直传） |
| 向量检索 | PostgreSQL + pgvector（不可用时降级关键词召回） |
| 部署 | Docker Compose + Nginx |

## 目录结构

```
backend/      Spring Boot 应用（auth/course/note/collab/version/summary/qa/aigate/search/stats/admin）
frontend/     Vue 3 单页应用（课程、编辑器、搜索、AI 面板、管理后台）
collab/       Yjs 协同服务（Hocuspocus + 后端内部接口）
deploy/       Nginx 配置
scripts/      初始化、备份、压测脚本
design/       需求、设计、用例图、任务清单
```

## 快速开始（Docker Compose）

```bash
cp .env.example .env          # 修改数据库、Redis、MinIO、JWT、模型 API Key 等
docker compose up -d --build  # 首次构建约 5-10 分钟
bash scripts/init.sh          # 等待就绪并校验初始管理员
```

- 访问：<http://localhost>
- 初始管理员：`admin@example.com` / `Admin@123456`（可用 `ADMIN_EMAIL` / `ADMIN_PASSWORD` 覆盖，登录后请立即修改）
- 协同 WebSocket 由 Nginx 的 `/collab` 路径转发到 `collab:1234`
- 未配置 `AI_API_KEY` 时，AI 能力（摘要/问答）会明确报错，其余功能不受影响

> 端口：web 80、app 8080、MinIO 控制台 9001。数据库与 Redis 默认不对外暴露。

## 本地开发

依赖：JDK 17+、Maven 3.9+、Node 20+、Docker（用于 MySQL/Redis/MinIO/pgvector）。

```bash
# 1. 基础设施
docker compose up -d mysql redis minio pgvector

# 2. 后端（:8080）
cd backend && mvn spring-boot:run

# 3. 协同服务（:1234）
cd collab && npm install && npm start

# 4. 前端（:5173，代理 /api 与 /collab）
cd frontend && npm install && npm run dev
```

本地开发时后端使用 `application.yml` 中的默认值；把 `.env` 的关键变量导出为环境变量即可覆盖（`MYSQL_HOST`、`REDIS_HOST`、`AI_API_KEY`、`JWT_SECRET` 等）。

## 功能与实现位置

| 功能 | 位置 |
| --- | --- |
| 注册/登录/JWT/强制下线 | `backend/.../auth`、`security` |
| 课程、成员、章节、资料 | `backend/.../course` |
| 笔记 CRUD、可见性、标签、回收站、草稿 | `backend/.../note`、`frontend/src/views/NoteEditorView.vue` |
| 协同编辑、在线光标、断线重连 | `collab/server.js`、`frontend/src/components/RichEditor.vue` |
| 版本快照/对比/回滚、评论批注、@提及、收藏 | `backend/.../version`、`frontend/src/components/VersionPanel.vue` |
| 摘要、关键词、综述、导图、卡片 | `backend/.../summary`、`frontend/src/components/AiSummaryPanel.vue` |
| RAG 问答与引用 | `backend/.../qa`、`frontend/src/components/QaPanel.vue` |
| AI 任务/配额/缓存/熔断 | `backend/.../aigate` |
| 全文检索、通知 | `backend/.../search` |
| 统计、管理后台、审计 | `backend/.../stats`、`admin` |

## 测试

```bash
# 后端单元测试（JWT、权限矩阵、版本链还原、缓存键）
cd backend && mvn test

# 前端单元测试（文本转义/高亮、格式化）
cd frontend && npm test

# 前端构建（含 vue-tsc 类型检查）
cd frontend && npm run build

# 端到端（需完整环境）
cd frontend && npx playwright install chromium && npm run e2e

# 压测（需 k6）
k6 run scripts/load-test.js -e BASE_URL=http://localhost
```

验收标准与实现的对照见 `docs/acceptance.md`，数据库结构说明见 `docs/schema.md`。

## 关键配置

| 变量 | 说明 |
| --- | --- |
| `JWT_SECRET` | 至少 32 字节，应用与协同服务共用 |
| `INTERNAL_TOKEN` | 后端 ↔ 协同服务的内部接口令牌 |
| `AI_BASE_URL` / `AI_API_KEY` / `AI_CHAT_MODEL` / `AI_EMBEDDING_MODEL` | OpenAI 兼容模型配置 |
| `VECTOR_ENABLED` | 关闭后问答自动使用关键词召回 |
| `QUOTA_DAILY_SUMMARY` / `QUOTA_DAILY_QA` | 每用户每日 AI 配额 |
| `WORKER_ENABLED` / `SCHEDULER_ENABLED` | 控制 AI 任务消费与定时任务在哪个进程运行 |

## 已知简化

- 图片/附件插入：后端提供预签名直传与存储，编辑器内嵌图片上传 UI 未实现（可用 Markdown 链接或后续接入）。
- 课程资料仅支持 PB 级单文件上传与预签名下载，未做 Office 在线转换。
- 协同服务在版本回滚后通过断开房间触发客户端重载，极端并发下可能出现短暂内容闪烁。
- 协同状态丢失窗口 ≤ 30 秒（ADR-003），与设计文档一致。
