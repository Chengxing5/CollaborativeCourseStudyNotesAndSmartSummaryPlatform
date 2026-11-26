# 部署与运维

## 组件

| 服务 | 镜像/构建 | 端口 | 说明 |
| --- | --- | --- | --- |
| `web` | `frontend/Dockerfile` | 80 | Nginx：静态资源 + `/api` 反代 + `/collab` WS 升级 |
| `app` | `backend/Dockerfile` | 8080 | REST/SSE、Flyway 迁移、定时任务 |
| `worker` | 同 `app` 镜像 | - | `WORKER_ENABLED=true`，消费 AI 任务 |
| `collab` | `collab/Dockerfile` | 1234 | Hocuspocus 协同服务 |
| `mysql` | `mysql:8.0` | 3306（内网） | 业务主库，`ngram_token_size=2` |
| `redis` | `redis:7-alpine` | 6379（内网） | 缓存 / 会话 / Stream / 限流 / 协同状态 |
| `minio` | `minio/minio` | 9000/9001 | 对象存储（控制台 9001） |
| `pgvector` | `pgvector/pgvector:pg16` | 5432（内网） | 笔记分块向量 |

## 首次部署

```bash
cp .env.example .env      # 修改所有默认口令、JWT_SECRET、INTERNAL_TOKEN、模型配置
docker compose up -d --build
bash scripts/init.sh
```

启动顺序由 `depends_on` + 健康检查保证：`mysql/redis` → `app`（Flyway 建表 + 初始管理员）→ `worker/collab` → `web`。

## 日常运维

| 操作 | 命令 |
| --- | --- |
| 查看日志 | `docker compose logs -f app` / `-f collab` |
| 健康检查 | `curl http://localhost:8080/actuator/health`（liveness/readiness 已开启） |
| 数据库备份 | `bash scripts/backup.sh`（建议 crontab 每日执行，保留 7 天） |
| 重启协同服务 | `docker compose restart collab`（客户端自动重连并同步状态） |
| 更新应用 | `git pull && docker compose up -d --build app worker collab web` |

## 关键环境变量

| 变量 | 说明 |
| --- | --- |
| `JWT_SECRET` | ≥ 32 字节，应用与协同服务共用 |
| `INTERNAL_TOKEN` | 后端 ↔ 协同服务内部接口令牌 |
| `AI_BASE_URL` / `AI_API_KEY` / `AI_CHAT_MODEL` / `AI_EMBEDDING_MODEL` | OpenAI 兼容模型 |
| `VECTOR_ENABLED` | 关闭后问答降级关键词召回 |
| `WORKER_ENABLED` / `SCHEDULER_ENABLED` | 多实例部署时避免重复消费与重复调度 |
| `QUOTA_DAILY_SUMMARY` / `QUOTA_DAILY_QA` | 每用户每日 AI 配额 |

## 容量与安全建议

- 资源基线：2C4G 可运行；并发 200 建议 4C8G，并将 `worker` 独立扩容。
- 生产环境启用 HTTPS：`deploy/nginx.conf` 内已给出 443 配置模板，挂载证书后开启 HSTS。
- MySQL/Redis/MinIO/pgvector 不对外暴露端口，仅通过 Compose 内网访问。
- 初始管理员登录后立即修改密码，并在 `.env` 中更换所有默认口令。
- 备份：MySQL 全量 + binlog 7 天；MinIO 数据目录定期同步到异地。
