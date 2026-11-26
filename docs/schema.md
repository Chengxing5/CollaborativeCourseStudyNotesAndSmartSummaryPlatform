# 数据库结构说明

迁移脚本：`backend/src/main/resources/db/migration/V1__schema.sql`、`V2__seed.sql`（Flyway 启动时自动执行）。

## 表一览

| 领域 | 表 | 说明 |
| --- | --- | --- |
| 账号 | `user` | 邮箱唯一，`role` = USER/ADMIN，`status` = 1 正常 / 0 禁用 |
| 课程 | `course` | 邀请码唯一，支持有效期与使用上限 |
| 课程 | `course_member` | 联合主键 `(course_id, user_id)`，角色 OWNER/EDITOR/VIEWER |
| 课程 | `chapter` | `sort_path` 物化排序路径（如 `/0001/0002/`） |
| 课程 | `material` | MinIO 对象元数据（bucket + object_key） |
| 笔记 | `note` | 主表；`visibility` 四级；`version` 乐观锁；`deleted_at` 软删除 |
| 笔记 | `note_doc` | 最新 Yjs 状态（MEDIUMBLOB，服务端快照） |
| 笔记 | `note_version` | 版本链：FULL/ROLLBACK 存 `content`，其余存相对 `base_version_id` 的 `patch` |
| 笔记 | `note_permission` | SELECTED 可见性的单篇授权（READ/WRITE） |
| 笔记 | `note_draft` | 服务端草稿（与前端 IndexedDB 双保险） |
| 笔记 | `note_tag` / `tag` | 课程维度标签 |
| 笔记 | `favorite` | 收藏（联合主键） |
| 协作 | `comment` | 评论与批注共用；`anchor_*` 非空即批注，`status` 含 DETACHED 表示锚点失效 |
| 通知 | `notification` | 评论、@提及、邀请、AI 任务、配额、系统 |
| AI | `ai_task` | 异步任务状态机 PENDING/RUNNING/SUCCESS/FAILED/CANCELLED |
| AI | `ai_cache` | `cache_key` = SHA-256(内容 + 风格 + 长度 + 模型 + 提示词版本) |
| AI | `ai_usage` | 按天/模型/类型聚合 token 与成本 |
| 统计 | `stats_daily` | T+1 聚合，`(scope, target_id, day)` 唯一 |
| 管理 | `audit_log` | 只追加；记录前后值摘要、IP、traceId |
| 管理 | `app_setting` | 系统参数键值（管理后台可改） |

## 索引与检索

- `note`：`(course_id, chapter_id, updated_at)`、`(course_id, visibility)`、`(author_id, updated_at)`
- `note`：`FULLTEXT (title, content_text) WITH PARSER ngram` —— 中文全文检索（需 MySQL `ngram_token_size=2`）
- `note_permission` / `note_tag` / `favorite`、`comment(note_id, created_at)` 支撑权限过滤与时间线
- 大字段 `note_doc.state` 独立成表，列表查询不触碰

## 向量表（PostgreSQL）

由应用在启动后首次使用时自动创建：

```sql
CREATE EXTENSION IF NOT EXISTS vector;
CREATE TABLE note_chunk (
  id BIGSERIAL PRIMARY KEY,
  note_id BIGINT NOT NULL,
  course_id BIGINT NOT NULL,
  chunk_no INT NOT NULL,
  content TEXT NOT NULL,
  embedding vector(1024),
  updated_at TIMESTAMP NOT NULL DEFAULT now()
);
```

维度由 `EMBEDDING_DIM` 控制，检索使用 `<=>` 余弦距离，召回前按可见笔记 ID 过滤。
