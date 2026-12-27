param(
    # 压测 Worker 副本数；默认 2，可使用 -Workers 4 横向扩容。
    [int]$Workers = 2
)

$ErrorActionPreference = "Stop"
$composeFile = Join-Path $PSScriptRoot "..\..\docker-compose.loadtest.yml"
$adminPort = if ([string]::IsNullOrWhiteSpace($env:LOADTEST_ADMIN_PORT)) { 18080 } else { [int]$env:LOADTEST_ADMIN_PORT }
$schedulerPort = if ([string]::IsNullOrWhiteSpace($env:LOADTEST_SCHEDULER_PORT)) { 18088 } else { [int]$env:LOADTEST_SCHEDULER_PORT }
$rabbitMgmtPort = if ([string]::IsNullOrWhiteSpace($env:LOADTEST_RABBITMQ_MGMT_PORT)) { 25673 } else { [int]$env:LOADTEST_RABBITMQ_MGMT_PORT }

if ($Workers -lt 1) {
    throw "Workers 必须大于 0"
}

# 1. 构建镜像并启动独立基础设施、Admin、Scheduler 和指定数量的压测 Worker。
& docker compose -f $composeFile up -d --build --scale "task-worker=$Workers"
if ($LASTEXITCODE -ne 0) {
    throw "TaskFlow 压测环境启动失败"
}

# 2. 等待 Admin 健康，避免脚本后续立即生成任务时管理接口尚未就绪。
$adminUrl = "http://127.0.0.1:$adminPort/actuator/health"
$deadline = (Get-Date).AddMinutes(3)
do {
    try {
        $health = Invoke-RestMethod $adminUrl -TimeoutSec 3
        if ($health.status -eq "UP") {
            break
        }
    } catch {
        # 容器仍在启动，继续轮询。
    }
    Start-Sleep -Seconds 3
} while ((Get-Date) -lt $deadline)

if ($health.status -ne "UP") {
    throw "TaskFlow 压测 Admin 在 3 分钟内未就绪：$adminUrl"
}

Write-Host "压测环境已启动"
Write-Host "Admin:       http://127.0.0.1:$adminPort"
Write-Host "Scheduler:   http://127.0.0.1:$schedulerPort"
Write-Host "RabbitMQ:    http://127.0.0.1:$rabbitMgmtPort"
Write-Host "Worker 数量: $Workers"
