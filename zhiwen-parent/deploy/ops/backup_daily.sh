#!/usr/bin/env bash
# ==============================================================================
# 智问学伴 - 生产数据每日自动化备份脚本 (MySQL 全库逻辑备份 + Qdrant 快照)
# 建议 Crontab: 30 3 * * * /opt/zhiwen/zhiwen-parent/deploy/ops/backup_daily.sh >> /var/log/zhiwen-backup.log 2>&1
# ==============================================================================
set -euo pipefail
export PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin

BASE_DIR="/opt/zhiwen/zhiwen-parent"
ENV_FILE="${BASE_DIR}/.env"
BACKUP_ROOT="${BACKUP_ROOT:-/opt/zhiwen/backups/daily}"
RETENTION_DAYS="${RETENTION_DAYS:-14}"
MYSQL_CTR="${MYSQL_CTR:-zhiwen-mysql}"

if [[ -z "${ZW_MYSQL_ROOT_PASSWORD:-}" && -f "${ENV_FILE}" ]]; then
  ZW_MYSQL_ROOT_PASSWORD="$(grep -E '^ZW_MYSQL_ROOT_PASSWORD=' "${ENV_FILE}" | head -n 1 | cut -d= -f2- | tr -d '"' | tr -d "'" | tr -d '\r' || true)"
fi
MYSQL_ROOT_PWD="${ZW_MYSQL_ROOT_PASSWORD:?ZW_MYSQL_ROOT_PASSWORD must be set in .env}"

QDRANT_URL="${QDRANT_URL:-http://127.0.0.1:16333}"
DATE_TAG="$(date +%Y%m%d_%H%M%S)"
TARGET_DIR="${BACKUP_ROOT}/${DATE_TAG}"

mkdir -p "${TARGET_DIR}"
echo "[$(date '+%F %T')] Starting daily backup -> ${TARGET_DIR}"

# 1. MySQL 全业务库一致性热备 (--single-transaction 不锁表)，严禁静默吞掉报错
DUMP_FILE="${TARGET_DIR}/mysql_all_${DATE_TAG}.sql.gz"
ERR_LOG="${TARGET_DIR}/mysqldump.err"
if ! docker exec -e MYSQL_PWD="${MYSQL_ROOT_PWD}" "${MYSQL_CTR}" mysqldump \
  -uroot \
  --single-transaction --routines --triggers --hex-blob \
  --databases zhiwen_system zhiwen_education zhiwen_trade zhiwen_customer zhiwen_file nacos_config \
  2>"${ERR_LOG}" | gzip -6 > "${DUMP_FILE}"; then
  echo "[ERROR] MySQL mysqldump failed! stderr:" >&2
  cat "${ERR_LOG}" >&2 || true
  rm -f "${DUMP_FILE}"
  exit 1
fi
DUMP_BYTES="$(stat -c%s "${DUMP_FILE}" 2>/dev/null || echo 0)"
if [[ "${DUMP_BYTES}" -lt 10240 ]]; then
  echo "[ERROR] MySQL backup file unexpectedly small (${DUMP_BYTES} bytes)! stderr:" >&2
  cat "${ERR_LOG}" >&2 || true
  exit 1
fi
rm -f "${ERR_LOG}"
echo "[$(date '+%F %T')] MySQL backup complete: $(du -h "${DUMP_FILE}" | awk '{print $1}') (${DUMP_BYTES} bytes)"

# 2. Qdrant 向量集合快照触发与元信息留档
if curl -fsS --max-time 5 "${QDRANT_URL}/collections" > "${TARGET_DIR}/qdrant_collections.json" 2>/dev/null; then
  curl -fsS --max-time 15 -X POST "${QDRANT_URL}/collections/zhiwen_knowledge/snapshots" \
    > "${TARGET_DIR}/qdrant_snapshot_receipt.json" 2>/dev/null || true
  echo "[$(date '+%F %T')] Qdrant snapshot receipt saved."
fi

# 3. 14 天滚动清理旧备份，防止云盘写满
find "${BACKUP_ROOT}" -mindepth 1 -maxdepth 1 -type d -mtime +"${RETENTION_DAYS}" -exec rm -rf {} +
echo "[$(date '+%F %T')] Daily backup completed successfully (retention=${RETENTION_DAYS}d)."
