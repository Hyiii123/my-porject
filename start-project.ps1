<#
.SYNOPSIS
    智问学伴 (Zhiwen) 全栈项目一键启停与状态运维脚本 (Windows 本地端)

.DESCRIPTION
    本脚本在本地执行，通过免密 SSH 或阿里云 Workbench CLI 远程调度 ECS 云端微服务集群。
    遵循项目智能体守则：
      - 严禁在本地拉起 Java/Docker 实例，全部运算闭环在云端 ECS (Rule 5)。
      - 单次连接内置 ECS 实时公网 IP 校验与变更告警 (Rule 7)，避免多次建连触发限流。
      - 服务端内置防雷群熔断 + 2-JVM 严格阶梯启动，保护 ECS 云盘 IOPS 与 2 vCPU 算力 (Rule 2)。
      - 支持位置参数与开关参数混用（如 -Logs gateway、-Restart education）。

.EXAMPLE
    .\start-project.ps1                     # 默认一键启动全套微服务集群及前端
    .\start-project.ps1 -Status             # 查看运行状态、系统负载及可访问地址
    .\start-project.ps1 -Health             # 执行端到端微服务、基础设施及路由健康体检
    .\start-project.ps1 -Stop               # 按安全逆序停止云端全部容器 (保留数据卷)
    .\start-project.ps1 -Restart            # 逆序停止 + 阶梯式重启全套集群
    .\start-project.ps1 -Restart education  # 仅重启教育核心微服务并等待 Nacos 就绪
    .\start-project.ps1 -Logs gateway 200   # 查看 API 网关最近 200 行日志
    .\start-project.ps1 logs gateway        # 兼容纯位置参数用法
#>

param(
    [Parameter(Position = 0)]
    [string]$Action = "",

    [Parameter(Position = 1)]
    [string]$Service = "",

    [Parameter(Position = 2)]
    [string]$Extra = "",

    [string]$InstanceId = "i-f8z1loc07p8p5ve8c7jf",

    [ValidateSet("auto", "ssh", "workbench")]
    [string]$Transport = "auto",

    [string]$SshHost = "zhiwen-ecs",

    [int]$TimeoutSeconds = 0,

    [switch]$Start,
    [switch]$Stop,
    [switch]$Restart,
    [switch]$Status,
    [switch]$Health,
    [switch]$Logs
)

# 统一 UTF-8 输出编码，避免中文与状态符号乱码
try {
    [Console]::OutputEncoding = [System.Text.Encoding]::UTF8
    $OutputEncoding = [System.Text.Encoding]::UTF8
} catch {}

# 兼容开关参数 + 位置服务名写法（如 .\start-project.ps1 -Logs gateway / -Restart education）
$switchAction = ""
if ($Stop) { $switchAction = "stop" }
elseif ($Restart) { $switchAction = "restart" }
elseif ($Status) { $switchAction = "status" }
elseif ($Health) { $switchAction = "health" }
elseif ($Logs) { $switchAction = "logs" }
elseif ($Start) { $switchAction = "start" }

if ($switchAction) {
    if ($Action) {
        if ($Service -and -not $Extra) {
            $Extra = $Service
        }
        $Service = $Action
    }
    $Action = $switchAction
} elseif (-not $Action) {
    $Action = "start"
}

$Action = $Action.ToLowerInvariant()
$validActions = @("start", "stop", "restart", "status", "health", "check", "logs")
if ($validActions -notcontains $Action) {
    Write-Host "[ERROR] 不支持的操作指令: '$Action'" -ForegroundColor Red
    Write-Host "        可用指令: start | stop | restart | status | health | logs" -ForegroundColor Yellow
    Write-Host "        示例: .\start-project.ps1 -Status  |  .\start-project.ps1 -Logs gateway 100  |  .\start-project.ps1 -Restart education" -ForegroundColor Gray
    exit 1
}

# 严格参数白名单校验，防止远程命令注入
if ($Service -and ($Service -notmatch '^[a-zA-Z0-9_-]+$')) {
    Write-Host "[ERROR] 非法服务名称: '$Service'（仅允许字母、数字、横线与下划线）" -ForegroundColor Red
    exit 1
}
if ($Extra -and ($Extra -notmatch '^[0-9]+$')) {
    Write-Host "[ERROR] 附加参数必须为正整数（如日志行数），当前值: '$Extra'" -ForegroundColor Red
    exit 1
}

# 探测可用远程通道（auto 模式优先免密 SSH：流式实时输出且不撞阿里云 Workbench 会话限流；不可用自动回退 Workbench CLI）
$workbenchBin = $null
$workbenchCmd = Get-Command "workbench" -ErrorAction SilentlyContinue
if ($workbenchCmd) {
    $workbenchBin = $workbenchCmd.Source
} elseif (Test-Path "D:\nodejs_global\workbench.exe") {
    $workbenchBin = "D:\nodejs_global\workbench.exe"
}

$sshBin = $null
$sshCmd = Get-Command "ssh" -ErrorAction SilentlyContinue
if ($sshCmd) {
    $sshBin = $sshCmd.Source
}

$selectedTransport = ""
if ($Transport -eq "ssh") {
    if (-not $sshBin) {
        Write-Host "[ERROR] 指定 -Transport ssh，但未在 PATH 中检测到 ssh 客户端" -ForegroundColor Red
        exit 1
    }
    $selectedTransport = "ssh"
} elseif ($Transport -eq "workbench") {
    if (-not $workbenchBin) {
        Write-Host "[ERROR] 指定 -Transport workbench，但未检测到 workbench CLI（PATH 或 D:\nodejs_global\workbench.exe）" -ForegroundColor Red
        exit 1
    }
    $selectedTransport = "workbench"
} else {
    if ($sshBin) {
        & $sshBin -o BatchMode=yes -o ConnectTimeout=5 -o StrictHostKeyChecking=accept-new $SshHost "exit 0" 2>$null
        if ($LASTEXITCODE -eq 0) {
            $selectedTransport = "ssh"
        }
    }
    if (-not $selectedTransport) {
        if ($workbenchBin) {
            $selectedTransport = "workbench"
        } else {
            Write-Host "[ERROR] 免密 SSH ($SshHost) 不可达且未检测到 workbench CLI，无法连接 ECS" -ForegroundColor Red
            exit 1
        }
    }
}

$targetDesc = if ($Service) {
    if ($Extra) { "[$Action $Service $Extra]" } else { "[$Action $Service]" }
} else {
    "[$Action]"
}

Write-Host "==============================================================================" -ForegroundColor DarkCyan
Write-Host "   智问学伴 (Zhiwen) 远程服务器控制台 (ECS: $InstanceId | 通道: $selectedTransport)" -ForegroundColor Cyan
Write-Host "==============================================================================" -ForegroundColor DarkCyan
Write-Host "正在远程执行指令: $targetDesc ..." -ForegroundColor Gray
Write-Host ""

$remoteCmd = "/opt/zhiwen/zhiwen-parent/scripts/manage-project.sh $Action"
if ($Service) { $remoteCmd += " $Service" }
if ($Extra) { $remoteCmd += " $Extra" }

# 超时预算须大于服务端阶梯等待上限，避免 premature exit 124
$effectiveTimeout = $TimeoutSeconds
if ($effectiveTimeout -le 0) {
    if (($Action -eq "start" -or $Action -eq "restart") -and -not $Service) {
        $effectiveTimeout = 900
    } elseif ($Action -eq "start" -or $Action -eq "restart") {
        $effectiveTimeout = 300
    } else {
        $effectiveTimeout = 180
    }
}

if ($selectedTransport -eq "ssh") {
    & $sshBin -o BatchMode=yes -o ConnectTimeout=10 -o ServerAliveInterval=15 -o ServerAliveCountMax=60 $SshHost $remoteCmd
    $remoteExit = $LASTEXITCODE
} else {
    & $workbenchBin exec --instance-id $InstanceId --timeout $effectiveTimeout --command "$remoteCmd"
    $remoteExit = $LASTEXITCODE
}

if ($remoteExit -ne 0) {
    Write-Host ""
    if ($remoteExit -eq 2) {
        Write-Host "[WARN] ECS 端正在执行冲突的运维任务（如停机或单服务变更，退出码 2），请稍候再试。" -ForegroundColor Yellow
    } else {
        Write-Host "[ERROR] 远程执行遇到错误，退出码: $remoteExit" -ForegroundColor Red
    }
    Write-Host "        排查建议: .\start-project.ps1 -Status  |  .\start-project.ps1 -Health  |  .\start-project.ps1 -Logs nacos" -ForegroundColor Yellow
    exit $remoteExit
}

# start 与 status 已由服务端 manage-project.sh 完整输出状态与访问入口，此处不重复打印；仅在 health 通过后给出主域名快捷提示
if ($Action -eq "health" -or $Action -eq "check") {
    Write-Host "   快捷入口: 学生端 https://zhiwenedu.online  |  业务管理端 https://admin.zhiwenedu.online" -ForegroundColor Green
}
