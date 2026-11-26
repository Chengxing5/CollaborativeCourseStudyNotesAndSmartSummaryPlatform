#!/usr/bin/env bash
# 初始化：等待服务就绪 → 校验初始管理员 → 输出访问信息
set -euo pipefail

BASE_URL="${BASE_URL:-http://localhost}"
ADMIN_EMAIL="${ADMIN_EMAIL:-admin@example.com}"
ADMIN_PASSWORD="${ADMIN_PASSWORD:-Admin@123456}"

echo "==> 等待后端健康检查通过"
for i in $(seq 1 60); do
  if curl -fsS "${BASE_URL}/api/v1/auth/login" -o /dev/null -X POST \
      -H 'Content-Type: application/json' -d '{}' 2>/dev/null; then
    break
  fi
  if curl -fsS "${BASE_URL}/api/v1/auth/login" -o /dev/null -X POST \
      -H 'Content-Type: application/json' -d '{}' 2>/dev/null; then
    break
  fi
  if curl -fsS "${BASE_URL}" -o /dev/null 2>/dev/null; then
    echo "==> 前端已可访问"
    break
  fi
  sleep 2
  if [ "$i" -eq 60 ]; then
    echo "!! 服务在 120 秒内未就绪，请查看 docker compose logs app" >&2
    exit 1
  fi
done

echo "==> 使用初始管理员登录校验"
LOGIN=$(curl -fsS -X POST "${BASE_URL}/api/v1/auth/login" \
  -H 'Content-Type: application/json' \
  -d "{\"email\":\"${ADMIN_EMAIL}\",\"password\":\"${ADMIN_PASSWORD}\"}" || true)

if echo "$LOGIN" | grep -q '"accessToken"'; then
  echo "==> 管理员登录成功"
else
  echo "!! 管理员登录失败，请检查 ADMIN_EMAIL / ADMIN_PASSWORD 或查看 app 日志" >&2
  echo "$LOGIN" >&2
  exit 1
fi

cat <<EOF

部署完成 🎉

  访问地址: ${BASE_URL}
  管理员账号: ${ADMIN_EMAIL}
  管理员密码: ${ADMIN_PASSWORD}

  提示：首次登录后请在「个人中心」修改密码，并在 .env 中更换 JWT_SECRET 与各项默认口令。

EOF
