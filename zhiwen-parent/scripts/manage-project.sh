#!/bin/bash
# ==============================================================================
# 智问学伴 (Zhiwen) 全栈项目运维与一键启停脚本 (防雷群加固版)
# 适用环境: 阿里云 ECS Linux (Ubuntu/Debian/CentOS)
# 目录: /opt/zhiwen/zhiwen-parent
# ==============================================================================

export PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin:$PATH
set -o pipefail

BASE_DIR="/opt/zhiwen/zhiwen-parent"
cd "$BASE_DIR" || { echo "[ERROR] 无法进入项目目录 $BASE_DIR"; exit 1; }

COMPOSE_PROJECT="zhiwen"
RECORDED_PUBLIC_IP="47.121.28.132"
LOCK_FILE="/var/lock/zhiwen-manage.lock"
STATE_FILE="/var/lock/zhiwen-manage.state"
PROGRESS_LOG="/var/lock/zhiwen-manage.progress"
LOCK_HELD=0

# 正序启动清单（基础设施 -> 中枢 -> 业务）
ALL_MANAGED_SERVICES=(
    mysql redis qdrant
    nacos rocketmq-namesrv rocketmq-broker embedding recommend
    portal-ui business-admin-ui
    auth system gateway file customer mq trade education
)

# 逆序停机清单（先优雅停止前端与业务微服务，最后停止 Nacos / Redis / MySQL）
STOP_ORDER_SERVICES=(
    portal-ui business-admin-ui
    education trade mq customer file
    gateway system auth
    recommend embedding rocketmq-broker rocketmq-namesrv nacos
    qdrant redis mysql
)

CORE_NACOS_SERVICES=(
    zhiwen-gateway zhiwen-system zhiwen-auth
    zhiwen-education zhiwen-trade zhiwen-customer
    zhiwen-file zhiwen-mq
)

# 颜色定义（非 TTY 时关闭 ANSI 控制符，避免 Workbench/日志文件乱码）
if [ -t 1 ]; then
    GREEN='\033[0;32m'
    CYAN='\033[0;36m'
    YELLOW='\033[1;33m'
    RED='\033[0;31m'
    NC='\033[0m'
    BOLD='\033[1m'
else
    GREEN=''
    CYAN=''
    YELLOW=''
    RED=''
    NC=''
    BOLD=''
fi

log_info() {
    local ts
    ts="$(date '+%Y-%m-%d %H:%M:%S')"
    echo -e "${CYAN}[INFO] ${ts}${NC} $1"
    if [ "$LOCK_HELD" -eq 1 ]; then
        printf '[INFO] %s %s\n' "$ts" "$1" >> "$PROGRESS_LOG" 2>/dev/null || true
    fi
}

log_success() {
    local ts
    ts="$(date '+%Y-%m-%d %H:%M:%S')"
    echo -e "${GREEN}[SUCCESS] ${ts}${NC} $1"
    if [ "$LOCK_HELD" -eq 1 ]; then
        printf '[SUCCESS] %s %s\n' "$ts" "$1" >> "$PROGRESS_LOG" 2>/dev/null || true
    fi
}

log_warn() {
    local ts
    ts="$(date '+%Y-%m-%d %H:%M:%S')"
    echo -e "${YELLOW}[WARN] ${ts}${NC} $1"
    if [ "$LOCK_HELD" -eq 1 ]; then
        printf '[WARN] %s %s\n' "$ts" "$1" >> "$PROGRESS_LOG" 2>/dev/null || true
    fi
}

log_err() {
    local ts
    ts="$(date '+%Y-%m-%d %H:%M:%S')"
    echo -e "${RED}[ERROR] ${ts}${NC} $1"
    if [ "$LOCK_HELD" -eq 1 ]; then
        printf '[ERROR] %s %s\n' "$ts" "$1" >> "$PROGRESS_LOG" 2>/dev/null || true
    fi
}

get_load1() {
    awk '{print $1}' /proc/loadavg 2>/dev/null || echo "?"
}

# 获取并发互斥锁（仅对 start/stop/restart 加锁，不阻塞 status/health/logs）
release_lock() {
    LOCK_HELD=0
    rm -f "$STATE_FILE" 2>/dev/null || true
    flock -u 9 2>/dev/null || true
    exec 9>&- 2>/dev/null || true
}

# 当开机自启 (boot-start) 或另一路全量启动正在执行时，无缝接入实时进度并等待其完成，避免误报退出码 2
follow_ongoing_start() {
    local holder="$1"
    log_info "检测到后台启动任务正在执行${holder:+ ($holder)}，已自动接入实时进度（无需重复触发，完成后将自动汇总体检）..."
    echo ""

    local shown_lines=0
    local elapsed=0
    local last_hb=0
    local max_wait=900

    while [ $elapsed -lt $max_wait ]; do
        local printed=0
        if [ -f "$PROGRESS_LOG" ]; then
            local total_lines
            total_lines=$(wc -l < "$PROGRESS_LOG" 2>/dev/null || echo 0)
            if [ "$total_lines" -lt "$shown_lines" ]; then
                shown_lines=0
            fi
            if [ "$total_lines" -gt "$shown_lines" ]; then
                sed -n "$((shown_lines + 1)),${total_lines}p" "$PROGRESS_LOG" 2>/dev/null || true
                shown_lines=$total_lines
                printed=1
                last_hb=$elapsed
            fi
        fi

        if flock -n 9; then
            if [ -f "$PROGRESS_LOG" ]; then
                local final_lines
                final_lines=$(wc -l < "$PROGRESS_LOG" 2>/dev/null || echo 0)
                if [ "$final_lines" -gt "$shown_lines" ]; then
                    sed -n "$((shown_lines + 1)),${final_lines}p" "$PROGRESS_LOG" 2>/dev/null || true
                fi
            fi
            flock -u 9 2>/dev/null || true
            exec 9>&- 2>/dev/null || true

            echo ""
            log_success "后台启动任务已完成，正在汇总最终健康体检与访问入口..."
            health_check
            local hc_rc=$?
            status_project
            if [ "$hc_rc" -eq 0 ]; then
                log_success "全套智问学伴微服务集群已全部健康就绪！"
                return 0
            else
                log_err "后台启动已完成但存在未就绪项 (health_rc=${hc_rc})，请查看上方 FAIL 项与容器日志。"
                return 1
            fi
        fi

        if [ "$printed" -eq 0 ] && [ $((elapsed - last_hb)) -ge 20 ]; then
            local ready_now=0
            if is_nacos_up; then
                for core in "${CORE_NACOS_SERVICES[@]}"; do
                    is_nacos_service_healthy "$core" && ready_now=$((ready_now + 1))
                done
                log_info "后台启动进行中 | Nacos=UP | 已就绪 [${ready_now}/${#CORE_NACOS_SERVICES[@]}] | 负载=$(get_load1) | 已等待 ${elapsed}s"
            else
                log_info "后台启动进行中 | 等待基础设施/Nacos就绪 | 负载=$(get_load1) | 已等待 ${elapsed}s"
            fi
            last_hb=$elapsed
        fi

        sleep 2
        elapsed=$((elapsed + 2))
    done

    log_err "等待后台启动任务超时 (${max_wait}s)，请执行 status / health / logs 排查。"
    return 1
}

acquire_lock() {
    local action_desc="$1"
    local allow_follow="${2:-0}"
    mkdir -p /var/lock 2>/dev/null || true
    exec 9>"$LOCK_FILE"
    if ! flock -n 9; then
        local holder=""
        [ -f "$STATE_FILE" ] && holder=$(cat "$STATE_FILE" 2>/dev/null || true)
        local holder_action=""
        holder_action=$(echo "$holder" | sed -n 's/.*action=\([^ ]*\).*/\1/p')
        if [ "$allow_follow" -eq 1 ] && { [ "$holder_action" = "boot-start" ] || [ "$holder_action" = "start-all" ] || [ "$holder_action" = "restart-all" ]; }; then
            follow_ongoing_start "$holder"
            exit $?
        fi
        log_warn "检测到另一个冲突的运维任务正在执行${holder:+ ($holder)}，为保护 2 vCPU 与云盘 IOPS 已阻止并发冲突。"
        log_info "请稍候片刻，或执行 status / health / logs 查看实时进度。"
        exit 2
    fi
    LOCK_HELD=1
    : > "$PROGRESS_LOG" 2>/dev/null || true
    echo "pid=$$ action=${action_desc} started=$(date '+%Y-%m-%d %H:%M:%S')" > "$STATE_FILE"
    trap 'release_lock' EXIT
}

# 获取公网 IP (每日公网 IP 校验与动态获取 Rule 7)
get_public_ip() {
    local ip
    ip=$(curl -s --connect-timeout 2 --max-time 3 http://100.100.100.200/latest/meta-data/eipv4 2>/dev/null | tr -d '\r\n')
    if [ -z "$ip" ]; then
        ip=$(curl -s --connect-timeout 2 --max-time 3 https://api.ipify.org 2>/dev/null | tr -d '\r\n')
    fi
    if [[ ! "$ip" =~ ^[0-9]+\.[0-9]+\.[0-9]+\.[0-9]+$ ]]; then
        ip="$RECORDED_PUBLIC_IP"
    fi
    echo "$ip"
}

# 标准化服务名称 (兼容历史前缀与别名映射)
normalize_service() {
    local name="$1"
    name="${name#zhiwen-}"
    name="${name#share-}"
    case "$name" in
        user|users|student|students|teacher|teachers|device|devices)
            echo "system"
            ;;
        agent|rag|bkt)
            echo "education"
            ;;
        interview|qa)
            echo "customer"
            ;;
        order|orders|pay|payment)
            echo "trade"
            ;;
        media|medias|oss)
            echo "file"
            ;;
        portal|portal-web)
            echo "portal-ui"
            ;;
        admin|business-admin|business)
            echo "business-admin-ui"
            ;;
        ruoyi|ruoyi-web|ruoyi-ui)
            echo "ruoyi-ui"
            ;;
        broker|rocketmq)
            echo "rocketmq-broker"
            ;;
        namesrv)
            echo "rocketmq-namesrv"
            ;;
        *)
            echo "$name"
            ;;
    esac
}

is_known_service() {
    local target="$1"
    for s in "${ALL_MANAGED_SERVICES[@]}" ruoyi-ui gen job monitor; do
        if [ "$s" = "$target" ]; then
            return 0
        fi
    done
    return 1
}

is_core_nacos_container() {
    local target="$1"
    for core in "${CORE_NACOS_SERVICES[@]}"; do
        if [ "$core" = "$target" ]; then
            return 0
        fi
    done
    return 1
}

service_to_container() {
    local svc="$1"
    svc="${svc#zhiwen-}"
    echo "zhiwen-${svc}"
}

container_exists() {
    docker container inspect "$1" >/dev/null 2>&1
}

container_status() {
    docker inspect --format '{{.State.Status}}' "$1" 2>/dev/null || echo "missing"
}

container_health() {
    docker inspect --format '{{if .State.Health}}{{.State.Health.Status}}{{else}}{{.State.Status}}{{end}}' "$1" 2>/dev/null || echo "missing"
}

container_project() {
    docker inspect --format '{{index .Config.Labels "com.docker.compose.project"}}' "$1" 2>/dev/null || echo ""
}

# 检查本机 TCP 端口连通性
is_tcp_open() {
    local port="$1"
    timeout 2 bash -c "</dev/tcp/127.0.0.1/${port}" >/dev/null 2>&1
}

wait_tcp_port() {
    local name="$1"
    local port="$2"
    local max_wait="${3:-30}"
    local elapsed=0
    while [ $elapsed -lt $max_wait ]; do
        if is_tcp_open "$port"; then
            log_success "${name} 端口 ${port} 已就绪 (${elapsed}s)"
            return 0
        fi
        sleep 2
        elapsed=$((elapsed + 2))
    done
    log_warn "${name} 端口 ${port} 在 ${max_wait}s 内未开放"
    return 1
}

wait_http_probe() {
    local name="$1"
    local url="$2"
    local max_wait="${3:-45}"
    local elapsed=0
    local code="000"
    while [ $elapsed -lt $max_wait ]; do
        code=$(curl -k -s -o /dev/null -w "%{http_code}" --connect-timeout 2 --max-time 4 "$url" 2>/dev/null)
        [ -z "$code" ] && code="000"
        if [ "$code" = "200" ]; then
            log_success "${name} HTTP 探针就绪 [200] (${elapsed}s)"
            return 0
        fi
        sleep 3
        elapsed=$((elapsed + 3))
    done
    log_warn "${name} HTTP 探针未在 ${max_wait}s 内返回 200 (最后状态: ${code})"
    return 1
}

# 安全启动单个服务：
# - 已在运行：直接跳过，避免并发重启或跨 Compose 项目冲突
# - 处于 restarting 死循环：先停再起打破异常重试退避
# - 已存在但停止（兼容旧 zhiwen-share 项目容器）：docker start 原地拉起，绝不误删重建
# - 不存在：通过 docker compose -p zhiwen up -d --no-deps 创建
ensure_service_started() {
    local svc="$1"
    local container
    container=$(service_to_container "$svc")
    local st
    st=$(container_status "$container")

    if [ "$st" = "running" ]; then
        return 0
    elif [ "$st" = "restarting" ]; then
        log_warn "容器 ${container} 处于重启循环 (restarting)，先停止后重新拉起..."
        docker stop -t 5 "$container" >/dev/null 2>&1 || true
        docker start "$container" >/dev/null
    elif [ "$st" != "missing" ]; then
        local proj
        proj=$(container_project "$container")
        log_info "启动已有容器 ${container} (原状态: ${st}${proj:+, project: ${proj}})..."
        docker start "$container" >/dev/null
    else
        log_info "创建并启动新容器 ${container} (compose service: ${svc})..."
        docker compose -p "$COMPOSE_PROJECT" up -d --no-deps "$svc"
    fi
}

stop_service_safe() {
    local svc="$1"
    local timeout_sec="${2:-10}"
    local container
    container=$(service_to_container "$svc")
    local st
    st=$(container_status "$container")
    if [ "$st" = "running" ] || [ "$st" = "restarting" ] || [ "$st" = "paused" ]; then
        docker stop -t "$timeout_sec" "$container" >/dev/null 2>&1
        return $?
    fi
    return 1
}

restart_service_safe() {
    local svc="$1"
    local container
    container=$(service_to_container "$svc")
    if container_exists "$container"; then
        docker restart -t 10 "$container" >/dev/null
    else
        docker compose -p "$COMPOSE_PROJECT" up -d --no-deps "$svc"
    fi
}

# 严格等待带 Docker Healthcheck 的容器达到 healthy（无 Healthcheck 则检查 running）
wait_container_healthy() {
    local container_name=$1
    local max_wait=${2:-60}
    local interval=3
    local elapsed=0
    local last_log=-20
    local status="unknown"

    while [ $elapsed -lt $max_wait ]; do
        status=$(container_health "$container_name")
        if [ "$status" = "healthy" ] || [ "$status" = "running" ]; then
            log_success "容器 ${container_name} 已就绪 [${status}] (${elapsed}s)"
            return 0
        fi
        if [ $((elapsed - last_log)) -ge 15 ]; then
            log_info "等待容器 ${container_name}: 当前=${status} | 负载=$(get_load1) | ${elapsed}s/${max_wait}s"
            last_log=$elapsed
        fi
        sleep $interval
        elapsed=$((elapsed + interval))
    done

    log_err "容器 ${container_name} 未在 ${max_wait}s 内就绪 (最终状态: ${status})"
    return 1
}

# 检查 Nacos 是否已真正 UP
is_nacos_up() {
    local body
    body=$(curl -s --connect-timeout 2 --max-time 4 'http://127.0.0.1:8848/nacos/actuator/health' 2>/dev/null || true)
    echo "$body" | grep -q '"status":"UP"'
}

# 直探 Nacos Actuator 健康端点，确保 Nacos 真正处于可接收注册的 UP 状态
wait_nacos_ready() {
    local max_wait=${1:-240}
    local interval=4
    local elapsed=0
    local last_log=-20
    local body=""

    if is_nacos_up; then
        log_success "Nacos 已处于就绪状态 (status=UP，负载=$(get_load1))"
        return 0
    fi

    log_info "等待 Nacos 注册与配置中心就绪 (直探 /nacos/actuator/health，最长 ${max_wait}s)..."
    while [ $elapsed -lt $max_wait ]; do
        body=$(curl -s --connect-timeout 2 --max-time 4 'http://127.0.0.1:8848/nacos/actuator/health' 2>/dev/null || true)
        if echo "$body" | grep -q '"status":"UP"'; then
            log_success "Nacos 已真正就绪 (status=UP，耗时 ${elapsed}s，负载=$(get_load1))"
            return 0
        fi
        if [ $((elapsed - last_log)) -ge 16 ]; then
            local c_health
            c_health=$(container_health "zhiwen-nacos")
            log_info "Nacos 启动中: 容器=${c_health} | HTTP=${body:-无响应} | 负载=$(get_load1) | ${elapsed}s/${max_wait}s"
            last_log=$elapsed
        fi
        sleep $interval
        elapsed=$((elapsed + interval))
    done

    log_err "Nacos 在 ${max_wait}s 内仍未就绪，中止启动以避免并发拉起 JVM 压垮 ECS！最近日志如下："
    docker logs --tail 30 zhiwen-nacos 2>&1 || true
    return 1
}

# 检查单个微服务在 Nacos 中是否有至少 1 个 healthy=true 实例
is_nacos_service_healthy() {
    local service_name="$1"
    local res
    res=$(curl -s --connect-timeout 2 --max-time 4 "http://127.0.0.1:8848/nacos/v1/ns/instance/list?serviceName=${service_name}&healthyOnly=true" 2>/dev/null || true)
    echo "$res" | grep -q '"healthy":true'
}

# 并行等待一组微服务在 Nacos 注册为健康实例（无 \r 刷屏）
wait_nacos_services() {
    local max_wait=$1
    shift
    local targets=("$@")
    local target_count=${#targets[@]}
    local interval=4
    local elapsed=0
    local last_count=-1
    local last_log=-20
    local missing=()

    while [ $elapsed -lt $max_wait ]; do
        missing=()
        for s in "${targets[@]}"; do
            if ! is_nacos_service_healthy "$s"; then
                missing+=("$s")
            fi
        done

        local ready_count=$((target_count - ${#missing[@]}))
        if [ ${#missing[@]} -eq 0 ]; then
            log_success "目标微服务全部注册健康 [${ready_count}/${target_count}] (耗时 ${elapsed}s，负载=$(get_load1))"
            return 0
        fi

        # 仅在进度变化或每 20s 心跳时输出一行，杜绝 Workbench CLI 刷屏
        if [ "$ready_count" -ne "$last_count" ] || [ $((elapsed - last_log)) -ge 20 ]; then
            local nacos_up="UP"
            is_nacos_up || nacos_up="DOWN"
            log_info "注册进度 [${ready_count}/${target_count}] | Nacos=${nacos_up} | 负载=$(get_load1) | 待就绪: [${missing[*]}] (${elapsed}s/${max_wait}s)"
            last_count=$ready_count
            last_log=$elapsed
        fi

        sleep $interval
        elapsed=$((elapsed + interval))
    done

    log_err "以下微服务在 ${max_wait}s 内未完成 Nacos 健康注册: [${missing[*]}]"
    return 1
}

# 防雷群熔断器：暂停所有正在空转争抢 2 vCPU、但尚未在 Nacos 注册健康的 Java 微服务容器
stop_unready_java_services() {
    local reason="$1"
    local to_pause=()
    local s st
    for s in "${CORE_NACOS_SERVICES[@]}"; do
        st=$(container_status "$s")
        if [ "$st" = "running" ] || [ "$st" = "restarting" ]; then
            if ! is_nacos_up || ! is_nacos_service_healthy "$s"; then
                to_pause+=("$s")
            fi
        fi
    done

    if [ ${#to_pause[@]} -gt 0 ]; then
        log_warn "【防雷群熔断】${reason}；先暂停 ${#to_pause[@]} 个未就绪 JVM 以释放 2 vCPU: [${to_pause[*]}]"
        for s in "${to_pause[@]}"; do
            docker stop -t 5 "$s" >/dev/null 2>&1 || true
        done
        sleep 2
        log_info "【防雷群熔断】未就绪 JVM 已全部暂挂，当前系统负载=$(get_load1)"
    fi
}

# 刷新双端前端 Nginx 上游缓存（防网关容器重启换 IP 后 Nginx 仍指向旧 IP 导致 502）
reload_frontend_nginx() {
    local ui
    for ui in zhiwen-portal-ui zhiwen-business-admin-ui; do
        if [ "$(container_status "$ui")" = "running" ]; then
            docker exec "$ui" nginx -s reload >/dev/null 2>&1 || true
        fi
    done
}

# 启动后等待单个服务真正就绪（针对不同类型服务选择真实探针）
wait_single_service_ready() {
    local svc="$1"
    local container
    container=$(service_to_container "$svc")

    case "$svc" in
        nacos)
            # 修复 P0-3：直接等待 Nacos HTTP 240s，避免被 60s Docker healthcheck 提前误杀
            wait_nacos_ready 240 || return 1
            ;;
        mysql)
            wait_container_healthy "$container" 90 || return 1
            ;;
        redis)
            wait_container_healthy "$container" 45 || return 1
            ;;
        qdrant)
            wait_http_probe "Qdrant" "http://127.0.0.1:16333/collections" 30 || return 1
            ;;
        embedding)
            wait_http_probe "Embedding" "http://127.0.0.1:18000/health" 60 || return 1
            ;;
        recommend)
            wait_http_probe "Recommend" "http://127.0.0.1:15000/api/recommend/health" 45 || return 1
            ;;
        rocketmq-namesrv)
            wait_tcp_port "RocketMQ NameSrv" 9876 30 || return 1
            ;;
        rocketmq-broker)
            wait_tcp_port "RocketMQ Broker" 10911 45 || return 1
            ;;
        portal-ui)
            wait_http_probe "Portal UI" "http://127.0.0.1:18081/" 20 || return 1
            ;;
        business-admin-ui)
            wait_http_probe "Business Admin UI" "http://127.0.0.1:18082/" 20 || return 1
            ;;
        *)
            wait_container_healthy "$container" 30 || return 1
            if is_core_nacos_container "$container"; then
                wait_nacos_ready 60 || return 1
                wait_nacos_services 180 "$container" || return 1
            fi
            ;;
    esac
    return 0
}

# 启动一个 Java 微服务批次（每批最多 2 个 JVM，等待全部在 Nacos 注册健康后再进入下一批）
start_java_batch() {
    local batch_label="$1"
    local max_wait="$2"
    shift 2
    local svcs=("$@")
    local containers=()
    local s c

    log_info "${batch_label}: [${svcs[*]}] (当前负载=$(get_load1))..."
    for s in "${svcs[@]}"; do
        ensure_service_started "$s" || return 1
        c=$(service_to_container "$s")
        containers+=("$c")
    done
    wait_nacos_services "$max_wait" "${containers[@]}"
}

# 内部函数：执行全套集群防雷群阶梯启动（调用方须已持有锁）
start_all_locked() {
    echo -e "\n${BOLD}==============================================================================${NC}"
    echo -e "${GREEN}${BOLD}         智问学伴 (Zhiwen) 全套微服务集群防雷群阶梯式启动中...               ${NC}"
    echo -e "${BOLD}==============================================================================${NC}\n"

    # 快速通道：若 Nacos 已 UP 且 8/8 核心微服务均已健康注册，仅补齐外围容器并体检，0 中断秒级完成
    if is_nacos_up; then
        local ready_now=0
        for core in "${CORE_NACOS_SERVICES[@]}"; do
            if is_nacos_service_healthy "$core"; then
                ready_now=$((ready_now + 1))
            fi
        done
        if [ "$ready_now" -eq "${#CORE_NACOS_SERVICES[@]}" ]; then
            log_success "检测到 Nacos 与全部 [${ready_now}/${#CORE_NACOS_SERVICES[@]}] 核心微服务已在线健康，执行外围补齐与体检..."
            for svc in mysql redis qdrant rocketmq-namesrv rocketmq-broker embedding recommend portal-ui business-admin-ui; do
                ensure_service_started "$svc"
            done
            if systemctl list-unit-files cloudflared.service >/dev/null 2>&1 && ! systemctl is-active --quiet cloudflared; then
                systemctl start cloudflared 2>/dev/null || true
            fi
            health_check
            local hc_rc=$?
            status_project
            return $hc_rc
        fi
    fi

    # [防雷群硬门禁 1] 提前至 Tier 1 之前：Nacos 未就绪时立刻暂停所有随宿主机重启并发拉起的未就绪 JVM，避免前 30s 拖垮 MySQL 与 Nacos
    if ! is_nacos_up; then
        stop_unready_java_services "Nacos 尚未就绪"
    fi

    # [Tier 1/6] 数据基础设施
    log_info "[Tier 1/6] 启动基础数据中间件 (MySQL, Redis, Qdrant)..."
    docker network inspect zhiwen-net >/dev/null 2>&1 || docker network create zhiwen-net
    for svc in mysql redis qdrant; do
        ensure_service_started "$svc" || return 1
    done
    wait_container_healthy "zhiwen-mysql" 90 || return 1
    wait_container_healthy "zhiwen-redis" 45 || return 1
    wait_http_probe "Qdrant" "http://127.0.0.1:16333/collections" 30 || log_warn "Qdrant 仍在初始化，继续后续启动"

    # [Tier 2/6] 独占启动 Nacos 注册配置中心（不被 RocketMQ Broker 与业务 JVM 抢占 CPU）
    log_info "[Tier 2/6] 启动 Nacos 注册与配置中心 (独占冷启门禁)..."
    ensure_service_started "nacos" || return 1
    wait_nacos_ready 240 || return 1

    # [Tier 3/6] 顺序启动消息队列、AI 引擎与轻量前端 Nginx
    log_info "[Tier 3/6] 启动消息队列、AI 推理引擎与双端前端 (RocketMQ, Embedding, Recommend, UI)..."
    ensure_service_started "rocketmq-namesrv" || return 1
    wait_tcp_port "RocketMQ NameSrv" 9876 30 || log_warn "RocketMQ NameSrv 仍在启动"
    for svc in rocketmq-broker embedding recommend portal-ui business-admin-ui; do
        ensure_service_started "$svc" || return 1
    done
    wait_tcp_port "RocketMQ Broker" 10911 45 || log_warn "RocketMQ Broker 仍在初始化"
    wait_http_probe "Embedding" "http://127.0.0.1:18000/health" 45 || log_warn "Embedding 仍在初始化"
    wait_http_probe "Recommend" "http://127.0.0.1:15000/api/recommend/health" 30 || log_warn "Recommend 仍在初始化"

    # [防雷群硬门禁 2] 若此时仍有 >=3 个未就绪 Java 微服务在并发抢占 2 vCPU（例如接管残余雷群），主动暂挂后改按 2-JVM 严格分批拉起
    local unready_running=0
    for core in "${CORE_NACOS_SERVICES[@]}"; do
        local st
        st=$(container_status "$core")
        if { [ "$st" = "running" ] || [ "$st" = "restarting" ]; } && ! is_nacos_service_healthy "$core"; then
            unready_running=$((unready_running + 1))
        fi
    done
    if [ "$unready_running" -ge 3 ]; then
        stop_unready_java_services "检测到 ${unready_running} 个未就绪微服务并发争抢 2 vCPU"
    fi

    # [Tier 4-6] 严格 2-JVM 并发上限分批拉起 8 个核心微服务（每批均等待在 Nacos 注册健康后再放行下一批）
    local failed_batches=0
    start_java_batch "[Tier 4/6 - 第1批] 启动认证与系统核心" 180 auth system || failed_batches=$((failed_batches + 1))
    start_java_batch "[Tier 4/6 - 第2批] 启动统一网关与文件服务" 180 gateway file || failed_batches=$((failed_batches + 1))
    reload_frontend_nginx
    start_java_batch "[Tier 5/6 - 第3批] 启动 AI 客服与消息中枢" 180 customer mq || failed_batches=$((failed_batches + 1))
    start_java_batch "[Tier 6/6 - 第4批] 启动交易中心与教育智能体" 210 trade education || failed_batches=$((failed_batches + 1))

    # 确保 Cloudflare 域名隧道守护进程运行（若本机存在该服务）
    if systemctl list-unit-files cloudflared.service >/dev/null 2>&1; then
        if ! systemctl is-active --quiet cloudflared; then
            log_info "正在确保 Cloudflare 域名隧道守护进程运行..."
            systemctl start cloudflared 2>/dev/null || true
        fi
    fi

    health_check
    local hc_rc=$?
    status_project

    if [ "$failed_batches" -gt 0 ] || [ "$hc_rc" -ne 0 ]; then
        log_err "集群启动存在未就绪项 (failed_batches=${failed_batches}, health_rc=${hc_rc})，请查看上方 FAIL 项与容器日志。"
        return 1
    fi
    log_success "全套智问学伴微服务集群已全部健康就绪！"
    return 0
}

# 内部函数：按严格逆序停止全套容器（调用方须已持有锁）
stop_all_locked() {
    echo -e "\n${YELLOW}${BOLD}正在按逆序安全停止智问学伴微服务集群 (严格保留 MySQL/Redis/Nacos 数据持久卷)...${NC}"
    local stopped=0
    for svc in "${STOP_ORDER_SERVICES[@]}"; do
        if stop_service_safe "$svc" 10; then
            log_info "已停止 $(service_to_container "$svc")"
            stopped=$((stopped + 1))
        fi
    done
    log_success "已按安全逆序停止 ${stopped} 个运行中的智问学伴容器。"
}

# 启动全套项目服务或单个微服务
start_project() {
    local target_svc="$1"
    local boot_mode=0
    if [ "$target_svc" = "--boot" ]; then
        boot_mode=1
        target_svc=""
    fi

    if [ -n "$target_svc" ]; then
        local svc
        svc=$(normalize_service "$target_svc")
        if ! is_known_service "$svc"; then
            log_err "未知服务名: '${target_svc}' (解析为 '${svc}')"
            echo "可用服务: ${ALL_MANAGED_SERVICES[*]}"
            exit 1
        fi
        acquire_lock "start:${svc}"
        local container
        container=$(service_to_container "$svc")
        log_info "正在启动单个服务: ${svc} (容器: ${container})..."
        ensure_service_started "$svc" || exit 1
        wait_single_service_ready "$svc" || exit 1
        [ "$svc" = "gateway" ] && reload_frontend_nginx
        log_success "单个服务 ${svc} 启动并就绪完成。"
        return
    fi

    if [ $boot_mode -eq 1 ]; then
        acquire_lock "boot-start" 0
    else
        # 交互式 start 遇到开机自启或另一路全量启动时自动接入实时进度，避免误报退出码 2
        acquire_lock "start-all" 1
    fi
    start_all_locked || exit 1
}

# 停止全套或单个服务容器（严格逆序优雅停机，保留全部持久化数据卷）
stop_project() {
    local target_svc="$1"
    if [ -n "$target_svc" ]; then
        local svc
        svc=$(normalize_service "$target_svc")
        if ! is_known_service "$svc"; then
            log_err "未知服务名: '${target_svc}' (解析为 '${svc}')"
            echo "可用服务: ${ALL_MANAGED_SERVICES[*]}"
            exit 1
        fi
        acquire_lock "stop:${svc}"
        local container
        container=$(service_to_container "$svc")
        log_info "正在停止单个服务: ${svc} (容器: ${container})..."
        if stop_service_safe "$svc" 10; then
            log_success "容器 ${container} 已停止。"
        else
            log_warn "容器 ${container} 当前未运行。"
        fi
        return
    fi

    acquire_lock "stop-all"
    stop_all_locked
}

# 重启全套或单个服务
restart_project() {
    local target_svc="$1"
    if [ -n "$target_svc" ]; then
        local svc
        svc=$(normalize_service "$target_svc")
        if ! is_known_service "$svc"; then
            log_err "未知服务名: '${target_svc}' (解析为 '${svc}')"
            echo "可用服务: ${ALL_MANAGED_SERVICES[*]}"
            exit 1
        fi
        acquire_lock "restart:${svc}"
        local container
        container=$(service_to_container "$svc")
        log_info "正在重启单个服务: ${svc} (容器: ${container})..."
        restart_service_safe "$svc" || exit 1
        wait_single_service_ready "$svc" || exit 1
        [ "$svc" = "gateway" ] && reload_frontend_nginx
        log_success "服务 ${svc} 重启并就绪成功。"
        return
    fi

    acquire_lock "restart-all"
    log_info "正在执行全套集群逆序停止 + 防雷群阶梯平滑重启流程..."
    stop_all_locked
    sleep 3
    start_all_locked || exit 1
}

# 自动化端到端健康体检（校验 HTTP 状态码 + 业务响应体 + 基础设施 + Nacos 实例，异常返回非零退出码）
health_check() {
    local fail_count=0

    echo -e "\n${BOLD}==============================================================================${NC}"
    echo -e "${GREEN}${BOLD}                    智问学伴 (Zhiwen) 端到端健康体检                          ${NC}"
    echo -e "${BOLD}==============================================================================${NC}"

    check_http() {
        local name="$1"
        local url="$2"
        local expected="${3:-200}"
        local must_match="${4:-}"
        local must_not_match="${5:-}"
        local tmp_body
        tmp_body=$(mktemp)
        local code
        code=$(curl -k -s -o "$tmp_body" -w "%{http_code}" --connect-timeout 4 --max-time 12 "$url" 2>/dev/null)
        [ -z "$code" ] && code="000"
        local body
        body=$(cat "$tmp_body" 2>/dev/null || true)
        rm -f "$tmp_body"

        if [ "$code" != "$expected" ]; then
            if [ "$code" = "000" ]; then
                printf "  %-34s %-44s [ ${RED}FAIL (DOWN)${NC} ]\n" "$name" "$url"
            else
                printf "  %-34s %-44s [ ${RED}FAIL (%s)${NC} ]\n" "$name" "$url" "$code"
            fi
            fail_count=$((fail_count + 1))
            return 1
        fi

        if [ -n "$must_match" ] && ! echo "$body" | grep -Eq "$must_match"; then
            printf "  %-34s %-44s [ ${RED}FAIL (BODY)${NC} ]\n" "$name" "$url"
            fail_count=$((fail_count + 1))
            return 1
        fi

        if [ -n "$must_not_match" ] && echo "$body" | grep -Eq "$must_not_match"; then
            printf "  %-34s %-44s [ ${RED}FAIL (BIZ-ERR)${NC} ]\n" "$name" "$url"
            fail_count=$((fail_count + 1))
            return 1
        fi

        printf "  %-34s %-44s [ ${GREEN}PASS (%s)${NC} ]\n" "$name" "$url" "$code"
        return 0
    }

    check_infra_health() {
        local name="$1"
        local container="$2"
        local st
        st=$(container_health "$container")
        if [ "$st" = "healthy" ]; then
            printf "  %-34s %-44s [ ${GREEN}PASS (healthy)${NC} ]\n" "$name" "container:${container}"
        else
            printf "  %-34s %-44s [ ${RED}FAIL (%s)${NC} ]\n" "$name" "container:${container}" "$st"
            fail_count=$((fail_count + 1))
        fi
    }

    check_tcp() {
        local name="$1"
        local port="$2"
        if is_tcp_open "$port"; then
            printf "  %-34s %-44s [ ${GREEN}PASS (OPEN)${NC} ]\n" "$name" "tcp://127.0.0.1:${port}"
        else
            printf "  %-34s %-44s [ ${RED}FAIL (CLOSED)${NC} ]\n" "$name" "tcp://127.0.0.1:${port}"
            fail_count=$((fail_count + 1))
        fi
    }

    echo -e "${BOLD}【核心入口与前端 UI】${NC}"
    check_http "网关统一入口 (Gateway)" "http://127.0.0.1:8080/actuator/health" "200" '"status":"UP"'
    check_http "学生端门户 (Portal HTTP)" "http://127.0.0.1:18081/" "200"
    check_http "学生端门户 (Portal HTTPS)" "https://127.0.0.1:18443/" "200"
    check_http "运营管理端 (Business UI)" "http://127.0.0.1:18082/" "200"
    if systemctl list-unit-files cloudflared.service >/dev/null 2>&1; then
        if systemctl is-active --quiet cloudflared; then
            printf "  %-34s %-44s [ ${GREEN}ACTIVE${NC} ]\n" "域名隧道 (Cloudflare Tunnel)" "systemd:cloudflared"
        else
            printf "  %-34s %-44s [ ${RED}INACTIVE${NC} ]\n" "域名隧道 (Cloudflare Tunnel)" "systemd:cloudflared"
            fail_count=$((fail_count + 1))
        fi
    fi

    echo -e "\n${BOLD}【基础数据、消息队列与 AI 引擎】${NC}"
    check_infra_health "关系数据库 (MySQL 8)" "zhiwen-mysql"
    check_infra_health "内存缓存 (Redis 7)" "zhiwen-redis"
    check_http "配置注册中心 (Nacos Health)" "http://127.0.0.1:8848/nacos/actuator/health" "200" '"status":"UP"'
    check_tcp "消息路由中心 (RocketMQ NameSrv)" 9876
    check_tcp "消息存储转发 (RocketMQ Broker)" 10911
    check_http "Qdrant 向量库 (Qdrant)" "http://127.0.0.1:16333/collections" "200"
    check_http "AI 向量与 OCR (Embedding)" "http://127.0.0.1:18000/health" "200"
    check_http "AI 推荐算法 (Recommend)" "http://127.0.0.1:15000/api/recommend/health" "200"

    echo -e "\n${BOLD}【Java 核心微服务直连探针 (7 个后端 + Gateway)】${NC}"
    check_http "认证授权中心 (Auth)" "http://127.0.0.1:19200/actuator/health" "200" '"status":"UP"'
    check_http "系统与用户中枢 (System)" "http://127.0.0.1:19201/actuator/health" "200" '"status":"UP"'
    check_http "核心教育与智能体 (Education)" "http://127.0.0.1:19210/actuator/health" "200" '"status":"UP"'
    check_http "AI 客服与面试 (Customer)" "http://127.0.0.1:19206/actuator/health" "200" '"status":"UP"'
    check_http "交易结算中心 (Trade)" "http://127.0.0.1:19211/actuator/health" "200" '"status":"UP"'
    check_http "文件对象存储 (File)" "http://127.0.0.1:19300/actuator/health" "200" '"status":"UP"'
    check_http "消息调度中枢 (MQ Hub)" "http://127.0.0.1:19215/actuator/health" "200" '"status":"UP"'

    echo -e "\n${BOLD}【Nacos 健康实例汇总 & 网关业务路由】${NC}"
    local healthy_list=()
    local missing_list=()
    for s in "${CORE_NACOS_SERVICES[@]}"; do
        if is_nacos_service_healthy "$s"; then
            healthy_list+=("$s")
        else
            missing_list+=("$s")
        fi
    done
    if [ ${#missing_list[@]} -gt 0 ]; then
        echo -e "  Nacos 健康注册: ${RED}[${#healthy_list[@]}/${#CORE_NACOS_SERVICES[@]}] | 未就绪: ${missing_list[*]}${NC}"
        fail_count=$((fail_count + ${#missing_list[@]}))
    else
        echo -e "  Nacos 健康注册: ${GREEN}[${#healthy_list[@]}/${#CORE_NACOS_SERVICES[@]}] 全部健康${NC}"
    fi
    check_http "网关路由 -> 教育智能体" "http://127.0.0.1:8080/cs/courses/recommendations/evals/metrics" "200" "" '"code"[[:space:]]*:[[:space:]]*(500|401|403|404)'
    check_http "网关路由 -> 公开问答 FAQ" "http://127.0.0.1:8080/customer/faq/public" "200" '"code"[[:space:]]*:[[:space:]]*200'
    check_http "门户 Nginx -> 网关端到端" "http://127.0.0.1:18081/customer/faq/public" "200" '"code"[[:space:]]*:[[:space:]]*200'
    check_http "管理 Nginx -> 网关端到端" "http://127.0.0.1:18082/customer/faq/public" "200" '"code"[[:space:]]*:[[:space:]]*200'

    if [ "$fail_count" -eq 0 ]; then
        echo -e "  体检结论: ${GREEN}${BOLD}ALL PASS (0 项异常)${NC}"
        echo -e "==============================================================================\n"
        return 0
    else
        echo -e "  体检结论: ${RED}${BOLD}FAIL (发现 ${fail_count} 项异常)${NC}"
        echo -e "==============================================================================\n"
        return 1
    fi
}

# 状态巡检与地址汇总
status_project() {
    local pub_ip
    pub_ip=$(get_public_ip)

    echo -e "\n${BOLD}==============================================================================${NC}"
    echo -e "${GREEN}${BOLD}                    智问学伴 (Zhiwen) 运行状态概览                            ${NC}"
    echo -e "${BOLD}==============================================================================${NC}"
    echo -e "服务器公网 IP  : ${CYAN}${pub_ip}${NC}"
    if [ "$pub_ip" != "$RECORDED_PUBLIC_IP" ]; then
        log_warn "检测到 ECS 动态公网 IP 已变更 (原记录: ${RECORDED_PUBLIC_IP} -> 当前: ${pub_ip})，请按 Rule 7 同步更新项目配置！"
    fi
    echo -e "系统当前负载   : $(cat /proc/loadavg 2>/dev/null | awk '{print $1", "$2", "$3}')"
    echo -e "内存使用统计   : $(free -h | awk '/Mem:/ {print "已用: " $3 " / 总共: " $2 " (可用: " $7 ")"}')"
    echo ""

    echo -e "${BOLD}【Docker 容器运行列表】${NC}"
    docker ps -a --filter "name=zhiwen-" --format "table {{.Names}}\t{{.Status}}\t{{.Label \"com.docker.compose.project\"}}\t{{.Ports}}" | awk 'NR==1{print; next} {print | "LC_ALL=C sort"}'
    echo ""

    echo -e "${BOLD}【Nacos 微服务注册列表】${NC}"
    local nacos_res
    nacos_res=$(curl -s --connect-timeout 2 --max-time 4 'http://127.0.0.1:8848/nacos/v1/ns/service/list?pageNo=1&pageSize=50' 2>/dev/null || true)
    if [ -n "$nacos_res" ]; then
        echo -e "  注册清单: ${CYAN}${nacos_res}${NC}"
    else
        echo -e "  ${RED}[WARN] 无法连接 Nacos 8848 端口${NC}"
    fi
    echo ""

    echo -e "${BOLD}【公网访问入口 (HTTPS 域名推荐 / 公网 IP 备用)】${NC}"
    echo -e "  学生端主站 (推荐) : ${GREEN}${BOLD}https://zhiwenedu.online${NC}"
    echo -e "  业务管理端 (推荐) : ${GREEN}${BOLD}https://admin.zhiwenedu.online${NC}"
    echo -e "  Cloudflare 隧道   : ${CYAN}$(systemctl is-active cloudflared 2>/dev/null || echo "inactive")${NC}"
    echo -e "  学生端 (HTTP)     : ${YELLOW}http://${pub_ip}:18081${NC}"
    echo -e "  学生端 (HTTPS/H2) : ${YELLOW}https://${pub_ip}:18443${NC}"
    echo -e "  业务管理端 (HTTP) : ${YELLOW}http://${pub_ip}:18082${NC}"
    echo ""
    echo -e "${BOLD}【ECS 仅内网监听端口 (安全隔离 127.0.0.1，需 SSH 端口转发访问)】${NC}"
    echo -e "  API 网关统一入口  : http://127.0.0.1:8080"
    echo -e "  Nacos 控制台      : http://127.0.0.1:8848/nacos"
    echo -e "  推荐算法引擎      : http://127.0.0.1:15000/api/recommend/health"
    echo -e "  向量与 OCR 引擎   : http://127.0.0.1:18000/health"
    echo -e "  Qdrant 向量库     : http://127.0.0.1:16333/collections"
    echo -e "==============================================================================\n"
}

logs_service() {
    local raw_svc="$1"
    local lines="${2:-100}"
    if [ -z "$raw_svc" ]; then
        echo "请指定要查看日志的服务或容器名称，如: $0 logs gateway [行数]"
        echo "可选容器: $(docker ps -a --filter 'name=zhiwen-' --format '{{.Names}}' | LC_ALL=C sort | tr '\n' ' ')"
        exit 1
    fi
    if [[ ! "$lines" =~ ^[0-9]+$ ]]; then
        lines=100
    fi
    local svc
    svc=$(normalize_service "$raw_svc")
    local container
    container=$(service_to_container "$svc")
    if ! container_exists "$container"; then
        log_err "容器 ${container} 不存在。"
        echo "可选容器: $(docker ps -a --filter 'name=zhiwen-' --format '{{.Names}}' | LC_ALL=C sort | tr '\n' ' ')"
        exit 1
    fi
    docker logs --tail "$lines" "$container"
}

case "${1:-}" in
    start)
        start_project "${2:-}"
        ;;
    stop)
        stop_project "${2:-}"
        ;;
    restart)
        restart_project "${2:-}"
        ;;
    status)
        status_project
        ;;
    health|check)
        health_check
        ;;
    logs)
        logs_service "${2:-}" "${3:-100}"
        ;;
    *)
        echo -e "${BOLD}用法:${NC} $0 {start|stop|restart|status|health|logs [service_name] [lines]}"
        echo -e "  ${GREEN}start [svc]${NC}        : 防雷群阶梯式启动全套集群，或单独启动指定微服务"
        echo -e "  ${YELLOW}stop [svc]${NC}         : 逆序安全停止全套容器（保留全部数据卷），或停止指定微服务"
        echo -e "  ${CYAN}restart [svc]${NC}      : 重启全套服务，或单独重启并等待指定微服务就绪"
        echo -e "  ${GREEN}status${NC}             : 查看当前运行状态、系统负载及访问地址"
        echo -e "  ${GREEN}health${NC}             : 执行端到端各微服务、基础设施及路由健康体检"
        echo -e "  ${CYAN}logs <svc> [lines]${NC} : 查看指定容器最近 N 行日志 (默认 100 行)"
        exit 1
        ;;
esac
