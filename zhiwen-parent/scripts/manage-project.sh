#!/bin/bash
# ==============================================================================
# 智问学伴 (Zhiwen) 全栈项目运维与一键启停脚本 (加固版)
# 适用环境: 阿里云 ECS Linux (Ubuntu/Debian/CentOS)
# 目录: /opt/zhiwen/zhiwen-parent
# ==============================================================================

export PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin:$PATH
set -o pipefail

BASE_DIR="/opt/zhiwen/zhiwen-parent"
cd "$BASE_DIR" || { echo "[ERROR] 无法进入项目目录 $BASE_DIR"; exit 1; }

COMPOSE_PROJECT="zhiwen"
ALL_MANAGED_SERVICES=(
    mysql redis qdrant
    nacos rocketmq-namesrv rocketmq-broker embedding recommend
    auth system gateway
    portal-ui business-admin-ui
    file customer mq trade education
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
    echo -e "${CYAN}[INFO] $(date '+%Y-%m-%d %H:%M:%S')${NC} $1"
}

log_success() {
    echo -e "${GREEN}[SUCCESS] $(date '+%Y-%m-%d %H:%M:%S')${NC} $1"
}

log_warn() {
    echo -e "${YELLOW}[WARN] $(date '+%Y-%m-%d %H:%M:%S')${NC} $1"
}

log_err() {
    echo -e "${RED}[ERROR] $(date '+%Y-%m-%d %H:%M:%S')${NC} $1"
}

get_load1() {
    awk '{print $1}' /proc/loadavg 2>/dev/null || echo "?"
}

# 获取公网 IP (每日公网 IP 校验与动态获取 Rule 7)
get_public_ip() {
    local ip
    ip=$(curl -s --connect-timeout 2 --max-time 3 http://100.100.100.200/latest/meta-data/eipv4 2>/dev/null | tr -d '\r\n')
    if [ -z "$ip" ]; then
        ip=$(curl -s --connect-timeout 2 --max-time 3 https://api.ipify.org 2>/dev/null | tr -d '\r\n')
    fi
    if [[ ! "$ip" =~ ^[0-9]+\.[0-9]+\.[0-9]+\.[0-9]+$ ]]; then
        ip="47.121.28.132"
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

# 安全启动单个服务：
# - 已在运行：直接跳过，避免并发重启或跨 Compose 项目冲突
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
    local container
    container=$(service_to_container "$svc")
    local st
    st=$(container_status "$container")
    if [ "$st" = "running" ] || [ "$st" = "restarting" ] || [ "$st" = "paused" ]; then
        docker stop "$container" >/dev/null 2>&1
        return $?
    fi
    return 1
}

restart_service_safe() {
    local svc="$1"
    local container
    container=$(service_to_container "$svc")
    if container_exists "$container"; then
        docker restart "$container" >/dev/null
    else
        docker compose -p "$COMPOSE_PROJECT" up -d --no-deps "$svc"
    fi
}

# 严格等待容器就绪（对带 Healthcheck 的容器，仅 healthy 视为通过，running/starting 继续等待）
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

# 直探 Nacos Actuator 健康端点，确保 Nacos 真正处于可接收注册的 UP 状态
wait_nacos_ready() {
    local max_wait=${1:-240}
    local interval=4
    local elapsed=0
    local last_log=-20
    local body=""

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
            log_success "目标微服务全部注册健康 [${ready_count}/${target_count}] (耗时 ${elapsed}s)"
            return 0
        fi

        # 仅在进度变化或每 20s 心跳时输出一行，杜绝 Workbench CLI 刷屏
        if [ "$ready_count" -ne "$last_count" ] || [ $((elapsed - last_log)) -ge 20 ]; then
            local nacos_up="UP"
            curl -s --connect-timeout 1 --max-time 2 'http://127.0.0.1:8848/nacos/actuator/health' 2>/dev/null | grep -q '"status":"UP"' || nacos_up="DOWN"
            log_info "注册进度 [${ready_count}/${target_count}] | Nacos=${nacos_up} | 负载=$(get_load1) | 待就绪: [${missing[*]}] (${elapsed}s/${max_wait}s)"
            last_count=$ready_count
            last_log=$elapsed
        fi

        sleep $interval
        elapsed=$((elapsed + interval))
    done

    log_warn "以下微服务在 ${max_wait}s 内尚未完全注册健康: [${missing[*]}]"
    return 1
}

# 启动全套项目服务或单个微服务
start_project() {
    local target_svc="$1"
    if [ -n "$target_svc" ]; then
        local svc
        svc=$(normalize_service "$target_svc")
        local container
        container=$(service_to_container "$svc")
        log_info "正在启动单个服务: ${svc} (容器: ${container})..."
        ensure_service_started "$svc" || exit 1
        wait_container_healthy "$container" 60 || exit 1
        if [ "$svc" = "nacos" ]; then
            wait_nacos_ready 240 || exit 1
        else
            for core in "${CORE_NACOS_SERVICES[@]}"; do
                if [ "$container" = "$core" ]; then
                    wait_nacos_services 120 "$container" || true
                    break
                fi
            done
        fi
        log_success "单个服务 ${svc} 启动完成。"
        return
    fi

    echo -e "\n${BOLD}==============================================================================${NC}"
    echo -e "${GREEN}${BOLD}         智问学伴 (Zhiwen) 全套微服务集群平滑阶梯式启动中...                 ${NC}"
    echo -e "${BOLD}==============================================================================${NC}\n"

    # 若检测到全部核心容器已在运行（例如 ECS 重启后 Docker 自动拉起），跳过重复 compose up，改为严格等待就绪
    local running_java=0
    for s in "${CORE_NACOS_SERVICES[@]}"; do
        if [ "$(container_status "$s")" = "running" ]; then
            running_java=$((running_java + 1))
        fi
    done

    if [ "$running_java" -eq "${#CORE_NACOS_SERVICES[@]}" ] && [ "$(container_status "zhiwen-nacos")" = "running" ]; then
        log_info "检测到全部 ${running_java} 个核心微服务与 Nacos 已在运行中（可能为 ECS 开机自启），进入就绪监测模式（负载=$(get_load1)）..."
        for svc in mysql redis qdrant nacos rocketmq-namesrv rocketmq-broker embedding recommend portal-ui business-admin-ui; do
            ensure_service_started "$svc"
        done
        wait_container_healthy "zhiwen-mysql" 90 || exit 1
        wait_container_healthy "zhiwen-redis" 45 || exit 1
        wait_nacos_ready 240 || exit 1
        log_info "等待全部 ${#CORE_NACOS_SERVICES[@]} 个核心微服务在 Nacos 注册为健康实例..."
        wait_nacos_services 300 "${CORE_NACOS_SERVICES[@]}" || true
    else
        # Tier 1: 基础设施 (MySQL, Redis, Qdrant)
        log_info "[Tier 1/5] 启动基础数据中间件 (MySQL, Redis, Qdrant)..."
        docker network inspect zhiwen-net >/dev/null 2>&1 || docker network create zhiwen-net
        for svc in mysql redis qdrant; do
            ensure_service_started "$svc"
        done
        wait_container_healthy "zhiwen-mysql" 90 || exit 1
        wait_container_healthy "zhiwen-redis" 45 || exit 1
        wait_container_healthy "zhiwen-qdrant" 30 || log_warn "Qdrant 尚未就绪，继续后续启动"

        # Tier 2: 注册中心、消息队列与 AI 推理引擎
        log_info "[Tier 2/5] 启动注册中心、消息中枢与 AI 引擎 (Nacos, RocketMQ, Embedding, Recommend)..."
        for svc in nacos rocketmq-namesrv rocketmq-broker embedding recommend; do
            ensure_service_started "$svc"
        done
        # 硬门禁：Nacos 未真正返回 status=UP 前，严禁启动后续 8 个 JVM
        wait_nacos_ready 240 || exit 1
        wait_container_healthy "zhiwen-embedding" 45 || log_warn "Embedding 仍在初始化"
        wait_container_healthy "zhiwen-recommend" 30 || log_warn "Recommend 仍在初始化"

        # Tier 3: 认证鉴权与系统权限核心 (Auth, System)
        log_info "[Tier 3/5] 启动认证鉴权与系统核心 (Auth, System)..."
        for svc in auth system; do
            ensure_service_started "$svc"
        done
        wait_nacos_services 150 "zhiwen-auth" "zhiwen-system" || log_warn "Auth/System 仍在加载中，继续启动网关"

        # Tier 4: API 网关与核心 Web 前端
        log_info "[Tier 4/5] 启动统一 API 网关与双端前端 (Gateway, Portal UI, Business Admin UI)..."
        for svc in gateway portal-ui business-admin-ui; do
            ensure_service_started "$svc"
        done
        wait_nacos_services 120 "zhiwen-gateway" || log_warn "Gateway 仍在加载中，继续启动业务服务"

        # Tier 5: 业务微服务错峰分批启动 (规避 2 vCPU 类加载争抢)
        log_info "[Tier 5/5] 分批启动业务微服务 (第 1 批: File, Customer, MQ)..."
        for svc in file customer mq; do
            ensure_service_started "$svc"
        done
        sleep 10
        log_info "[Tier 5/5] 分批启动业务微服务 (第 2 批: Trade, Education)..."
        for svc in trade education; do
            ensure_service_started "$svc"
        done

        log_info "等待全部 ${#CORE_NACOS_SERVICES[@]} 个核心微服务在 Nacos 注册为健康实例..."
        wait_nacos_services 300 "${CORE_NACOS_SERVICES[@]}" || {
            log_warn "部分微服务仍在后台装配。2 vCPU 冷启动较慢，可稍后执行: ./start-project.ps1 -Health"
        }
    fi

    # 确保 Cloudflare 域名隧道守护进程运行（若本机存在该服务）
    if systemctl list-unit-files cloudflared.service >/dev/null 2>&1; then
        if ! systemctl is-active --quiet cloudflared; then
            log_info "正在确保 Cloudflare 域名隧道守护进程运行..."
            systemctl start cloudflared 2>/dev/null || true
        fi
    fi

    health_check
    status_project
}

# 停止全套或单个服务容器（兼容 zhiwen-share 与 zhiwen 两个历史 compose 项目名）
stop_project() {
    local target_svc="$1"
    if [ -n "$target_svc" ]; then
        local svc
        svc=$(normalize_service "$target_svc")
        local container
        container=$(service_to_container "$svc")
        log_info "正在停止单个服务: ${svc} (容器: ${container})..."
        if stop_service_safe "$svc"; then
            log_success "容器 ${container} 已停止。"
        else
            log_warn "容器 ${container} 当前未运行。"
        fi
        return
    fi

    echo -e "\n${YELLOW}${BOLD}正在安全停止智问学伴微服务集群 (严格保留 MySQL/Redis/Nacos 数据持久卷)...${NC}"
    local stopped=0
    for svc in "${ALL_MANAGED_SERVICES[@]}"; do
        if stop_service_safe "$svc"; then
            stopped=$((stopped + 1))
        fi
    done
    log_success "已安全停止 ${stopped} 个运行中的智问学伴容器。"
}

# 重启全套或单个服务
restart_project() {
    local target_svc="$1"
    if [ -n "$target_svc" ]; then
        local svc
        svc=$(normalize_service "$target_svc")
        local container
        container=$(service_to_container "$svc")
        log_info "正在重启单个服务: ${svc} (容器: ${container})..."
        restart_service_safe "$svc" || exit 1
        wait_container_healthy "$container" 60 || exit 1
        if [ "$svc" = "nacos" ]; then
            wait_nacos_ready 240 || exit 1
        fi
        log_success "服务 ${svc} 重启成功。"
        return
    fi

    log_info "正在执行全套集群平滑重启流程..."
    stop_project
    sleep 3
    start_project
}

# 自动化健康体检
health_check() {
    echo -e "\n${BOLD}==============================================================================${NC}"
    echo -e "${GREEN}${BOLD}                    智问学伴 (Zhiwen) 端到端健康体检                          ${NC}"
    echo -e "${BOLD}==============================================================================${NC}"

    check_http() {
        local name="$1"
        local url="$2"
        local expected="${3:-200}"
        local code
        # curl 在连接失败时已通过 -w 输出 000，切勿再追加 || echo "000" 避免拼接成 000000
        code=$(curl -k -s -o /dev/null -w "%{http_code}" --connect-timeout 4 --max-time 12 "$url" 2>/dev/null)
        [ -z "$code" ] && code="000"
        if [ "$code" = "$expected" ]; then
            printf "  %-34s %-42s [ ${GREEN}PASS (%s)${NC} ]\n" "$name" "$url" "$code"
        elif [ "$code" != "000" ]; then
            printf "  %-34s %-42s [ ${YELLOW}WARN (%s)${NC} ]\n" "$name" "$url" "$code"
        else
            printf "  %-34s %-42s [ ${RED}FAIL (DOWN)${NC} ]\n" "$name" "$url"
        fi
    }

    echo -e "${BOLD}【核心入口与前端 UI】${NC}"
    check_http "网关统一入口 (Gateway)" "http://127.0.0.1:8080/actuator/health" "200"
    check_http "学生端门户 (Portal HTTP)" "http://127.0.0.1:18081/" "200"
    check_http "学生端门户 (Portal HTTPS)" "https://127.0.0.1:18443/" "200"
    check_http "运营管理端 (Business UI)" "http://127.0.0.1:18082/" "200"
    if systemctl list-unit-files cloudflared.service >/dev/null 2>&1; then
        if systemctl is-active --quiet cloudflared; then
            printf "  %-34s %-42s [ ${GREEN}ACTIVE${NC} ]\n" "域名隧道 (Cloudflare Tunnel)" "systemd:cloudflared"
        else
            printf "  %-34s %-42s [ ${RED}INACTIVE${NC} ]\n" "域名隧道 (Cloudflare Tunnel)" "systemd:cloudflared"
        fi
    fi

    echo -e "\n${BOLD}【中枢配置与 AI 算法】${NC}"
    check_http "配置注册中心 (Nacos Health)" "http://127.0.0.1:8848/nacos/actuator/health" "200"
    check_http "AI 向量检索 (Embedding)" "http://127.0.0.1:18000/health" "200"
    check_http "Qdrant 向量库 (Qdrant)" "http://127.0.0.1:16333/collections" "200"
    check_http "AI 推荐算法 (Recommend)" "http://127.0.0.1:15000/api/recommend/health" "200"

    echo -e "\n${BOLD}【Java 核心微服务直连探针 (8 个)】${NC}"
    check_http "认证授权中心 (Auth)" "http://127.0.0.1:19200/actuator/health" "200"
    check_http "系统与用户中枢 (System)" "http://127.0.0.1:19201/actuator/health" "200"
    check_http "核心教育与智能体 (Education)" "http://127.0.0.1:19210/actuator/health" "200"
    check_http "AI 客服与面试 (Customer)" "http://127.0.0.1:19206/actuator/health" "200"
    check_http "交易结算中心 (Trade)" "http://127.0.0.1:19211/actuator/health" "200"
    check_http "文件对象存储 (File)" "http://127.0.0.1:19300/actuator/health" "200"
    check_http "消息调度中枢 (MQ Hub)" "http://127.0.0.1:19215/actuator/health" "200"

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
    echo -e "  Nacos 健康注册: [${#healthy_list[@]}/${#CORE_NACOS_SERVICES[@]}]${missing_list:+ | 未就绪: ${missing_list[*]}}"
    check_http "网关路由 -> 教育智能体" "http://127.0.0.1:8080/cs/courses/recommendations/evals/metrics" "200"
    echo -e "==============================================================================\n"
}

# 状态巡检与地址汇总
status_project() {
    local pub_ip
    pub_ip=$(get_public_ip)

    echo -e "\n${BOLD}==============================================================================${NC}"
    echo -e "${GREEN}${BOLD}                    智问学伴 (Zhiwen) 运行状态概览                            ${NC}"
    echo -e "${BOLD}==============================================================================${NC}"
    echo -e "服务器公网 IP  : ${CYAN}${pub_ip}${NC}"
    echo -e "系统当前负载   : $(cat /proc/loadavg 2>/dev/null | awk '{print $1", "$2", "$3}')"
    echo -e "内存使用统计   : $(free -h | awk '/Mem:/ {print "已用: " $3 " / 总共: " $2 " (可用: " $7 ")"}')"
    echo ""

    echo -e "${BOLD}【Docker 容器运行列表】${NC}"
    docker ps -a --filter "name=zhiwen-" --format "table {{.Names}}\t{{.Status}}\t{{.Label \"com.docker.compose.project\"}}\t{{.Ports}}" | sort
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

    echo -e "${BOLD}【全球专属域名访问入口 (免备案/HTTPS)】${NC}"
    echo -e "  学生端主站        : ${GREEN}${BOLD}https://zhiwenedu.online${NC}"
    echo -e "  业务管理端        : ${GREEN}${BOLD}https://admin.zhiwenedu.online${NC}"
    echo -e "  Cloudflare 隧道   : ${CYAN}$(systemctl is-active cloudflared 2>/dev/null || echo "inactive")${NC}"
    echo ""
    echo -e "${BOLD}【动态服务器公网 IP 备用直连 (IP: ${CYAN}${pub_ip}${NC})】${NC}"
    echo -e "  学生端 (HTTP)     : ${GREEN}http://${pub_ip}:18081${NC}"
    echo -e "  学生端 (HTTPS)    : ${GREEN}https://${pub_ip}:18443${NC}"
    echo -e "  业务管理端        : ${GREEN}http://${pub_ip}:18082${NC}"
    echo -e "  API 网关          : ${CYAN}http://${pub_ip}:8080${NC}"
    echo -e "  Nacos 控制台      : ${CYAN}http://${pub_ip}:8848/nacos${NC}"
    echo -e "  推荐算法健康检查  : ${YELLOW}http://${pub_ip}:15000/api/recommend/health${NC}"
    echo -e "  向量检索健康检查  : ${YELLOW}http://${pub_ip}:18000/health${NC}"
    echo -e "  Qdrant 向量库     : ${YELLOW}http://${pub_ip}:16333/collections${NC}"
    echo -e "==============================================================================\n"
}

logs_service() {
    local raw_svc=$1
    if [ -z "$raw_svc" ]; then
        echo "请指定要查看日志的服务或容器名称，如: ./manage-project.sh logs gateway"
        echo "可选容器: $(docker ps -a --filter 'name=zhiwen-' --format '{{.Names}}' | sort | tr '\n' ' ')"
        return
    fi
    local svc
    svc=$(normalize_service "$raw_svc")
    local container
    container=$(service_to_container "$svc")
    docker logs --tail 100 "$container"
}

case "$1" in
    start)
        start_project "$2"
        ;;
    stop)
        stop_project "$2"
        ;;
    restart)
        restart_project "$2"
        ;;
    status)
        status_project
        ;;
    health|check)
        health_check
        ;;
    logs)
        logs_service "$2"
        ;;
    *)
        echo -e "${BOLD}用法:${NC} $0 {start|stop|restart|status|health|logs [service_name]}"
        echo -e "  ${GREEN}start [svc]${NC}   : 严格门禁阶梯式启动全套集群，或单独启动指定微服务"
        echo -e "  ${YELLOW}stop [svc]${NC}    : 安全停止全套容器（兼容历史项目名），或单独停止指定微服务"
        echo -e "  ${CYAN}restart [svc]${NC} : 重启全套服务，或单独重启指定微服务"
        echo -e "  ${GREEN}status${NC}        : 查看当前运行状态、系统负载及访问地址"
        echo -e "  ${GREEN}health${NC}        : 执行端到端各微服务及 UI 端口健康体检"
        echo -e "  ${CYAN}logs <svc>${NC}    : 查看指定容器最近 100 行日志 (例如: $0 logs gateway)"
        exit 1
        ;;
esac
