# 接口说明（REST / SSE / WebSocket）

- 前缀：`/api/v1`
- 统一响应：`{ code, message, data, traceId }`，`code = 0` 为成功
- 认证：`Authorization: Bearer <accessToken>`；刷新：`POST /auth/refresh`
- 分页：`{ page, size, total, items }`
- 错误码：`401xx` 账号、`402xx` 课程、`403xx` 笔记、`404xx` 协同、`405xx` AI、`5xxxx` 系统

## 认证与账号

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| POST | `/auth/register` | 注册（邮箱、密码、昵称） |
| POST | `/auth/login` | 登录（5 次/分钟/IP 限流） |
| POST | `/auth/refresh` | 刷新令牌（旧 refresh 立即失效） |
| POST | `/auth/logout` | 登出（当前 access 进入黑名单） |
| GET/PATCH | `/users/me` | 个人信息 |
| POST | `/users/me/password` | 修改密码（旧令牌失效） |
| POST | `/users/me/avatar/presign` | 头像预签名直传 |

## 课程

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET/POST | `/courses` | 我的课程 / 创建课程 |
| POST | `/courses/join` | 通过邀请码加入 |
| GET | `/courses/{id}` | 课程详情 |
| GET | `/courses/{id}/members` | 成员列表 |
| PATCH/DELETE | `/courses/{id}/members/{userId}` | 调整角色 / 移除成员（OWNER） |
| GET/POST | `/courses/{id}/chapters` | 章节列表 / 新建 |
| PATCH/DELETE | `/chapters/{chapterId}` | 重命名 / 删除 |
| POST | `/courses/{id}/chapters/reorder` | 拖拽排序（重写 sort_path） |
| POST | `/courses/{id}/materials/presign` | 资料预签名直传 |
| POST/GET | `/courses/{id}/materials` | 确认上传 / 资料列表 |
| GET | `/materials/{id}/download` | 获取下载地址 |

## 笔记

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET/POST | `/courses/{id}/notes` | 笔记列表（章节/标签/关键词筛选） / 新建 |
| GET/PATCH/DELETE | `/notes/{id}` | 详情 / 更新（乐观锁 version）/ 软删除 |
| POST | `/notes/{id}/restore` | 回收站恢复 |
| GET | `/notes/recycle-bin` | 回收站列表 |
| GET/PUT | `/notes/{id}/draft` | 服务端草稿 |
| POST/DELETE | `/notes/{id}/favorite` | 收藏 / 取消收藏 |
| GET | `/favorites` | 收藏列表 |
| GET/POST | `/courses/{id}/tags` | 标签列表 / 新建 |
| POST | `/notes/{id}/tags` | 设置笔记标签 |
| GET/PUT | `/notes/{id}/permissions` | 笔记授权（SELECTED 可见性） |

## 协同

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| POST | `/notes/{id}/collab-token` | 签发短期协同令牌（60s） |
| WS | `/collab`（Nginx）→ `collab:1234` | Hocuspocus 协议，文档名 = noteId，token 走 auth 消息 |
| GET | `/collab/internal/notes/{id}/doc` | 内部：初始状态（`X-Internal-Token`） |
| GET | `/collab/internal/notes/{id}/permission?userId=` | 内部：实时权限 |
| POST | `/collab/internal/notes/{id}/snapshot` | 内部：快照回写 |

## 版本与评论

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/notes/{id}/versions` | 版本列表 |
| GET | `/notes/{id}/versions/{versionNo}` | 版本内容（沿 patch 链还原） |
| GET | `/notes/{id}/versions/{versionNo}/diff?to=` | 版本差异（unified diff） |
| POST | `/notes/{id}/versions/rollback` | 回滚（生成 ROLLBACK 新版本） |
| GET/POST | `/notes/{id}/comments` | 评论 / 批注列表与新建 |
| POST | `/comments/{id}/resolve` | 标记已解决 |
| DELETE | `/comments/{id}` | 删除评论 |

## AI（异步任务 + SSE）

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| POST | `/notes/{id}/summary` | 单篇摘要（style/length），命中缓存直接返回 |
| POST | `/notes/{id}/keywords` | 关键词与标签建议 |
| POST | `/notes/{id}/mindmap` | 思维导图 / 大纲 |
| POST | `/notes/{id}/cards` | 复习卡片 |
| POST | `/courses/{id}/synthesis` | 课程综述 |
| POST | `/notes/{id}/summary/adopt` | 采纳到笔记 |
| GET | `/tasks/{id}` | 任务状态 |
| GET | `/tasks/{id}/events` | SSE 进度（`event: task`） |
| POST | `/tasks/{id}/cancel` | 取消任务 |
| POST | `/courses/{id}/qa` | RAG 问答（SSE：`delta` / `done` / `error`） |
| GET | `/ai/quota` | 今日配额与用量 |

## 检索 / 通知 / 统计 / 管理

| 方法 | 路径 | 说明 |
| --- | --- | --- |
| GET | `/search?q=&courseId=&chapterId=&tagId=` | 全文检索（仅返回可见笔记） |
| GET | `/notifications` | 通知列表 |
| GET | `/notifications/unread-count` | 未读数 |
| POST | `/notifications/read` / `/read-all` | 已读 |
| GET | `/stats/me`、`/courses/{id}/stats` | 个人 / 课程统计 |
| GET | `/admin/users`、PATCH `/admin/users/{id}/status` | 用户管理 |
| GET | `/admin/notes`、POST `/admin/notes/{id}/takedown` | 内容审核 |
| GET/PUT | `/admin/settings` | 系统参数 |
| GET | `/admin/ai/usage`、`/admin/audit-logs` | AI 用量与审计 |

所有 `/admin/**` 需要 `ADMIN` 角色；其余接口默认需要登录，资源级权限由 `PermissionService` 统一判定。
