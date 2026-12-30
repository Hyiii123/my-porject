#!/usr/bin/env bash
# ==============================================================================
# 智问学伴 (Zhiwen) 项目启动与状态管理脚本 (Bash / WSL / Git Bash)
# ==============================================================================

set -euo pipefail

INSTANCE_ID="i-f8z1loc07p8p5ve8c7jf"
ACTION="${1:-start}"
SERVICE="${2:-}"

echo "=============================================================================="
echo "   智问学伴 (Zhiwen) 远程服务器控制台 (ECS: ${INSTANCE_ID})"
echo "=============================================================================="

if ! command -v workbench &>/dev/null; then
    if [ -f "/d/nodejs_global/workbench.exe" ]; then
        WORKBENCH_BIN="/d/nodejs_global/workbench.exe"
    elif [ -f "D:/nodejs_global/workbench.exe" ]; then
        WORKBENCH_BIN="D:/nodejs_global/workbench.exe"
    else
        echo "[ERROR] 未检测到 workbench CLI 工具，请检查 PATH 环境变量" >&2
        exit 1
    fi
else
    WORKBENCH_BIN="workbench"
fi

echo "[1/2] 正在校验阿里云 ECS 实时公网 IP..."
PUB_IP="$("$WORKBENCH_BIN" exec --instance-id "${INSTANCE_ID}" --timeout 30 --command "curl -s --connect-timeout 3 http://100.100.100.200/latest/meta-data/eipv4" 2>/dev/null | grep -oE '([0-9]{1,3}\.){3}[0-9]{1,3}' | head -n1 || true)"
if [ -z "$PUB_IP" ]; then
    PUB_IP="47.121.28.132"
    echo "[WARN] 未能实时读取元数据 IP，使用记录值: ${PUB_IP}"
else
    echo "      ECS 公网 IP: ${PUB_IP}"
fi

CMD="/opt/zhiwen/zhiwen-parent/scripts/manage-project.sh ${ACTION}"
if [ -n "$SERVICE" ]; then
    CMD="${CMD} ${SERVICE}"
    echo "[2/2] 正在远程执行指令: [${ACTION} ${SERVICE}]..."
else
    echo "[2/2] 正在远程执行指令: [${ACTION}]..."
fi
echo ""

# 全量冷启动最高约 800s，留足 900s 预算避免 premature timeout (exit 124)
TIMEOUT=180
if [ "$ACTION" = "start" ] || [ "$ACTION" = "restart" ]; then
    if [ -z "$SERVICE" ]; then
        TIMEOUT=900
    else
        TIMEOUT=300
    fi
fi

"$WORKBENCH_BIN" exec --instance-id "${INSTANCE_ID}" --timeout "${TIMEOUT}" --command "${CMD}"

if [ "$ACTION" = "start" ] || [ "$ACTION" = "status" ] || [ "$ACTION" = "health" ] || [ "$ACTION" = "check" ]; then
    echo ""
    echo "=============================================================================="
    echo "   访问链接汇总:"
    echo "   • 学生端主站 (HTTPS 域名推荐)    : https://zhiwenedu.online"
    echo "   • 业务管理端 (HTTPS 域名推荐)    : https://admin.zhiwenedu.online"
    echo "   • 学生端备用 (HTTP)              : http://${PUB_IP}:18081"
    echo "   • 学生端备用 (HTTPS/H2)          : https://${PUB_IP}:18443"
    echo "   • 运营管理端备用 (HTTP)          : http://${PUB_IP}:18082"
    echo "   • API 网关统一入口               : http://${PUB_IP}:8080"
    echo "   • Nacos 配置与注册中心           : http://${PUB_IP}:8848/nacos"
    echo "   • 推荐算法健康检查 (Recommend)   : http://${PUB_IP}:15000/api/recommend/health"
    echo "   • 向量检索健康检查 (Embedding)   : http://${PUB_IP}:18000/health"
    echo "=============================================================================="
fi
