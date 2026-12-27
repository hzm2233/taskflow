# TaskFlow 阶段五使用说明：自动重试、超时恢复与查询 API

> 文档版本：v1.0（2026-12-11）
> 对应代码阶段：第五阶段（自动重试派发 + 超时恢复 + 手动重试 + 执行/日志/Worker 查询 API）
> 相关文档：[架构设计](架构设计.md) · [阶段三](03-任务管理与调度核心-使用说明.md) · [阶段四](04-消息投递与执行引擎-使用说明.md)
> 本阶段**不包含**：Dashboard 统计、Vue 管理后台、DLQ 管理页面、认证授权。

---

## 目录

1. [本阶段交付范围](#1-本阶段交付范围)
2. [自动重试派发](#2-自动重试派发)
3. [超时与故障恢复](#3-超时与故障恢复)
4. [手动重试](#4-手动重试)
5. [查询 API](#5-查询-api)
6. [配置项](#6-配置项)
7. [为什么这样设置](#7-为什么这样设置)
8. [验证记录](#8-验证记录)
9. [常见问题排查](#9-常见问题排查)
10. [维护指南](#10-维护指南)
11. [明确未实现与下一阶段](#11-明确未实现与下一阶段)
12. [附录](#12-附录)

---

## 1. 本阶段交付范围

### 1.1 已完成

| 模块 | 内容 |
|------|------|
| task-scheduler | `RetryDispatchTask` / `RetryDispatchService`：自动重试派发 |
| task-scheduler | `ExecutionRecoveryTask` / `ExecutionRecoveryService`：超时/失联恢复 |
| task-scheduler | `DispatchMessageFactory`：Cron 与重试共用的消息组装 |
| task-admin | `ManualExecutionLauncher`：手动触发/手动重试共用的执行装配 |
| task-admin | `ExecutionController`：执行分页、详情、日志、手动重试 |
| task-admin | `WorkerController`：Worker 节点查询 |
| task-dao | `JobExecutionMapper`：重试候选、恢复候选、CAS 状态 SQL |
| task-dao | `JobLogMapper` + XML：按 executionId 查询日志 |
| task-dao | `JobExecutionFactory.createFromExecution`：手动重试快照 |
| 测试 | 9 个单元测试 + 自动重试/恢复/手动重试/查询 API 端到端验证 |

### 1.2 未实现

- Dashboard 统计接口与图表。
- Vue 管理后台页面。
- DLQ 管理页面/自动重放。
- 认证授权。
- 任务执行日志的保留/归档策略。

---

## 2. 自动重试派发

### 2.1 状态与 attempt 语义

自动重试**复用同一个 executionId**：

```text
attempt 0 失败 -> WAITING_RETRY, retry_count=1, next_retry_time=T0
调度器派发 -> WAITING, 新 Outbox attempt_no=1, message.retryCount=1
attempt 1 失败 -> WAITING_RETRY, retry_count=2, next_retry_time=T1
...
retry_count 达到 max_retry 后再次失败 -> FAILED
```

- `attempt_no` = 当前 `retry_count`。
- Outbox 唯一约束 `(execution_id, event_type, attempt_no)` 保证同一 attempt 只有一条派发消息。
- Worker 抢占时校验 `retry_count = message.retryCount`，旧 attempt 的迟到消息会被 ACK。

### 2.2 调度扫描

`RetryDispatchTask` 每 1s 扫描：

```sql
SELECT *
FROM job_execution
WHERE execute_status = 'WAITING_RETRY'
  AND next_retry_time IS NOT NULL
  AND next_retry_time <= NOW(3)
ORDER BY next_retry_time, id
LIMIT ?
```

单条执行在事务内：

```sql
UPDATE job_execution
SET execute_status = 'WAITING',
    deadline_time = :now + dispatchTimeout,
    next_retry_time = NULL,
    update_time = NOW(3)
WHERE execution_id = :executionId
  AND execute_status = 'WAITING_RETRY'
  AND next_retry_time IS NOT NULL
  AND next_retry_time <= :now
```

`affected=1` 后插入新 Outbox 与状态日志：

```text
WAITING_RETRY -> WAITING (retry dispatch, attempt=N)
```

如果多个 Scheduler 同时扫描，CAS 保证只有一个派发；Outbox 唯一约束作为第二道防线。

### 2.3 消息内容

- `executionId` 不变。
- `retryCount` = `execution.retry_count`。
- `messageId` 每次新生成。
- `triggerTime` 保留原始计划触发时间；`producedAt` 为重试派发时间。
- `jobParams` / timeout / maxRetry 使用执行快照，不重新读取 `job_info`。

---

## 3. 超时与故障恢复

### 3.1 判定依据

恢复扫描只看 `deadline_time`：

```sql
SELECT *
FROM job_execution
WHERE execute_status IN ('WAITING','DISPATCHED','RUNNING')
  AND deadline_time < DATE_SUB(NOW(3), INTERVAL :graceSeconds SECOND)
ORDER BY deadline_time, id
LIMIT ?
```

- `WAITING/DISPATCHED` 的 deadline 是“创建/重试派发时间 + 派发超时”。
- `RUNNING` 的 deadline 是“开始时间 + 业务超时”。
- `graceSeconds` 默认 30s，给 Worker 留出结果落库与 ACK 的尾部时间。
- **Redis 心跳不参与判定**。心跳丢失只影响节点状态，不直接改变执行状态。

### 3.2 状态流转

单条执行事务：

1. CAS `expectedStatus -> TIMEOUT`：
   - `WAITING/DISPATCHED`：error=`dispatch timeout...`
   - `RUNNING`：error=`execution timeout... worker=...`
   - 写 `end_time`、`duration_ms`（RUNNING 时）、状态日志。
2. 如果 `retry_count < max_retry`：
   - CAS `TIMEOUT -> WAITING_RETRY`
   - `retry_count+1`
   - `next_retry_time = now + backoff`
   - 写状态日志 `TIMEOUT -> WAITING_RETRY (recovery...)`
3. 否则保持 TIMEOUT 终态。

恢复后的 WAITING_RETRY 会被第 2 节的自动重试扫描重新派发。

### 3.3 并发安全

- 恢复 CAS 带 `execution_id + 旧状态 + retry_count + deadline` 条件。
- Worker 正常返回成功会先把状态改为 SUCCESS；恢复 CAS 此时 affected=0。
- 多个 Scheduler 同时恢复，只有一个成功。
- 延迟返回的结果不会覆盖 TIMEOUT；Worker 会 ACK 并记录迟到结果。

### 3.4 心跳与恢复的区别

| 信号 | 用途 |
|------|------|
| Redis 心跳 | 节点在线状态、UI 展示、告警 |
| `deadline_time` | 执行是否超时、是否需要恢复/重试 |

Worker 宕机时，心跳 Key 30s 后过期，但执行恢复仍要等 `deadline + grace`；这样避免“网络抖动导致任务被误判失败”。

---

## 4. 手动重试

### 4.1 API

```http
POST /api/executions/{executionId}/retry
```

仅允许 `FAILED` 或 `TIMEOUT` 终态；其他状态返回 409。

### 4.2 语义

手动重试**创建新执行**：

- 新 `executionId`。
- `trigger_type=MANUAL_RETRY`。
- `parent_execution_id` 指向原执行。
- `retry_count=0`，重新拥有完整重试预算。
- handler / jobParams / timeout / retry 配置来自原执行快照，不读取可能已变更的 `job_info`。
- 同时写新 Outbox（attempt=0）与状态日志：

```text
CREATED -> WAITING (MANUAL_RETRY, parentExecutionId=...)
```

### 4.3 为什么不是翻转原执行

- 保留原执行的失败/超时历史与 attempt 日志。
- 审计链清晰：新执行 → parentExecutionId → 原执行。
- 手动重试不受原执行 `retry_count` 已耗尽的影响。

---

## 5. 查询 API

### 5.1 执行分页

```http
GET /api/executions?page=1&size=10&jobId=&executionId=&executeStatus=&startTime=&endTime=
```

- `page` 从 1 开始，`size` 最大 200。
- `startTime/endTime` 使用 ISO-8601，例如 `2026-12-11T00:00:00`。
- 未传时间范围时默认查询最近 7 天（`taskflow.admin.execution-query-default-days`）。
- 按 `create_time DESC, id DESC` 排序，利用 `idx_create_time`。
- 返回 `PageResult<ExecutionVO>`。

### 5.2 执行详情

```http
GET /api/executions/{executionId}
```

不存在返回 404 / code 10004。

### 5.3 执行日志

```http
GET /api/executions/{executionId}/logs?limit=1000
```

- 按 `id ASC` 返回。
- `limit` 最大 5000。
- 包含 `STATE` 与 `EXECUTION` 两类日志。

### 5.4 Worker 节点

```http
GET /api/workers
```

- 从 `worker_node` 读取持久信息。
- `workerStatus` 通过 Redis 心跳实时判断；Redis 检查失败时回退 DB 状态。
- 返回 `workerId / ip / port / status / lastHeartbeatTime / registerTime`。

---

## 6. 配置项

### 6.1 Scheduler 重试

```yaml
taskflow:
  retry:
    scan-interval-ms: 1000
    scan-initial-delay-ms: 2000
    batch-size: 200
```

### 6.2 Scheduler 恢复

```yaml
taskflow:
  recovery:
    scan-interval-ms: 5000
    scan-initial-delay-ms: 5000
    batch-size: 200
    grace-seconds: 30
```

### 6.3 Admin 查询

```yaml
taskflow:
  admin:
    execution-query-default-days: 7
```

### 6.4 无新增依赖/表

- 使用已有 MySQL、MyBatis-Plus、Spring MVC。
- 无数据库结构变更。
- 无新增 Maven 依赖。

---

## 7. 为什么这样设置

| 决策 | 原因 | 维护影响 |
|------|------|----------|
| 重试复用同一 executionId | 与推荐消息体 `executionId + retryCount` 一致；执行历史一条记录 | attempt 明细在 job_log |
| 重试派发用 CAS | 多 Scheduler 下同一 attempt 只派发一次 | 不要绕过 CAS 直接改状态 |
| Outbox 唯一键兜底 | 防御代码缺陷导致的重复消息 | 修改 event_type/attempt 语义需谨慎 |
| 恢复只看 deadline | 心跳可能抖动；业务超时才是确定信号 | grace 参数需要覆盖结果落库尾部 |
| TIMEOUT 后再转 WAITING_RETRY | 保留超时事实，同时复用重试预算 | 状态日志有两条记录 |
| 手动重试新建 execution | 保留原失败历史、审计链清晰 | 前端展示 parentExecutionId |
| 手动重试用原执行快照 | 任务配置被修改/删除后仍可复现原执行 | 修改 handler/params 语义需评估 |
| 查询默认最近 7 天 | 避免全表扫描，利用 idx_create_time | 查更早数据需显式传时间范围 |
| Worker 状态实时查 Redis | DB 状态可能滞后最多 15s | Redis 不可用时回退 DB |

---

## 8. 验证记录

验证日期：2026-12-11。

### 8.1 编译与单元测试

```bash
./mvnw -B clean verify
```

```text
BUILD SUCCESS
Tests run: 9, Failures: 0, Errors: 0, Skipped: 0
```

### 8.2 自动重试（实际运行）

任务：`demoFailHandler`，maxRetry=2，retryInterval=2s，maxRetryInterval=4s，手动触发。

最终结果：

```text
execution_status = FAILED
retry_count      = 2
outbox attempt   = 0, 1, 2（全部 PUBLISHED）
outbox_count     = 3
duplicate_attempts = 0
```

状态日志完整：

```text
CREATED -> WAITING (MANUAL)
WAITING -> DISPATCHED
DISPATCHED -> RUNNING (attempt=0)
RUNNING -> WAITING_RETRY (nextAttempt=1)
WAITING_RETRY -> WAITING (retry dispatch, attempt=1)
WAITING -> RUNNING (attempt=1)
RUNNING -> WAITING_RETRY (nextAttempt=2)
WAITING_RETRY -> WAITING (retry dispatch, attempt=2)
WAITING -> RUNNING (attempt=2)
RUNNING -> FAILED
```

### 8.3 超时恢复（实际运行）

说明：第一次测试时环境中存在一个 IntelliJ 启动的 `worker-local`（默认端口 8082），它抢先消费了超时任务，并由 Worker 本地超时处理，未触发 Scheduler 恢复扫描。因此改用受控的 RUNNING 执行记录重新验证恢复扫描。

模拟两条 RUNNING 执行，deadline 已过期，Scheduler 配置：

```text
--taskflow.recovery.grace-seconds=2
--taskflow.recovery.scan-interval-ms=1000
```

结果：

| executionId | 结果 |
|-------------|------|
| `sim-recovery-timeout-001`（maxRetry=0） | TIMEOUT，duration_ms=19182，error=`execution timeout, deadline=..., worker=simulated-worker` |
| `sim-recovery-retry-001`（maxRetry=1） | WAITING_RETRY，retry_count=1，next_retry_time=+1h |

状态日志：

```text
RUNNING -> TIMEOUT (recovery), deadline=..., worker=simulated-worker
TIMEOUT -> WAITING_RETRY (recovery, nextAttempt=1, nextRetryTime=...)
```

Scheduler 日志：

```text
found 2 timed out execution(s) for recovery
recovered timed out execution without retry budget, executionId=sim-recovery-timeout-001
recovered timed out execution and scheduled retry, executionId=sim-recovery-retry-001
```

### 8.4 手动重试 API（实际运行）

原执行：`MANUAL` / FAILED / retry_count=0。

调用：

```http
POST /api/executions/471f24ed-b5ce-4fba-8c91-2fca5ae85740/retry
```

结果：

```text
新 executionId = 613e0c48-b63c-4aab-9141-00bacf0345e1
trigger_type   = MANUAL_RETRY
parent         = 471f24ed-b5ce-4fba-8c91-2fca5ae85740
execute_status = FAILED（handler 再次失败）
retry_count    = 0（新执行重新计数）
worker_id      = worker-02
outbox         = attempt=0 PUBLISHED
```

状态日志包含 `CREATED -> WAITING (MANUAL_RETRY, parentExecutionId=...)`。

### 8.5 查询 API（实际运行）

| API | 结果 |
|-----|------|
| `GET /api/executions?page=1&size=5&executeStatus=FAILED` | `total=3`，返回执行列表 |
| `GET /api/executions/{executionId}` | 返回完整执行详情 |
| `GET /api/executions/{executionId}/logs?limit=100` | 返回 STATE + EXECUTION 日志 |
| `GET /api/workers` | 返回 worker-01、worker-02、worker-local 三个节点及状态 |

### 8.6 环境清理

- 测试产生的 job_info / job_execution / job_outbox / job_log 已清理。
- Rabbit 队列 messages=0。
- 应用进程已停止（除用户自行在 IntelliJ 中运行的 `worker-local`，未擅自终止）。
- 基础设施容器保持 healthy。

> **注意**：本机当前有一个 IntelliJ 启动的 `task-worker`，默认端口 8082，`workerId=worker-local`。它会在集成测试中抢先消费任务。运行自动化/多 Worker 验证前，请先停止该 IDE 实例：
>
> ```powershell
> Stop-Process -Id <对应PID>
> ```
>
> 或在 IntelliJ 中停止对应 Run Configuration。

---

## 9. 常见问题排查

### 9.1 WAITING_RETRY 一直不重新执行

检查：

1. Scheduler 是否运行。
2. `next_retry_time` 是否已到期。
3. `taskflow.retry.scan-interval-ms` 是否合理。
4. Scheduler 日志是否有 `retry dispatch` / 异常。
5. Outbox 是否生成（`attempt_no` 递增）。

### 9.2 超时执行没有被恢复

检查：

1. `deadline_time` 是否真的早于 `NOW() - graceSeconds`。
2. Scheduler 的 `taskflow.recovery.scan-interval-ms` 与 `grace-seconds`。
3. 状态是否仍是 WAITING/DISPATCHED/RUNNING。
4. 是否有 Worker 仍在上报结果（CAS 会让先到者获胜）。
5. 注意：Redis 心跳消失不会直接触发恢复。

### 9.3 手动重试返回 409

- 只有 FAILED / TIMEOUT 可以手动重试。
- SUCCESS / RUNNING / WAITING_RETRY 等状态返回 409。
- 等待执行进入终态后再重试。

### 9.4 查询结果为空

- 默认只查最近 7 天；更早的数据需传 `startTime/endTime`。
- 时间参数使用 ISO-8601：`2026-12-11T00:00:00`。
- 检查 `jobId` / `executeStatus` 过滤条件。
- 执行记录没有逻辑删除，但任务删除不影响历史执行查询。

### 9.5 自动重试产生重复 Outbox

正常情况下不会：

- 检查 `uk_execution_attempt(execution_id,event_type,attempt_no)` 是否被删除。
- 检查是否绕过 `casRetryDispatch` 直接改状态。
- 检查是否有旧版本 Scheduler 在运行。

### 9.6 集成测试被 IDE 进程干扰

- 本机 IntelliJ 可能运行着 admin/scheduler/worker，默认端口 8080/8081/8082。
- 这些实例会连接同一个数据库并消费消息。
- 运行自动化测试前先停止 IDE 实例，或给测试实例使用不同 `WORKER_ID` 并确保只启动预期数量。

---

## 10. 维护指南

### 10.1 调整重试节奏

- `retryIntervalSeconds` / `maxRetryIntervalSeconds` 是每个任务的快照配置。
- 退避公式：`min(Tmax, T0 * 2^(n-1)) * (1 ± 20%)`。
- `maxRetry` 表示首次执行之外的最大重试次数。
- 修改任务配置只影响新执行/新快照；已进入 WAITING_RETRY 的执行使用其快照。

### 10.2 调整恢复 grace

- `graceSeconds` 必须覆盖“结果落库 + ACK”的尾部时间。
- 太小会误判正常任务超时；太大会延长故障恢复时间。
- 建议 `grace >= 1~2 * 最长正常收尾时间`，并监控 TIMEOUT 比例。

### 10.3 手动重试语义

- 新执行的 `retry_count` 从 0 开始，重新拥有完整预算。
- 使用原执行快照；如果业务配置已变更，需要先更新任务再手动“立即执行”，或等待后续提供“按当前配置重试”选项。
- `parent_execution_id` 用于审计链；不要删除原执行记录。

### 10.4 查询性能

- 执行分页默认 7 天，利用 `idx_create_time`。
- 任务维度查询利用 `idx_job_id_id`。
- 日志查询利用 `idx_execution_id_id`；limit 最大 5000。
- 数据量增长后考虑归档/清理 `job_execution` / `job_log`。

### 10.5 状态修改原则

- 所有状态变更必须带旧状态/attempt 条件。
- 不要用无条件 UPDATE 修改 WAITING_RETRY/RUNNING。
- 重试派发与恢复都依赖 CAS；修改 SQL 时保留：
  - `execute_status`
  - `retry_count`
  - `deadline_time` / `next_retry_time`
  条件。

### 10.6 新增查询 API

- Controller 只调用 Service，不直接操作 Mapper。
- 时间范围必须有默认上限，避免全表扫描。
- VO 与 Entity 分离。
- 返回统一 `R`/`PageResult`。

---

## 11. 明确未实现与下一阶段

### 11.1 未实现

- Dashboard 概览/趋势接口。
- Vue 管理后台页面（任务、执行、日志、节点、监控）。
- DLQ 管理页面/自动重放。
- 认证授权。
- 数据归档与清理任务。

### 11.2 建议下一阶段

1. Dashboard 统计 API（任务数、启用数、成功/失败、在线 Worker、趋势）。
2. 执行/日志/Worker 页面的 Vue 实现。
3. DLQ 查看与人工重放。
4. 集成测试：多 Scheduler 重试、Worker 宕机恢复、同 executionId 重复消息。
5. 性能测试与数据清理。

---

## 12. 附录

### 12.1 常用 API

```bash
# 执行分页
curl 'http://localhost:8080/api/executions?page=1&size=10&executeStatus=FAILED'

# 带时间范围
curl 'http://localhost:8080/api/executions?startTime=2026-12-11T00:00:00&endTime=2026-12-11T23:59:59'

# 执行详情
curl 'http://localhost:8080/api/executions/<executionId>'

# 执行日志
curl 'http://localhost:8080/api/executions/<executionId>/logs?limit=200'

# 手动重试
curl -X POST 'http://localhost:8080/api/executions/<executionId>/retry'

# Worker 列表
curl 'http://localhost:8080/api/workers'
```

### 12.2 常用 SQL

```sql
-- WAITING_RETRY 队列
SELECT execution_id, retry_count, max_retry, next_retry_time, error_message
FROM job_execution
WHERE execute_status='WAITING_RETRY'
ORDER BY next_retry_time;

-- 已超时但尚未恢复
SELECT execution_id, execute_status, worker_id, deadline_time
FROM job_execution
WHERE execute_status IN ('WAITING','DISPATCHED','RUNNING')
  AND deadline_time < NOW(3);

-- 自动重试产生的 Outbox
SELECT execution_id, attempt_no, publish_status, retry_count, last_error
FROM job_outbox
WHERE execution_id='<id>'
ORDER BY attempt_no;

-- 手动重试链
SELECT execution_id, trigger_type, parent_execution_id, execute_status,
       retry_count, create_time
FROM job_execution
WHERE execution_id='<id>' OR parent_execution_id='<id>'
ORDER BY id;
```

### 12.3 本阶段新增文件

```text
task-scheduler/src/main/java/com/taskflow/scheduler/
├── retry/RetryDispatchTask.java
├── retry/RetryDispatchService.java
├── recovery/ExecutionRecoveryTask.java
├── recovery/ExecutionRecoveryService.java
└── support/DispatchMessageFactory.java

task-admin/src/main/java/com/taskflow/admin/
├── controller/ExecutionController.java
├── controller/WorkerController.java
├── service/ExecutionService.java
├── service/impl/ExecutionServiceImpl.java
├── service/WorkerService.java
├── service/impl/WorkerServiceImpl.java
├── support/ManualExecutionLauncher.java
├── support/ExecutionConverter.java
└── vo/ExecutionVO.java, ExecutionLogVO.java, WorkerVO.java

task-dao/src/main/resources/mapper/JobLogMapper.xml
```
