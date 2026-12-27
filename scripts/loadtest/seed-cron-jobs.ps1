param(
    # 创建多少个每秒执行一次的 Cron 任务；10 个任务约等于 600 次执行/分钟。
    [int]$Jobs = 10
)

$ErrorActionPreference = "Stop"
$composeFile = Join-Path $PSScriptRoot "..\..\docker-compose.loadtest.yml"

if ($Jobs -lt 1 -or $Jobs -gt 1000) {
    throw "Jobs 必须在 1 到 1000 之间"
}

$rows = for ($i = 1; $i -le $Jobs; $i++) {
    # job_group=LOADTEST 决定消息只进入压测队列。
    "('loadtest-cron-$i','LOADTEST','loadSuccessHandler','BEAN','CRON','*/1 * * * * *','{}','ENABLED',60,0,30,300,DATE_ADD(NOW(3),INTERVAL 3 SECOND),'自动生成压测任务',0,0)"
}

$sql = @"
USE taskflow;
INSERT INTO job_info
(job_name,job_group,handler_name,job_type,schedule_mode,cron_expression,job_params,job_status,
 timeout_seconds,max_retry,retry_interval_seconds,max_retry_interval_seconds,next_trigger_time,
 description,version,deleted)
VALUES
$($rows -join ",`n");
SELECT COUNT(*) AS loadtest_jobs FROM job_info WHERE job_group='LOADTEST' AND deleted=0;
"@

$sql | & docker compose -f $composeFile exec -T -e MYSQL_PWD=taskflow mysql `
    mysql --user=taskflow --default-character-set=utf8mb4 taskflow
if ($LASTEXITCODE -ne 0) {
    throw "生成 Cron 压测任务失败"
}
