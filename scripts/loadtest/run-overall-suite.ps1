param(
    # 持续阶段创建的每秒 Cron 任务数；10 个约等于 600 次/分钟。
    [int]$Jobs = 10,
    # 持续阶段运行分钟数。
    [int]$Minutes = 10,
    # 独立压测环境的 Worker 副本数。
    [int]$Workers = 2,
    # 测试结束后是否自动停止压测环境。
    [switch]$StopAfter
)

$ErrorActionPreference = "Stop"
$composeFile = Join-Path $PSScriptRoot "..\..\docker-compose.loadtest.yml"
$adminPort = if ([string]::IsNullOrWhiteSpace($env:LOADTEST_ADMIN_PORT)) { 18080 } else { [int]$env:LOADTEST_ADMIN_PORT }
$adminBase = "http://127.0.0.1:$adminPort"
$runId = Get-Date -Format "yyyyMMdd-HHmmss"
$smokeResults = @()

<#
 * 通过独立压测 MySQL 容器执行 SQL。
 * 标准错误中的密码警告会被丢弃，SQL 输出以行数组返回。
 #>
function Invoke-LoadtestSql {
    param([Parameter(Mandatory = $true)][string]$Sql)
    # 通过容器环境变量 MYSQL_PWD 传密码，避免 mysql 向 stderr 输出密码警告。
    $output = $Sql | & docker compose -f $composeFile exec -T `
        -e MYSQL_PWD=taskflow mysql `
        mysql --user=taskflow --batch --skip-column-names --raw taskflow
    if ($LASTEXITCODE -ne 0) {
        throw "压测 SQL 执行失败: $Sql"
    }
    return @($output | Where-Object { $null -ne $_ -and $_ -notmatch 'Using a password' })
}

<#
 * 插入一个禁用状态的烟雾测试任务，后续由 Admin 手动触发。
 * 所有任务固定进入 LOADTEST 分组，不会进入业务队列。
 #>
function New-SmokeJob {
    param(
        [string]$Name,
        [string]$Handler,
        [string]$ParamsJson,
        [int]$TimeoutSeconds,
        [int]$MaxRetry,
        [int]$RetryIntervalSeconds = 1
    )
    $safeName = "$Name-$runId"
    $sql = @"
INSERT INTO job_info
(job_name,job_group,handler_name,job_type,schedule_mode,cron_expression,job_params,job_status,
 timeout_seconds,max_retry,retry_interval_seconds,max_retry_interval_seconds,next_trigger_time,
 description,version,deleted)
VALUES
('$safeName','LOADTEST','$Handler','BEAN','CRON','0 0 0 1 1 *','$ParamsJson','DISABLED',
 $TimeoutSeconds,$MaxRetry,$RetryIntervalSeconds,$RetryIntervalSeconds,NULL,
 'overall suite smoke','0',0);
SELECT LAST_INSERT_ID();
"@
    $rows = Invoke-LoadtestSql $sql
    return [long]($rows | Select-Object -Last 1)
}

<#
 * 等待一次执行进入 SUCCESS、FAILED 或 TIMEOUT。
 * 返回状态、重试次数、耗时和错误信息四字段。
 #>
function Wait-ExecutionTerminal {
    param([string]$ExecutionId, [int]$TimeoutSeconds = 45)
    $deadline = (Get-Date).AddSeconds($TimeoutSeconds)
    do {
        $sql = "SELECT execute_status,retry_count,IFNULL(duration_ms,0),IFNULL(REPLACE(error_message,'\t',' '),'') FROM job_execution WHERE execution_id='$ExecutionId' ORDER BY id DESC LIMIT 1;"
        $row = (Invoke-LoadtestSql $sql | Select-Object -Last 1)
        if ($row) {
            $parts = $row -split "`t", 4
            if ($parts[0] -in @("SUCCESS", "FAILED", "TIMEOUT")) {
                return [pscustomobject]@{
                    Status = $parts[0]
                    RetryCount = [int]$parts[1]
                    DurationMs = [long]$parts[2]
                    Error = if ($parts.Count -gt 3) { $parts[3] } else { "" }
                }
            }
        }
        Start-Sleep -Seconds 1
    } while ((Get-Date) -lt $deadline)
    throw "执行在 $TimeoutSeconds 秒内未结束: $ExecutionId"
}

<#
 * 调用 Admin 触发一个任务并等待终态。
 #>
function Invoke-SmokeCase {
    param(
        [string]$Name,
        [string]$Handler,
        [string]$ParamsJson,
        [int]$TimeoutSeconds,
        [int]$MaxRetry,
        [string]$ExpectedStatus,
        [int]$ExpectedRetry,
        [long]$MinDurationMs = 0
    )
    $jobId = New-SmokeJob $Name $Handler $ParamsJson $TimeoutSeconds $MaxRetry
    $trigger = Invoke-RestMethod -Method Post "$adminBase/api/jobs/$jobId/trigger" -TimeoutSec 10
    if ($trigger.code -ne 0) {
        throw "$Name 触发失败: $($trigger.message)"
    }
    $executionId = $trigger.data.executionId
    $actual = Wait-ExecutionTerminal $executionId
    $passed = $actual.Status -eq $ExpectedStatus `
        -and $actual.RetryCount -eq $ExpectedRetry `
        -and $actual.DurationMs -ge $MinDurationMs
    if (-not $passed) {
        throw "$Name 断言失败: expected=$ExpectedStatus/$ExpectedRetry, actual=$($actual.Status)/$($actual.RetryCount), durationMs=$($actual.DurationMs)"
    }
    return [pscustomobject]@{
        Case = $Name
        Handler = $Handler
        Status = $actual.Status
        RetryCount = $actual.RetryCount
        DurationMs = $actual.DurationMs
        Passed = $passed
    }
}

# 1. 彻底重建独立压测环境，避免上一轮数据库或 RabbitMQ 残留影响本轮结果。
& docker compose -f $composeFile down -v
if ($LASTEXITCODE -ne 0) {
    throw "清理旧压测环境失败"
}
& (Join-Path $PSScriptRoot "start-loadtest.ps1") -Workers $Workers

# 2. 功能场景：成功、正常慢任务、可重试失败、不可重试失败、执行超时。
$smokeResults += Invoke-SmokeCase "suite-success" "loadSuccessHandler" '{}' 10 0 "SUCCESS" 0
$smokeResults += Invoke-SmokeCase "suite-sleep" "loadSleepHandler" '{"sleepMs":100}' 10 0 "SUCCESS" 0 80
$smokeResults += Invoke-SmokeCase "suite-flaky" "loadFlakyHandler" '{"failAttempts":1}' 10 1 "SUCCESS" 1
$smokeResults += Invoke-SmokeCase "suite-nonretryable" "loadNonRetryableHandler" '{}' 10 3 "FAILED" 0
$smokeResults += Invoke-SmokeCase "suite-timeout" "loadTimeoutHandler" '{}' 1 0 "TIMEOUT" 0

# 3. 延迟任务幂等注册与取消：重复提交相同幂等键必须返回同一 jobId。
$delayKey = "suite-delay-$runId"
$executeAt = (Get-Date).AddHours(1).ToString("yyyy-MM-dd'T'HH:mm:ss.fff")
$delayBody = @{
    idempotencyKey = $delayKey
    jobName = "suite-delay-$runId"
    jobGroup = "LOADTEST"
    handlerName = "loadSuccessHandler"
    executeAt = $executeAt
    jobParams = @{}
    timeoutSeconds = 10
    maxRetry = 0
    retryIntervalSeconds = 1
    maxRetryIntervalSeconds = 1
} | ConvertTo-Json -Depth 8
$internalHeaders = @{ "X-Internal-Token" = "loadtest-internal-token" }
$delayFirst = Invoke-RestMethod -Method Post "$adminBase/api/internal/delay-jobs" `
    -Headers $internalHeaders -ContentType "application/json" -Body $delayBody -TimeoutSec 10
$delaySecond = Invoke-RestMethod -Method Post "$adminBase/api/internal/delay-jobs" `
    -Headers $internalHeaders -ContentType "application/json" -Body $delayBody -TimeoutSec 10
if ($delayFirst.data.jobId -ne $delaySecond.data.jobId -or -not $delaySecond.data.idempotentReplay) {
    throw "延迟任务幂等注册断言失败"
}
$cancel = Invoke-RestMethod -Method Delete "$adminBase/api/internal/delay-jobs/$($delayFirst.data.jobId)" `
    -Headers $internalHeaders -TimeoutSec 10
if (-not $cancel.data.cancelled) {
    throw "延迟任务取消断言失败"
}
$smokeResults += [pscustomobject]@{
    Case = "delay-idempotency-cancel"
    Handler = "loadSuccessHandler"
    Status = "SUCCESS"
    RetryCount = 0
    DurationMs = 0
    Passed = $true
}

# 4. 持续负载：10 个每秒 Cron 任务，由两个 Worker 消费。
& (Join-Path $PSScriptRoot "seed-cron-jobs.ps1") -Jobs $Jobs
$runStart = (Invoke-LoadtestSql "SELECT NOW(3);" | Select-Object -Last 1)
$totalSeconds = $Minutes * 60
$elapsed = 0
while ($elapsed -lt $totalSeconds) {
    $sleep = [Math]::Min(30, $totalSeconds - $elapsed)
    Start-Sleep -Seconds $sleep
    $elapsed += $sleep
    $count = (Invoke-LoadtestSql "SELECT COUNT(*) FROM job_execution WHERE job_name LIKE 'loadtest-cron-%' AND create_time >= '$runStart';" | Select-Object -Last 1)
    Write-Output "[$elapsed/$totalSeconds s] sustained executions=$count"
}

# 5. 停止生成新执行，并等待在途任务和 Outbox 排空，避免把停机未完成数据算作失败。
Invoke-LoadtestSql "UPDATE job_info SET job_status='DISABLED',next_trigger_time=NULL,version=version+1 WHERE job_group='LOADTEST' AND job_name LIKE 'loadtest-cron-%' AND job_status='ENABLED' AND deleted=0;" | Out-Null
$drainDeadline = (Get-Date).AddSeconds(90)
do {
    $inflight = [int](Invoke-LoadtestSql "SELECT COUNT(*) FROM job_execution WHERE job_name LIKE 'loadtest-cron-%' AND create_time >= '$runStart' AND execute_status IN ('WAITING','DISPATCHED','RUNNING','WAITING_RETRY');" | Select-Object -Last 1)
    $outbox = [int](Invoke-LoadtestSql "SELECT COUNT(*) FROM job_outbox o JOIN job_execution e ON e.execution_id=o.execution_id WHERE e.job_name LIKE 'loadtest-cron-%' AND e.create_time >= '$runStart' AND o.publish_status IN ('PENDING','SENDING');" | Select-Object -Last 1)
    if ($inflight -eq 0 -and $outbox -eq 0) { break }
    Start-Sleep -Seconds 3
} while ((Get-Date) -lt $drainDeadline)

# 6. 汇总持续阶段指标。
$summary = (Invoke-LoadtestSql @"
SELECT COUNT(*),SUM(execute_status='SUCCESS'),SUM(execute_status IN ('FAILED','TIMEOUT')),
       SUM(execute_status='WAITING_RETRY'),ROUND(AVG(duration_ms),2),MAX(duration_ms)
FROM job_execution
WHERE job_name LIKE 'loadtest-cron-%' AND create_time >= '$runStart';
"@ | Select-Object -Last 1) -split "`t"
$percentiles = (Invoke-LoadtestSql @"
WITH d AS (
  SELECT TIMESTAMPDIFF(MICROSECOND,scheduled_time,start_time)/1000 delay_ms,
         PERCENT_RANK() OVER (ORDER BY TIMESTAMPDIFF(MICROSECOND,scheduled_time,start_time)) pr
  FROM job_execution
  WHERE job_name LIKE 'loadtest-cron-%' AND create_time >= '$runStart' AND start_time IS NOT NULL
)
SELECT MIN(CASE WHEN pr>=0.50 THEN delay_ms END),
       MIN(CASE WHEN pr>=0.95 THEN delay_ms END),
       MIN(CASE WHEN pr>=0.99 THEN delay_ms END),
       MAX(delay_ms)
FROM d;
"@ | Select-Object -Last 1) -split "`t"
$duplicates = [int](Invoke-LoadtestSql "SELECT COUNT(*) FROM (SELECT job_id,scheduled_time,COUNT(*) c FROM job_execution WHERE job_name LIKE 'loadtest-cron-%' AND create_time >= '$runStart' AND execute_status='SUCCESS' GROUP BY job_id,scheduled_time HAVING COUNT(*)>1) t;" | Select-Object -Last 1)
$workersText = (Invoke-LoadtestSql "SELECT worker_id,COUNT(*) FROM job_execution WHERE job_name LIKE 'loadtest-cron-%' AND create_time >= '$runStart' AND worker_id IS NOT NULL GROUP BY worker_id ORDER BY worker_id;" | Select-Object -Last 2) -join "`n"

# 7. 在项目中生成一份可复现的 Markdown 报告。
$reportDir = Join-Path $PSScriptRoot "..\..\docs\loadtest-results"
New-Item -ItemType Directory -Force -Path $reportDir | Out-Null
$reportPath = Join-Path $reportDir "overall-$runId.md"
$smokeLines = ($smokeResults | ForEach-Object { "| $($_.Case) | $($_.Handler) | $($_.Status) | $($_.RetryCount) | $($_.DurationMs) ms | 通过 |" }) -join "`n"
$report = @"
# TaskFlow 总体压测报告

- 运行编号：$runId
- 持续任务：$Jobs 个每秒 Cron，理论负载 $($Jobs * 60) 次/分钟
- 持续时长：$Minutes 分钟
- Worker 数量：$Workers
- 开始时间：$runStart

## 功能场景

| 场景 | Handler | 状态 | 重试次数 | 耗时 | 结果 |
| --- | --- | --- | ---: | ---: | --- |
$smokeLines

## 持续负载结果

| 指标 | 结果 |
| --- | ---: |
| 总执行数 | $($summary[0]) |
| 成功数 | $($summary[1]) |
| 终态失败/超时 | $($summary[2]) |
| 等待重试 | $($summary[3]) |
| 平均执行耗时 | $($summary[4]) ms |
| 最大执行耗时 | $($summary[5]) ms |
| 调度延迟 P50 | $($percentiles[0]) ms |
| 调度延迟 P95 | $($percentiles[1]) ms |
| 调度延迟 P99 | $($percentiles[2]) ms |
| 最大调度延迟 | $($percentiles[3]) ms |
| 重复成功组 | $duplicates |

Worker 分配：

~~~text
$workersText
~~~

## 复现命令

~~~powershell
.\scripts\loadtest\run-overall-suite.ps1 -Jobs $Jobs -Minutes $Minutes -Workers $Workers -StopAfter
~~~
"@
[System.IO.File]::WriteAllText($reportPath, $report, [System.Text.UTF8Encoding]::new($true))
Write-Output "REPORT=$reportPath"
Write-Output $report

if ($StopAfter) {
    & (Join-Path $PSScriptRoot "stop-loadtest.ps1")
}
