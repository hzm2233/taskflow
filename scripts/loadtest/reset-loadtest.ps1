$ErrorActionPreference = "Stop"
$composeFile = Join-Path $PSScriptRoot "..\..\docker-compose.loadtest.yml"
$sqlFile = Join-Path $PSScriptRoot "reset-loadtest.sql"
$sql = Get-Content -Raw -Encoding UTF8 $sqlFile

# 仅连接独立压测容器；数据库名固定为 taskflow。
$sql | & docker compose -f $composeFile exec -T -e MYSQL_PWD=taskflow mysql `
    mysql --user=taskflow taskflow
if ($LASTEXITCODE -ne 0) {
    throw "清理压测数据失败"
}

# 数据库清理不会删除已经进入 RabbitMQ 的消息，必须同步清空独立压测 Broker 中的四个队列。
$queues = @(
    "taskflow.job.dispatch.queue",
    "taskflow.job.dead.queue",
    "taskflow.job.loadtest.queue",
    "taskflow.job.loadtest.dead.queue"
)
foreach ($queue in $queues) {
    & docker exec taskflow-loadtest-rabbitmq rabbitmqctl purge_queue $queue | Out-Null
    if ($LASTEXITCODE -ne 0) {
        throw "清理压测队列失败: $queue"
    }
}

Write-Host "已清理 LOADTEST 数据、Outbox、Worker 记录和压测 RabbitMQ 队列。"
