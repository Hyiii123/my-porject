#!/usr/bin/env bash
set -euo pipefail

# =====================================================================
# 智问学伴 2C2G 单体版：全新空库全量初始化与 V2..V46 增量迁移脚本（幂等可重入）
# 适用场景：在全新空白服务器从零部署单体版（若是旧微服务迁服，请直接用 migrate-from-microservices.sh）
# =====================================================================

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
ENV_FILE="${ROOT_DIR}/.env.monolith"
MYSQL_CONTAINER="${MYSQL_CONTAINER:-zhiwen-mono-mysql}"

if [[ -f "${ENV_FILE}" && -z "${ZW_MYSQL_ROOT_PASSWORD:-}" ]]; then
  ZW_MYSQL_ROOT_PASSWORD="$(grep -E '^ZW_MYSQL_ROOT_PASSWORD=' "${ENV_FILE}" | head -n 1 | cut -d= -f2- | tr -d '"' | tr -d "'" | tr -d '\r' || true)"
fi
MYSQL_PWD="${ZW_MYSQL_ROOT_PASSWORD:?ZW_MYSQL_ROOT_PASSWORD must be set}"

mysql_exec() {
  local db="${1:-}"
  shift || true
  if [[ -n "${db}" ]]; then
    docker exec -i -e MYSQL_PWD="${MYSQL_PWD}" "${MYSQL_CONTAINER}" mysql -uroot --default-character-set=utf8mb4 "${db}" "$@"
  else
    docker exec -i -e MYSQL_PWD="${MYSQL_PWD}" "${MYSQL_CONTAINER}" mysql -uroot --default-character-set=utf8mb4 "$@"
  fi
}

echo "==> [1/4] 检查 5 个逻辑库与基础表结构..."
mysql_exec "" <<'SQL'
CREATE DATABASE IF NOT EXISTS zhiwen_system DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
CREATE DATABASE IF NOT EXISTS zhiwen_education DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
CREATE DATABASE IF NOT EXISTS zhiwen_trade DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
CREATE DATABASE IF NOT EXISTS zhiwen_customer DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
CREATE DATABASE IF NOT EXISTS zhiwen_file DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;

CREATE TABLE IF NOT EXISTS zhiwen_system.monolith_migration_history (
  version VARCHAR(64) NOT NULL PRIMARY KEY,
  script VARCHAR(255) NOT NULL,
  target_db VARCHAR(64) NOT NULL,
  applied_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
SQL

# 确认各基础库若为空则补灌基础 DDL
ensure_base_sql() {
  local db="$1"
  local sql_file="$2"
  local table_cnt
  table_cnt="$(mysql_exec "" -Nse "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='${db}' AND table_name <> 'monolith_migration_history';")"
  if [[ "${table_cnt:-0}" -eq 0 ]]; then
    echo "    -> 导入基础库脚本: ${db} <= $(basename "${sql_file}")"
    mysql_exec "${db}" < "${sql_file}"
  fi
}

ensure_base_sql "zhiwen_system"    "${ROOT_DIR}/sql/zhiwen-system.sql"
ensure_base_sql "zhiwen_education" "${ROOT_DIR}/sql/zhiwen-education.sql"
ensure_base_sql "zhiwen_trade"     "${ROOT_DIR}/sql/zhiwen-trade.sql"
ensure_base_sql "zhiwen_customer"  "${ROOT_DIR}/sql/zhiwen-customer.sql"
ensure_base_sql "zhiwen_file"      "${ROOT_DIR}/sql/zhiwen-file.sql"

echo "==> [2/4] 按版本号自然顺序遍历执行 sql/migrations/V*.sql..."

# 解析迁移脚本归属默认库：优先读取文件内 USE <db>; 语句，再按历史命名规则兜底
resolve_target_db() {
  local fname="$1"
  local fpath="${ROOT_DIR}/sql/migrations/${fname}"
  if [[ -f "${fpath}" ]]; then
    local detected
    detected="$(grep -iE '^[[:space:]]*USE[[:space:]]+`?[a-zA-Z0-9_]+`?[[:space:]]*;' "${fpath}" | head -n 1 | sed -E 's/^[[:space:]]*[Uu][Ss][Ee][[:space:]]+`?([a-zA-Z0-9_]+)`?.*/\1/' || true)"
    if [[ -n "${detected}" ]]; then
      echo "${detected}"
      return
    fi
  fi
  case "${fname}" in
    V33__*|V39__*) echo "zhiwen_education" ;;
    V40__*) echo "zhiwen_trade" ;;
    V35__*|V36__*|V37__*|V38__*|V38_1__*|V41__*|V43__*|V44__*|V45__*|V46__*) echo "zhiwen_customer" ;;
    *) echo "zhiwen_system" ;;
  esac
}

# 生成自然排序的迁移列表（确保 V2..V9 < V10..V38 < V38_1 < V39..V46）
MIGRATIONS="$(python3 - "${ROOT_DIR}/sql/migrations" <<'PY'
import os, re, sys
root = sys.argv[1]
files = [f for f in os.listdir(root) if re.match(r'^V\d+(_\d+)?__.*\.sql$', f)]
def key(name):
    m = re.match(r'^V(\d+)(?:_(\d+))?__', name)
    return (int(m.group(1)), int(m.group(2) or 0), name)
for f in sorted(files, key=key):
    print(f)
PY
)"

APPLIED_NOW=0
SKIPPED=0

while IFS= read -r fname; do
  [[ -z "${fname}" ]] && continue
  ver="${fname%%__*}"
  already="$(mysql_exec "" -Nse "SELECT COUNT(*) FROM zhiwen_system.monolith_migration_history WHERE version='${ver}';")"
  if [[ "${already:-0}" -gt 0 ]]; then
    SKIPPED=$((SKIPPED + 1))
    continue
  fi
  target_db="$(resolve_target_db "${fname}")"
  echo "    -> 执行迁移 ${ver} [${target_db}]: ${fname}"
  mysql_exec "${target_db}" < "${ROOT_DIR}/sql/migrations/${fname}"
  mysql_exec "" -e "INSERT INTO zhiwen_system.monolith_migration_history(version, script, target_db) VALUES ('${ver}', '${fname}', '${target_db}');"
  APPLIED_NOW=$((APPLIED_NOW + 1))
done <<< "${MIGRATIONS}"

echo "==> [3/4] 迁移完成：本次新执行 ${APPLIED_NOW} 个，跳过已执行 ${SKIPPED} 个。"
echo "==> [4/4] 5 逻辑库当前表数量核验："
mysql_exec "" -e "
SELECT table_schema AS db_name, COUNT(*) AS table_count
FROM information_schema.tables
WHERE table_schema IN ('zhiwen_system','zhiwen_education','zhiwen_trade','zhiwen_customer','zhiwen_file')
GROUP BY table_schema
ORDER BY table_schema;"
