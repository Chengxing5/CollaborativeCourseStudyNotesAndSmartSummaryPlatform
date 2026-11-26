#!/usr/bin/env bash
# MySQL 全量备份（保留 7 天），建议由宿主机 crontab 每日执行
set -euo pipefail

BACKUP_DIR="${BACKUP_DIR:-./backups}"
KEEP_DAYS="${KEEP_DAYS:-7}"
STAMP=$(date +%Y%m%d-%H%M%S)

mkdir -p "$BACKUP_DIR"
docker compose exec -T mysql sh -c \
  'exec mysqldump -u root -p"$MYSQL_ROOT_PASSWORD" --single-transaction --routines --triggers "$MYSQL_DATABASE"' \
  > "${BACKUP_DIR}/notes-${STAMP}.sql.gz" 2>/dev/null || \
  docker compose exec -T mysql sh -c \
  'exec mysqldump -u root -p"$MYSQL_ROOT_PASSWORD" --single-transaction --routines --triggers "$MYSQL_DATABASE" | gzip' \
  > "${BACKUP_DIR}/notes-${STAMP}.sql.gz"

find "$BACKUP_DIR" -name 'notes-*.sql.gz' -mtime "+${KEEP_DAYS}" -delete
echo "备份完成: ${BACKUP_DIR}/notes-${STAMP}.sql.gz"
