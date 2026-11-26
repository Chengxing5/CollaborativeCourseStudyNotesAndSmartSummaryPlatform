# 验收标准对照（proposal §4）

> 状态说明：✅ 已实现并有自动化/可复现验证；🟡 已实现，需在完整环境（Docker）中按步骤验收；⚪ 未覆盖或依赖外部服务。

| # | proposal §4 验收标准 | 实现位置 | 验证方式 | 状态 |
| --- | --- | --- | --- | --- |
| 1 | 12 项范围全部具备可演示功能，核心闭环端到端可用 | backend 12 个模块、frontend 12 个页面 | `frontend/e2e/critical-flow.spec.ts`；`design/task.md` 逐项对照 | 🟡 |
| 2 | 3 会话同时编辑 10 分钟一致；断网 30s 重连一致 | `collab/server.js`、`RichEditor.vue` | 人工：多浏览器 + DevTools 离线；Playwright 可扩展 | 🟡 |
| 3 | 越权 403；重启后内容与版本可恢复；对比回滚正确 | `PermissionService`、`VersionService` | `PermissionServiceTest`、`VersionServiceTest`（版本链还原） | ✅ |
| 4 | 摘要结构合法、P90 < 30s、缓存命中不重复计费、过期标记、配额提示 | `SummaryService`、`AiGateway` | `AiGatewayCacheKeyTest`；人工调用真实模型 | 🟡 |
| 5 | 问答附来源、可跳转；无资料时明确说明 | `QaService`、`QaPanel.vue` | 人工：完整环境提问；代码路径含「未找到依据」分支 | 🟡 |
| 6 | 200 并发 / 1 万笔记，首屏 <2s、接口 <300ms、搜索 <500ms | `scripts/load-test.js`、索引与缓存设计 | `k6 run scripts/load-test.js` | 🟡 |
| 7 | 密码加密、全量鉴权、XSS 过滤、上传校验、限流 | `SecurityConfig`、`JwtAuthFilter`、DOMPurify 等价清洗（入库前）、`MinioService`、`RedisService.tryConsume` | `JwtServiceTest`、`PermissionServiceTest`；人工安全用例 | ✅ |
| 8 | 干净机器 `docker compose up -d` 30 分钟内启动并创建管理员 | `docker-compose.yml`、`AdminInitializer`、`scripts/init.sh` | 按 README 执行 | 🟡 |
| 9 | 需求/数据库/接口/部署文档与实现一致 | `design/*`、`docs/schema.md`、`README.md` | 文档评审 | ✅ |

## 关键自动化用例

| 测试 | 覆盖点 |
| --- | --- |
| `JwtServiceTest` | Access/Collab 令牌签发与解析、篡改拒绝、吊销检测、弱密钥拦截 |
| `PermissionServiceTest` | 四级可见性 + 课程角色 + 管理员审核读权限的完整判定矩阵 |
| `VersionServiceTest` | 增量 patch 链还原（ADR-011）与基线读取 |
| `AiGatewayCacheKeyTest` | 缓存键稳定性、模型/提示词版本隔离 |
| `frontend/src/utils/text.spec.ts` | 搜索高亮转义（XSS 防护）、格式化 |
| `frontend/e2e/critical-flow.spec.ts` | 注册 → 建课 → 写笔记 → 搜索 闭环 |

## 待完整环境验证的项

以下项目已实现，但本仓库开发环境未提供 Docker 与外部模型服务，需在实际部署后执行：

1. Flyway 迁移在 MySQL 8 上首次执行（ngram 解析器）；
2. 多人协同、断线重连、在线光标；
3. AI 摘要 / 综述 / 问答（需要 `AI_API_KEY`）；
4. 压测指标（k6）；
5. 全链路 `docker compose up -d` 一键部署。
