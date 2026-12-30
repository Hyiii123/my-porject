#!/usr/bin/env bash
set -euo pipefail

# =====================================================================
# 智问学伴 2C2G 单体版顺序安全启动脚本（严格防云盘并发 IOPS 抖动）
# =====================================================================

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
COMPOSE_FILE="${ROOT_DIR}/docker-compose.monolith.yml"
ENV_FILE="${ROOT_DIR}/.env.monolith"

if [[ ! -f "${ENV_FILE}" ]]; then
  echo "[WARN] 未找到 ${ENV_FILE}，使用默认环境变量（建议先复制 deploy/monolith/.env.monolith.example 为 .env.monolith）"
  COMPOSE_CMD=(docker compose -f "${COMPOSE_FILE}" -p zhiwen-monolith)
else
  COMPOSE_CMD=(docker compose --env-file "${ENV_FILE}" -f "${COMPOSE_FILE}" -p zhiwen-monolith)
  if [[ -z "${ZW_MONOLITH_HOST_PORT:-}" ]]; then
    ZW_MONOLITH_HOST_PORT="$(grep -E '^ZW_MONOLITH_HOST_PORT=' "${ENV_FILE}" | head -n 1 | cut -d= -f2- | tr -d '"' | tr -d "'" | tr -d '\r')"
  fi
fi
MONOLITH_HOST_PORT="${ZW_MONOLITH_HOST_PORT:-8080}"

# 1. 检查 Swap（2C2G 强烈建议挂载 2GB Swap 作为突发峰值安全垫）
SWAP_MB=$(free -m | awk '/^Swap:/{print $2}')
if [[ "${SWAP_MB:-0}" -lt 1024 ]]; then
  echo "[WARN] 当前宿主机 Swap 仅 ${SWAP_MB:-0}MB；2C2G 建议配置 2GB Swap："
  echo "       fallocate -l 2G /swapfile && chmod 600 /swapfile && mkswap /swapfile && swapon /swapfile"
fi

# 2. 校验本地预编译产物，杜绝在 2C2G 服务器上跑 Maven / Node 编译
if [[ ! -f "${ROOT_DIR}/zhiwen-monolith/target/zhiwen-monolith.jar" ]]; then
  echo "[ERROR] 缺少 ${ROOT_DIR}/zhiwen-monolith/target/zhiwen-monolith.jar"
  echo "        请先在开发机执行: mvn -pl zhiwen-monolith -am -DskipTests package 后上传 JAR"
  exit 1
fi
if [[ ! -f "${ROOT_DIR}/frontends/portal/dist/index.html" ]] || [[ ! -f "${ROOT_DIR}/frontends/business-admin/dist/index.html" ]]; then
  echo "[ERROR] 缺少前端 dist 产物，请先在开发机分别 build portal 与 business-admin 并同步 dist/"
  exit 1
fi

echo "==> [1/4] 启动 MySQL (2C2G 调优版) 与 Redis..."
"${COMPOSE_CMD[@]}" up -d mysql redis

echo "==> 等待 MySQL & Redis 健康就绪..."
INFRA_READY=false
for i in $(seq 1 30); do
  M_STATE=$(docker inspect -f '{{.State.Health.Status}}' zhiwen-mono-mysql 2>/dev/null || echo "starting")
  R_STATE=$(docker inspect -f '{{.State.Health.Status}}' zhiwen-mono-redis 2>/dev/null || echo "starting")
  if [[ "${M_STATE}" == "healthy" && "${R_STATE}" == "healthy" ]]; then
    echo "    MySQL & Redis 均已就绪！"
    INFRA_READY=true
    break
  fi
  sleep 3
done
if [[ "${INFRA_READY}" != "true" ]]; then
  echo "[ERROR] MySQL(${M_STATE:-unknown}) 或 Redis(${R_STATE:-unknown}) 在 90s 内未就绪，终止启动。"
  exit 1
fi

if [[ "${INIT_FRESH_DB:-false}" == "true" ]]; then
  echo "==> [1.5/4] 执行全新空库全量初始化与 V2..V46 增量迁移..."
  bash "${ROOT_DIR}/deploy/monolith/init-fresh-db.sh"
fi

echo "==> [2/4] 顺序构建并启动单体后端 zhiwen-monolith..."
"${COMPOSE_CMD[@]}" up -d --build monolith

echo "==> 等待单体后端健康探针 (http://127.0.0.1:${MONOLITH_HOST_PORT}/health)..."
MONO_READY=false
for i in $(seq 1 40); do
  if curl -fsS "http://127.0.0.1:${MONOLITH_HOST_PORT}/health" >/dev/null 2>&1; then
    echo "    zhiwen-monolith 健康就绪！"
    MONO_READY=true
    break
  fi
  sleep 3
done
if [[ "${MONO_READY}" != "true" ]]; then
  echo "[ERROR] zhiwen-monolith 在 120s 内未通过健康检查，最近日志如下："
  docker logs --tail 40 zhiwen-monolith 2>&1 || true
  exit 1
fi

echo "==> [3/4] 启动合并双端 Nginx (portal:18081 + business-admin:18082)..."
"${COMPOSE_CMD[@]}" up -d web

echo "==> [4/4] 当前容器状态与真实物理内存占用："
"${COMPOSE_CMD[@]}" ps
docker stats --no-stream --format "table {{.Name}}\t{{.CPUPerc}}\t{{.MemUsage}}\t{{.MemPerc}}" \
  zhiwen-mono-mysql zhiwen-mono-redis zhiwen-monolith zhiwen-mono-web
free -h
