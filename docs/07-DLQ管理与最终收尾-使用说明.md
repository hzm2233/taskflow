# TaskFlow 阶段七使用说明：DLQ 管理与最终收尾

> 文档版本：v1.0（2026-12-12）
> 对应代码阶段：第七阶段（死信队列管理 + 完整注释 + 最终构建验证）
> 相关文档：[架构设计](架构设计.md) · [阶段六](06-管理后台-使用说明.md) · [测试报告](测试报告.md)

---

## 目录

1. [本阶段交付范围](#1-本阶段交付范围)
2. [DLQ 设计](#2-dlq-设计)
3. [配置](#3-配置)
4. [API](#4-api)
5. [重放语义与风险](#5-重放语义与风险)
6. [前端页面](#6-前端页面)
7. [注释规范与核心实现说明](#7-注释规范与核心实现说明)
8. [验证记录](#8-验证记录)
9. [常见问题排查](#9-常见问题排查)
10. [维护指南](#10-维护指南)
11. [项目最终状态与剩余项](#11-项目最终状态与剩余项)
12. [附录](#12-附录)

---

## 1. 本阶段交付范围

| 内容 | 文件 |
|------|------|
| DLQ 配置 | `DlqProperties` / `DlqConfig` |
| DLQ 查看/重放 | `DlqService` / `DlqServiceImpl` / `DlqController` |
| DLQ VO | `DlqMessageVO` / `DlqReplayResultVO` |
| DLQ 单元测试 | `DlqServiceImplTest`（3 个） |
| 前端 DLQ 页面 | `DlqListView.vue` / `api/dlq.ts` |
| 完整注释 | 调度、Outbox、Worker、Admin 服务、Mapper SQL、实体、前端关键逻辑 |
| 最终验证 | 后端 `clean verify`、前端 build/type-check、真实 DLQ 重放、Docker 构建 |

---

## 2. DLQ 设计

### 2.1 为什么用 RabbitMQ Management HTTP API

- Admin 原本不参与 AMQP 业务发布，也排除了 Rabbit 自动配置；直接引入 AMQP 消费者会改变 Admin 的职责和健康依赖。
- DLQ 管理是低频运维操作，使用 15672 的 Management API 更合适：
  - 可以**只读查看**死信（`ack_requeue_true`），不消费；
  - 可以取出指定数量（`ack_requeue_false`）后重新 publish；
  - Admin 不需要维护 AMQP 连接/消费者。
- Admin 只用 `RestTemplate` 调 HTTP API，不新增 Maven 依赖（spring-web 已有）。

### 2.2 队列

- 死信队列：`taskflow.job.dead.queue`
- 死信交换机：`taskflow.job.dlx`
- 死信路由键：`job.dead`
- 正常交换机：`taskflow.job.exchange`
- 正常路由键：`job.dispatch`

### 2.3 查看

Management API：

```http
POST /api/queues/{vhost}/{queue}/get
{
  "count": 50,
  "ackmode": "ack_requeue_true",
  "encoding": "auto",
  "truncate": 50000
}
```

- `ack_requeue_true` 只查看，消息仍留在 DLQ。
- 后端把 payload 解析为 `JobDispatchMessage`，提取 messageId/executionId/jobId/handler/retryCount。
- 队列不存在（404）时返回空列表，不报 500。

### 2.4 重放

```http
POST /api/queues/{vhost}/{queue}/get
{
  "count": 1,
  "ackmode": "ack_requeue_false"
}
```

取出最早一条后：

```http
POST /api/exchanges/{vhost}/taskflow.job.exchange/publish
{
  "properties": { ...原属性, "delivery_mode": 2, "content_type": "application/json" },
  "routing_key": "job.dispatch",
  "payload": "<原始消息体>",
  "payload_encoding": "string"
}
```

- 成功：消息重新进入正常队列，Worker 按 `executionId + retryCount` 幂等处理。
- 主交换机未路由 / publish 异常：尝试发布回 `taskflow.job.dlx` / `job.dead`。
- 退回也失败：明确返回“消息可能丢失”，提示人工排查。
- 一次只重放最早一条；UI 不允许按任意行选择（Management API 不提供按消息 ID 取件）。

---

## 3. 配置

```yaml
taskflow:
  dlq:
    enabled: true
    management-url: ${RABBITMQ_MANAGEMENT_URL:http://localhost:15672}
    username: ${RABBITMQ_USER:taskflow}
    password: ${RABBITMQ_PASSWORD:taskflow}
    vhost: ${RABBITMQ_VHOST:/}
    dead-queue: taskflow.job.dead.queue
    exchange: taskflow.job.exchange
    routing-key: job.dispatch
    dead-letter-exchange: taskflow.job.dlx
    dead-routing-key: job.dead
    list-limit: 50
    connect-timeout-ms: 3000
    read-timeout-ms: 5000
```

Docker profile：

```yaml
taskflow:
  dlq:
    management-url: http://rabbitmq:15672
```

> `management-url` 是 **15672 Management 端口**，不是 5672 AMQP 端口。

---

## 4. API

### 4.1 查看死信

```http
GET /api/dlq?limit=50
```

- `limit` 1~100。
- 不消费消息。
- 队列为空/不存在返回 `data: []`。

响应示例：

```json
{
  "code": 0,
  "data": [
    {
      "messageId": "dlq-live-msg-1",
      "executionId": "dlq-live-exec-1",
      "jobId": 999999,
      "jobName": "dlq-live",
      "handlerName": "demoSuccessHandler",
      "retryCount": 0,
      "redelivered": false,
      "exchange": "taskflow.job.dlx",
      "routingKey": "job.dead",
      "payload": "{...}",
      "headers": {
        "__TypeId__": "com.taskflow.api.message.JobDispatchMessage",
        "x-event-type": "JOB_DISPATCH"
      }
    }
  ]
}
```

### 4.2 重放最早一条

```http
POST /api/dlq/replay
```

响应：

```json
{
  "code": 0,
  "data": {
    "messageId": "dlq-live-msg-1",
    "executionId": "dlq-live-exec-1",
    "replayed": true,
    "message": null
  }
}
```

异常：

| 场景 | code | HTTP |
|------|------|------|
| DLQ 为空 | 409 | 409 |
| Management API 不可达 | 500 | 500 |
| 重放失败但已退回 DLQ | 500 | 500 |
| 重放失败且退回失败 | 500 | 500 |

---

## 5. 重放语义与风险

1. **不是事务消息**：Management API 的 get(ack_requeue_false) 已经确认消息，publish 是后续独立操作。因此：
   - publish 失败时我们尽力退回 DLQ；
   - 如果退回也失败，消息可能丢失，接口会明确提示。
2. **可能重复执行**：重放的消息与正常消息一样由 Worker 按 `executionId + retryCount` 幂等处理；
   - 如果执行已 SUCCESS/FAILED/TIMEOUT，Worker 只 ACK；
   - 如果仍是 WAITING/DISPATCHED，Worker 会正常执行。
3. **每次只取最早一条**：避免批量重放导致突发流量；需要逐条操作。
4. **DLQ 中可能是非任务消息**：payload 解析失败时 VO 的业务字段为 null，payload 仍原样返回，便于排查。

---

## 6. 前端页面

路由：`/dlq`，菜单“死信队列”。

功能：

- 刷新死信列表（不消费）。
- 表格展示消息 ID/执行 ID/任务/Handler/重试次数/重新投递标记/路由键。
- “查看”打开消息原文（JSON 格式化，失败时原样展示）。
- “重放最早一条”：
  - 二次确认；
  - 调用 `POST /api/dlq/replay`；
  - 成功提示 executionId/messageId，并刷新列表。

---

## 7. 注释规范与核心实现说明

### 7.1 注释约定

- **业务方法**：类级 Javadoc + 方法级说明 + 每个关键步骤的编号注释（1/2/3...）。
- **并发/状态 SQL**：在 Mapper XML 中用 `<!-- -->` 说明每个 CAS 条件、租约、状态白名单的原因。
- **实体**：类注释 + 每个字段的 Javadoc，对应数据库语义。
- **工具类**：方法级说明，解释异常与返回值。
- **前端**：API/拦截器、页面脚本的关键分支、DLQ 重放等有注释；模板用语义化组件减少重复。
- 不为 getter/setter、简单赋值逐行加注，避免噪音。

### 7.2 已重点注释的核心链路

| 链路 | 文件 |
|------|------|
| Cron 扫描/CAS/执行生成 | `JobDueScanTask`、`JobTriggerService`、`JobInfoMapper.xml` |
| Outbox 投递 | `OutboxPublisher`、`RabbitMessageSender`、`OutboxPublishStateService`、`JobOutboxMapper.xml` |
| 自动重试 | `RetryDispatchTask`、`RetryDispatchService`、`JobExecutionMapper.xml` |
| 超时恢复 | `ExecutionRecoveryTask`、`ExecutionRecoveryService`、`JobExecutionMapper.xml` |
| Worker 消费/幂等 | `JobDispatchListener`、`ExecutionClaimService`、`ExecutionResultService` |
| 执行超时 | `JobExecutionEngine`、`TimeoutExecutor` 配置 |
| Handler 注册 | `HandlerRegistry` |
| 心跳 | `WorkerHeartbeatService`、`WorkerStatusChecker`、`WorkerNodeMapper.xml` |
| 管理 API | `JobController/JobServiceImpl`、`ExecutionController/ExecutionServiceImpl`、`DashboardController/DashboardServiceImpl`、`WorkerController/WorkerServiceImpl` |
| DLQ | `DlqController/DlqServiceImpl`、`DlqListView.vue` |
| 实体字段 | 5 个 `*DO` 的逐字段 Javadoc |
| 公共工具 | `R`、`PageResult`、`JsonUtils`、`BackoffUtils`、`CronUtils` |

### 7.3 关键实现说明（便于快速阅读源码）

1. **调度抢占**：`job_info.version` CAS，在同一事务内写 `job_execution` + `job_outbox` + `job_log`。
2. **Outbox**：`PENDING -> SENDING(租约) -> PUBLISHED`；失败按退避回 PENDING，超限 FAILED。
3. **幂等**：Worker 用 `execution_id + retry_count + status` 条件更新抢占 RUNNING；结果写回再带 `worker_id + attempt`。
4. **重试**：同一 executionId、新 Outbox attempt；重试次数耗尽 -> FAILED。
5. **恢复**：只看 `deadline_time + grace`，不因心跳丢失直接判失败。
6. **手动重试**：新 executionId，`parent_execution_id` 保留审计链。
7. **心跳**：Redis TTL 30s/刷新 10s；Admin 检查器只更新节点状态。

---

## 8. 验证记录

验证日期：2026-12-12。

### 8.1 单元测试

```bash
./mvnw -B clean verify
```

```text
CronUtilsTest        Tests run: 5
BackoffUtilsTest     Tests run: 4
DlqServiceImplTest   Tests run: 3
总计                 Tests run: 12, Failures: 0, Errors: 0
BUILD SUCCESS
```

### 8.2 DLQ 真实链路

1. 通过 Management API 向 DLX 发布测试死信：

```json
{"routed": true}
```

2. 调用 Admin 查看：

```json
{
  "messageId": "dlq-live-msg-1",
  "executionId": "dlq-live-exec-1",
  "jobId": 999999,
  "handlerName": "demoSuccessHandler",
  "retryCount": 0,
  "headers": {
    "__TypeId__": "com.taskflow.api.message.JobDispatchMessage",
    "x-event-type": "JOB_DISPATCH"
  }
}
```

3. 调用重放：

```json
{"messageId":"dlq-live-msg-1","executionId":"dlq-live-exec-1","replayed":true}
```

4. 重放后 DLQ 列表为空；主队列 `messages=0`（测试执行已存在且为 SUCCESS，Worker ACK）。
5. Admin 日志：`dlq message replayed, messageId=dlq-live-msg-1, executionId=dlq-live-exec-1`。
6. 测试执行与消息已清理。

### 8.3 前端

```bash
cd taskflow-ui
npm run type-check
npm run build
```

```text
vue-tsc 通过
vite v5.4.21 ✓ 2258 modules transformed
✓ built in 17.59s
```

### 8.4 Docker 镜像与全栈验证

镜像构建结果（实际执行 `docker compose build`）：

| 镜像 | 大小 | 结果 |
|------|------|------|
| `taskflow/task-admin:local` | 560MB | 构建成功 |
| `taskflow/task-scheduler:local` | 511MB | 构建成功 |
| `taskflow/task-worker:local` | 568MB | 构建成功 |
| `taskflow/task-ui:local` | 77MB | 构建成功 |

- 后端 Dockerfile 使用 `docker/maven-settings.xml`（阿里云镜像）+ 独立 `/root/.m2/repository` cache mount。
- 前端 Dockerfile 使用 Node 20 + Nginx，`.dockerignore` 排除 node_modules/dist。

全栈启动验证：

```text
task-admin        Up (healthy)   0.0.0.0:18080->8080/tcp
task-scheduler    Up (healthy)
task-worker-01    Up (healthy)
task-worker-02    Up (healthy)
task-worker-03    Up (healthy)
task-ui           Up             0.0.0.0:8090->80/tcp
```

> 宿主机 8080 被 IntelliJ 启动的 admin 占用，因此验证时用 `ADMIN_PORT=18080` 映射；容器内部仍是 8080，UI Nginx 代理不受影响。

验证内容：

- `GET http://localhost:18080/actuator/health` = UP。
- `GET http://localhost:8090/` 返回 UI HTML（HTTP 200）。
- `GET http://localhost:8090/api/dashboard/overview` 经 Nginx 反代成功。
- `GET http://localhost:8090/api/workers` 返回 3 个 compose worker + 1 个本机 IDE worker。
- 通过 Admin 创建 `*/10 * * * * *` 任务，等待 15s：
  - 2 条 CRON 执行 SUCCESS；
  - 2 条 Outbox PUBLISHED；
  - Dashboard `todaySuccess=2`；
  - DLQ 为空。
- 验证后已停止 compose 应用容器并清理测试数据；基础设施容器保留运行。
- 本次执行由本机 IDE 的 `worker-local` 消费（比容器 Worker 更早拿到消息），容器 Worker 均已健康注册；如需验证“仅容器 Worker 消费”，先停止 IDE worker。

---

## 9. 常见问题排查

### 9.1 DLQ 列表返回空

- DLQ 确实为空。
- `taskflow.dlq.management-url` 是否指向 15672。
- RabbitMQ 用户是否有 management 权限（默认 taskflow 是 administrator）。
- 队列名/vhost 是否正确。

### 9.2 DLQ 列表 500

查看 Admin 日志：

- 连接被拒绝：Management API 未启动/端口错。
- 401：用户名/密码错误。
- 404：队列不存在（接口会返回空列表，不应 500；若 500 检查是否走了异常分支）。
- `%2F` 被二次编码：代码使用 `URI.create` 避免该问题。

### 9.3 重放后消息又回到 DLQ

- 正常队列没有绑定，或 Worker NACK。
- 检查 Worker 日志：
  - execution 不存在 -> NACK；
  - Handler 异常 -> 按业务重试/FAILED；
  - 结果写回失败 -> NACK。
- 这不一定是 DLQ 重放失败，可能是下游处理失败。

### 9.4 重放失败提示“消息可能丢失”

- 说明主交换机 publish 和退回 DLX 都失败；
- 检查 RabbitMQ 状态、交换机/队列是否存在、Management API 权限；
- 该场景需要人工从 RabbitMQ 管理台/备份恢复。

---

## 10. 维护指南

### 10.1 DLQ 管理

- 生产环境建议限制 `/api/dlq/**` 的访问（内网/管理员）。
- 重放前先确认 execution 当前状态，避免重复业务副作用。
- 对持续进入 DLQ 的消息优先修根因（格式、绑定、Handler），而不是反复重放。

### 10.2 Management API 配置

- `management-url` 使用 15672；不要写 5672。
- Docker 内为 `http://rabbitmq:15672`，宿主机为 `http://localhost:15672`。
- 用户名/密码建议通过环境变量/Secret 注入。

### 10.3 注释维护

- 修改状态机/CAS 条件时，必须同步更新对应 SQL 注释。
- 新增状态时同步 `ExecutionStatus`、前端 `StatusTag`、文档。
- 新增核心流程时，按“类注释 + 方法注释 + 步骤编号”补充。

---

## 11. 项目最终状态与剩余项

### 11.1 已完成

- 任务管理、Cron 调度、多 Scheduler CAS 抢占。
- Transactional Outbox + RabbitMQ Confirm/Returned。
- 多 Worker 消费、执行引擎、超时、幂等。
- 自动重试、超时/失联恢复、手动重试。
- Worker 心跳、节点状态检查。
- 执行/日志/Worker/Dashboard 查询 API。
- Vue 管理后台（仪表盘、任务、执行、Worker、DLQ）。
- DLQ 查看与人工重放。
- Docker Compose、Dockerfile、Nginx。
- 12 个单元测试 + 多轮端到端验证。

### 11.2 未实现/可选增强

- 登录/权限（当前定位本地/内网演示）。
- 数据归档与保留策略。
- 前端 E2E、JMeter 压测。
- Element Plus/ECharts 按需引入（当前有 chunk 体积提示）。
- 完整的 `docker compose up --build` 端到端部署验证（受 IDE 实例/端口占用影响）。

### 11.3 建议的收尾顺序

1. 在干净环境执行 `docker compose up -d --build`。
2. 执行六项验收测试（多 Scheduler、多 Worker、重复消息、Worker 宕机、MQ 不可用、失败重试）。
3. 视需要补登录/权限与数据归档。

---

## 12. 附录

### 12.1 常用命令

```bash
# 查看死信
curl 'http://localhost:8080/api/dlq?limit=50'

# 重放最早一条
curl -X POST 'http://localhost:8080/api/dlq/replay'

# 直接向 DLX 发布测试消息
curl -u taskflow:taskflow \
  -X POST 'http://localhost:15672/api/exchanges/%2F/taskflow.job.dlx/publish' \
  -H 'Content-Type: application/json' \
  -d @test-dlq.json
```

### 12.2 本阶段新增文件

```text
task-admin/src/main/java/com/taskflow/admin/
├── config/DlqProperties.java, DlqConfig.java
├── controller/DlqController.java
├── service/DlqService.java
├── service/impl/DlqServiceImpl.java
└── vo/DlqMessageVO.java, DlqReplayResultVO.java

task-admin/src/test/java/com/taskflow/admin/service/impl/DlqServiceImplTest.java

taskflow-ui/src/
├── api/dlq.ts
└── views/DlqListView.vue

docker/maven-settings.xml
```
