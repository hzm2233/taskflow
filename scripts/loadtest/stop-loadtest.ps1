$ErrorActionPreference = "Stop"
$composeFile = Join-Path $PSScriptRoot "..\..\docker-compose.loadtest.yml"

# 默认保留压测数据卷，便于排查；彻底清理时追加 docker compose ... down -v。
& docker compose -f $composeFile down
if ($LASTEXITCODE -ne 0) {
    throw "TaskFlow 压测环境停止失败"
}
