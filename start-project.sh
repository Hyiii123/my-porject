#!/usr/bin/env bash
# ==============================================================================
# 智问学伴 (Zhiwen) 项目启动与状态管理脚本 (Bash / WSL / Git Bash)
# 支持免密 SSH 自动直连（优先，流式不限流）与阿里云 Workbench CLI 自动回退
# 可通过环境变量覆写：ZW_TRANSPORT=auto|ssh|workbench  ZW_SSH_HOST=zhiwen-ecs
# ==============================================================================

set -euo pipefail

INSTANCE_ID="${ZW_INSTANCE_ID:-i-f8z1loc07p8p5ve8c7jf}"
SSH_HOST="${ZW_SSH_HOST:-zhiwen-ecs}"
TRANSPORT="${ZW_TRANSPORT:-auto}"
ACTION="${1:-start}"
SERVICE="${2:-}"
EXTRA="${3:-}"

ACTION="$(echo "$ACTION" | tr '[:upper:]' '[:lower:]')"
case "$ACTION" in
    start|stop|restart|status|health|check|logs) ;;
    *)
        echo "[ERROR] 不支持的操作指令: '${ACTION}'" >&2
        echo "用法: $0 {start|stop|restart|status|health|logs} [service_name] [lines]" >&2
        exit 1
        ;;
esac

if [ -n "$SERVICE" ] && [[ ! "$SERVICE" =~ ^[a-zA-Z0-9_-]+$ ]]; then
    echo "[ERROR] 非法服务名称: '${SERVICE}'" >&2
    exit 1
fi
if [ -n "$EXTRA" ] && [[ ! "$EXTRA" =~ ^[0-9]+$ ]]; then
    echo "[ERROR] 附加参数必须为正整数（如日志行数），当前值: '${EXTRA}'" >&2
    exit 1
fi

WORKBENCH_BIN=""
if command -v workbench &>/dev/null; then
    WORKBENCH_BIN="workbench"
elif [ -f "/d/nodejs_global/workbench.exe" ]; then
    WORKBENCH_BIN="/d/nodejs_global/workbench.exe"
elif [ -f "D:/nodejs_global/workbench.exe" ]; then
    WORKBENCH_BIN="D:/nodejs_global/workbench.exe"
fi

SELECTED_TRANSPORT=""
if [ "$TRANSPORT" = "ssh" ]; then
    command -v ssh &>/dev/null || { echo "[ERROR] 未检测到 ssh 客户端" >&2; exit 1; }
    SELECTED_TRANSPORT="ssh"
elif [ "$TRANSPORT" = "workbench" ]; then
    [ -n "$WORKBENCH_BIN" ] || { echo "[ERROR] 未检测到 workbench CLI 工具" >&2; exit 1; }
    SELECTED_TRANSPORT="workbench"
else
    if command -v ssh &>/dev/null && ssh -o BatchMode=yes -o ConnectTimeout=5 -o StrictHostKeyChecking=accept-new "${SSH_HOST}" "exit 0" 2>/dev/null; then
        SELECTED_TRANSPORT="ssh"
    elif [ -n "$WORKBENCH_BIN" ]; then
        SELECTED_TRANSPORT="workbench"
    else
        echo "[ERROR] 免密 SSH (${SSH_HOST}) 不可达且未检测到 workbench CLI，无法连接 ECS" >&2
        exit 1
    fi
fi

CMD="/opt/zhiwen/zhiwen-parent/scripts/manage-project.sh ${ACTION}"
[ -n "$SERVICE" ] && CMD="${CMD} ${SERVICE}"
[ -n "$EXTRA" ] && CMD="${CMD} ${EXTRA}"

echo "=============================================================================="
echo "   智问学伴 (Zhiwen) 远程服务器控制台 (ECS: ${INSTANCE_ID} | 通道: ${SELECTED_TRANSPORT})"
echo "=============================================================================="
echo "正在远程执行指令: [${ACTION}${SERVICE:+ ${SERVICE}}${EXTRA:+ ${EXTRA}}] ..."
echo ""

TIMEOUT=180
if [ "$ACTION" = "start" ] || [ "$ACTION" = "restart" ]; then
    if [ -z "$SERVICE" ]; then
        TIMEOUT=900
    else
        TIMEOUT=300
    fi
fi

if [ "$SELECTED_TRANSPORT" = "ssh" ]; then
    ssh -o BatchMode=yes -o ConnectTimeout=10 -o ServerAliveInterval=15 -o ServerAliveCountMax=60 "${SSH_HOST}" "${CMD}"
else
    "$WORKBENCH_BIN" exec --instance-id "${INSTANCE_ID}" --timeout "${TIMEOUT}" --command "${CMD}"
fi

if [ "$ACTION" = "health" ] || [ "$ACTION" = "check" ]; then
    echo "   快捷入口: 学生端 https://zhiwenedu.online  |  业务管理端 https://admin.zhiwenedu.online"
fi
