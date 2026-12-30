#!/usr/bin/env bash
set -euo pipefail

# =====================================================================
# 从现有微服务版 ECS (zhiwen-mysql) 一键导出全量 5 库数据、上传文件与面试录音
# 用于后续无缝迁移到 2C2G 单体版服务器（100% 表结构兼容，零数据改造）
# =====================================================================

BACKUP_DIR="${1:-/opt/zhiwen/backups/monolith_migration_$(date +%Y%m%d_%H%M%S)}"
MYSQL_CONTAINER="${MYSQL_CONTAINER:-zhiwen-mysql}"
MYSQL_PWD="${ZW_MYSQL_ROOT_PASSWORD:-}"

if [[ -z "${MYSQL_PWD}" ]]; then
  echo "[ERROR] 请先通过环境变量提供数据库密码：ZW_MYSQL_ROOT_PASSWORD=xxx bash $0"
  exit 1
fi

mkdir -p "${BACKUP_DIR}"
echo "==> [1/3] 导出微服务 5 大业务库（不含 nacos_config）至 ${BACKUP_DIR}/zhiwen_5dbs.sql.gz ..."
docker exec "${MYSQL_CONTAINER}" mysqldump \
  -uroot -p"${MYSQL_PWD}" \
  --single-transaction --routines --triggers --hex-blob --set-gtid-purged=OFF \
  --databases zhiwen_system zhiwen_education zhiwen_trade zhiwen_customer zhiwen_file \
  | gzip > "${BACKUP_DIR}/zhiwen_5dbs.sql.gz"

echo "==> [2/3] 归档用户上传文件卷与面试录音目录..."
if [[ -d /opt/zhiwen/data/interview-recordings ]]; then
  tar -czf "${BACKUP_DIR}/interview-recordings.tar.gz" -C /opt/zhiwen/data interview-recordings
fi
if docker volume inspect tianji_file_uploads >/dev/null 2>&1; then
  docker run --rm -v tianji_file_uploads:/src:ro -v "${BACKUP_DIR}":/dst alpine \
    tar -czf /dst/file-uploads.tar.gz -C /src .
elif docker volume inspect zhiwen_file_uploads >/dev/null 2>&1; then
  docker run --rm -v zhiwen_file_uploads:/src:ro -v "${BACKUP_DIR}":/dst alpine \
    tar -czf /dst/file-uploads.tar.gz -C /src .
fi

echo "==> [3/3] 导出完成！产物清单："
ls -lh "${BACKUP_DIR}"
echo ""
echo "在目标 2C2G 单体服务器导入命令示例："
echo "  1) gunzip < zhiwen_5dbs.sql.gz | docker exec -i zhiwen-mono-mysql mysql -uroot -p\"\$ZW_MYSQL_ROOT_PASSWORD\""
echo "  2) docker run --rm -v zhiwen-monolith_zhiwen_mono_uploads:/dst -v \"\$(pwd)\":/src:ro alpine tar -xzf /src/file-uploads.tar.gz -C /dst"
echo "  3) docker run --rm -v zhiwen-monolith_zhiwen_mono_recordings:/dst -v \"\$(pwd)\":/src:ro alpine tar -xzf /src/interview-recordings.tar.gz -C /dst --strip-components=1"
