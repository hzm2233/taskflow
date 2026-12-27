# TaskFlow

分布式任务调度与执行管理平台。调度中心与执行节点分离，支持 Cron 调度、多 Scheduler 抢占、RabbitMQ 异步分发、Transactional Outbox、多 Worker 执行、失败重试、超时恢复与节点心跳。

> 当前阶段：**阶段七（DLQ 管理与最终收尾）**，核心功能已完成。
> 已完成：任务管理与调度、Outbox 投递、Worker 执行、幂等/重试/恢复、查询 API、Dashboard、Vue 管理后台、DLQ 查看/重放。
> 可选增强：登录/权限、数据归档、前端 E2E/JMeter、完整 Compose 部署复测。
> 后端 `clean verify` 12 个测试通过；前端 `npm run build` 与 `vue-tsc --noEmit` 通过；DLQ 已通过真实 RabbitMQ Management API 验证。

## 技术栈

- Java 17 / Spring Boot 3.3.4 / MyBatis-Plus 3.5.7
- MySQL 8.0 / Redis 7 / RabbitMQ 3.13 / Redisson 3.35
- Maven 多模块（含 Maven Wrapper 3.9.9）
- Vue 3 + TypeScript + Vite + Element Plus（独立前端工程）

## 模块与依赖

docker run -d `
  --name rabbitmq-new `
-p 5673:5673 `
  -p 15673:15673 `
-v backend_rabbitmq_data:/var/lib/rabbitmq `
  -e RABBITMQ_DEFAULT_USER=rabbitmq `
-e RABBITMQ_DEFAULT_PASS=rabbitmq `
rabbitmq:management

```text
taskflow-parent
├── task-common      公共响应/异常/枚举/工具                 （无内部依赖）
├── task-api         消息 DTO、JobHandler SPI、MQ 拓扑契约     → common
├── task-dao         5 张表 Entity / Mapper / MP 配置          → common
├── task-admin       管理 API、立即执行、节点状态              → common, api, dao
├── task-scheduler   扫描、CAS 抢占、Outbox、重试、恢复        → common, api, dao
└── task-worker      消费、执行引擎、心跳、幂等                → common, api, dao
taskflow-ui          独立 Vue 工程，不进入 Maven reactor
```

详细设计见 [`docs/架构设计.md`](docs/架构设计.md)。
阶段使用说明与维护手册见 [`docs/README.md`](docs/README.md)。

### 阶段文档

| 阶段 | 文档 |
|------|------|
| 第一阶段：架构设计 | [docs/架构设计.md](docs/架构设计.md) |
| 第二阶段：工程骨架与基础设施 | [docs/02-工程骨架与基础设施-使用说明.md](docs/02-工程骨架与基础设施-使用说明.md) |
| 第三阶段：任务管理与调度核心 | [docs/03-任务管理与调度核心-使用说明.md](docs/03-任务管理与调度核心-使用说明.md) |
| 第四阶段：消息投递与执行引擎 | [docs/04-消息投递与执行引擎-使用说明.md](docs/04-消息投递与执行引擎-使用说明.md) |
| 第五阶段：重试恢复与查询 API | [docs/05-重试恢复与查询API-使用说明.md](docs/05-重试恢复与查询API-使用说明.md) |
| 第六阶段：Dashboard 与 Vue 管理后台 | [docs/06-管理后台-使用说明.md](docs/06-管理后台-使用说明.md) |
| 第七阶段：DLQ 管理与最终收尾 | [docs/07-DLQ管理与最终收尾-使用说明.md](docs/07-DLQ管理与最终收尾-使用说明.md) |
| 压测前准备：监控、压测 Handler、独立环境与任务隔离 | [docs/08-压测监控与隔离环境-使用说明.md](docs/08-压测监控与隔离环境-使用说明.md) |
| 全阶段测试报告 | [docs/测试报告.md](docs/测试报告.md) |

## 已确认的关键约束

1. 自动重试复用同一个 `executionId`，`retryCount` 标识 attempt；每次 attempt 的日志写入 `job_log.attempt_no`，消息抢占时校验 `retry_count = msg.retryCount`，重复 MQ 消息不会重复执行同一次 attempt。
2. 定时触发为 `CRON`，手动触发为 `MANUAL` / `MANUAL_RETRY`；`DISABLED` 任务不会被 Cron 扫描选中，但允许显式立即执行。
3. Cron 使用 Spring `CronExpression`（6 段），调度端通过 `ZoneId` Bean 显式使用 `Asia/Shanghai`，不依赖 JVM 默认时区。

## 构建

需要 Java 17。项目自带 Maven Wrapper，无需预装 Maven。

```bash
# 完整构建（包含单元测试）
./mvnw clean verify

# 仅打包（跳过测试）
./mvnw clean package -DskipTests

# Windows CMD / PowerShell 将 ./mvnw 替换为 mvnw.cmd
```

产物：

```text
task-admin/target/task-admin-1.0.0-SNAPSHOT.jar
task-scheduler/target/task-scheduler-1.0.0-SNAPSHOT.jar
task-worker/target/task-worker-1.0.0-SNAPSHOT.jar
```

## 本地基础设施

```bash
cp .env.example .env
docker compose up -d mysql redis rabbitmq
docker compose ps
```

默认端口：MySQL `3306`、Redis `6379`、RabbitMQ `5672` / 管理台 `15672`。

如果本机 3306 已被其他 MySQL 占用，在 `.env` 中设置：

```dotenv
MYSQL_PORT=13306
```

本仓库开发机就使用了 `13306`（`.env` 已被 `.gitignore` 忽略），本地启动后端时同样需要设置 `MYSQL_PORT=13306`。

首次启动 MySQL 会自动执行 `docker/mysql/init/01-schema.sql`，创建 5 张核心表。

## 本地启动后端

先确保基础设施 healthy，然后分别启动三个应用：

```bash
export MYSQL_HOST=127.0.0.1 MYSQL_PORT=13306
export REDIS_HOST=127.0.0.1 REDIS_PASSWORD=taskflow
export RABBITMQ_HOST=127.0.0.1 RABBITMQ_USER=taskflow RABBITMQ_PASSWORD=taskflow

java -jar task-admin/target/task-admin-1.0.0-SNAPSHOT.jar
java -jar task-scheduler/target/task-scheduler-1.0.0-SNAPSHOT.jar
java -jar task-worker/target/task-worker-1.0.0-SNAPSHOT.jar --taskflow.worker.id=worker-01
```

健康检查：

```bash
curl http://localhost:8080/actuator/health   # admin
curl http://localhost:8081/actuator/health   # scheduler
curl http://localhost:8082/actuator/health   # worker
```

## 前端开发

```bash
cd taskflow-ui
npm install
npm run dev          # http://localhost:5173，/api 代理到 http://localhost:8080
npm run type-check
npm run build        # 产物 taskflow-ui/dist
```

> 开发代理目标在 `taskflow-ui/vite.config.ts`；生产由 Nginx 将 `/api/` 反代到 `task-admin:8080`。

## Docker Compose 全量部署

```bash
docker compose up -d --build
```

服务端口：

| 服务 | 端口 |
|------|------|
| task-admin | 8080 |
| task-scheduler | 8081（仅容器内暴露，可 `--scale`） |
| task-worker-01/02/03 | 8082 / 8083 / 8084（仅容器内暴露） |
| task-ui | 8090 |
| RabbitMQ 管理台 | 15672 |

多 Scheduler 并发验证：

```bash
docker compose up -d --scale task-scheduler=2
```

> 说明：阶段二已验证 Compose 配置、基础设施健康、三应用启动、MySQL 建表与 Rabbit 拓扑。
> 阶段三已验证任务 CRUD/启停/立即执行、双 Scheduler 并发抢占、执行/Outbox/状态日志落库。
> 阶段四已验证 Outbox 投递、双 Worker 消费执行、重复消息幂等、失败/不可重试/超时、心跳与节点离线检查、RabbitMQ 宕机恢复。
> 阶段五已验证自动重试（attempt 0/1/2、无重复 Outbox）、超时恢复扫描、手动重试父子链、执行/日志/Worker 查询 API。
> 阶段六已验证 Dashboard 聚合接口、前端 `npm run build` 与类型检查。
> 阶段七已验证 DLQ 查看/重放（真实 RabbitMQ Management API）、12 个单元测试、完整注释、前后端构建，以及 4 个 Docker 镜像构建与全栈启动（admin/scheduler/3 workers/UI）。
> 本次全栈验证使用 `ADMIN_PORT=18080` 避开宿主机 IDE admin 占用的 8080；容器内部仍为 8080。
> 建议在停止 IDE 实例的干净环境复测“真实 Worker 宕机 kill”和“仅容器 Worker 消费”。

## 当前目录

```text
TaskFlow/
├── pom.xml                 # 父 POM
├── mvnw / mvnw.cmd         # Maven Wrapper
├── docker-compose.yml
├── .env.example
├── docker/
│   ├── backend.Dockerfile
│   └── mysql/init/01-schema.sql
├── task-common/
├── task-api/
├── task-dao/
├── task-admin/
├── task-scheduler/
├── task-worker/
├── taskflow-ui/
└── docs/
    ├── README.md
    ├── 架构设计.md
    ├── 02-工程骨架与基础设施-使用说明.md
    ├── 03-任务管理与调度核心-使用说明.md
    ├── 04-消息投递与执行引擎-使用说明.md
    ├── 05-重试恢复与查询API-使用说明.md
    ├── 06-管理后台-使用说明.md
    ├── 07-DLQ管理与最终收尾-使用说明.md
    └── 测试报告.md
```
