-- ============================================================
-- TaskFlow schema (MySQL 8.0+)
-- 由 docker/mysql/init 挂载到 /docker-entrypoint-initdb.d
-- 仅在数据卷为空时执行
-- ============================================================
CREATE DATABASE IF NOT EXISTS `taskflow`
  DEFAULT CHARACTER SET utf8mb4
  COLLATE utf8mb4_0900_ai_ci;

USE `taskflow`;

-- ------------------------------------------------------------
-- 1. job_info 任务定义表
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `job_info` (
  `id`                         BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `job_name`                   VARCHAR(128) NOT NULL COMMENT '任务名称（展示用）',
  `job_group`                  VARCHAR(64)  NOT NULL DEFAULT 'DEFAULT' COMMENT '任务分组（预留）',
  `handler_name`               VARCHAR(128) NOT NULL COMMENT 'Worker 端 @TaskHandler 名称',
  `job_type`                   VARCHAR(16)  NOT NULL DEFAULT 'BEAN' COMMENT 'BEAN / HTTP',
  `schedule_mode`              VARCHAR(16)  NOT NULL DEFAULT 'CRON' COMMENT 'CRON / DELAY',
  `idempotency_key`            VARCHAR(128) NULL COMMENT '外部系统注册幂等键',
  `cron_expression`            VARCHAR(128) NULL COMMENT 'Spring Cron（CRON 任务必填）',
  `job_params`                 JSON         NULL COMMENT '任务参数（JSON 对象）',
  `job_status`                 VARCHAR(16)  NOT NULL DEFAULT 'DISABLED' COMMENT 'ENABLED / DISABLED',
  `timeout_seconds`            INT          NOT NULL DEFAULT 60 COMMENT '单次执行超时（秒）',
  `max_retry`                  INT          NOT NULL DEFAULT 3 COMMENT '最大重试次数（不含首次执行）',
  `retry_interval_seconds`     INT          NOT NULL DEFAULT 30 COMMENT '首次重试间隔 T0（秒）',
  `max_retry_interval_seconds` INT          NOT NULL DEFAULT 600 COMMENT '最大重试间隔 Tmax（秒）',
  `next_trigger_time`          DATETIME(3)  NULL COMMENT '下次触发时间；延迟任务为一次性执行时间',
  `description`                VARCHAR(512) NULL COMMENT '描述',
  `version`                    INT          NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
  `deleted`                    TINYINT      NOT NULL DEFAULT 0 COMMENT '0 正常 / 1 删除',
  `create_time`                DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `update_time`                DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
                                              ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_job_idempotency` (`idempotency_key`),
  KEY `idx_due_scan` (`job_status`, `deleted`, `next_trigger_time`)
) ENGINE=InnoDB
  DEFAULT CHARSET=utf8mb4
  COLLATE=utf8mb4_0900_ai_ci
  COMMENT='任务定义表';

-- ------------------------------------------------------------
-- 2. job_execution 任务执行实例表
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `job_execution` (
  `id`                         BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  `execution_id`               VARCHAR(64)  CHARACTER SET ascii COLLATE ascii_bin NOT NULL
                                            COMMENT '全局唯一执行 ID（UUID）',
  `job_id`                     BIGINT       NOT NULL COMMENT '任务 ID',
  `job_group`                  VARCHAR(64)  NOT NULL DEFAULT 'DEFAULT'
                                            COMMENT '触发时任务组快照，用于队列隔离',
  `job_name`                   VARCHAR(128) NOT NULL COMMENT '触发时快照',
  `handler_name`               VARCHAR(128) NOT NULL COMMENT '触发时快照',
  `job_params`                 JSON         NULL COMMENT '触发时参数快照',
  `trigger_type`               VARCHAR(16)  NOT NULL DEFAULT 'CRON'
                                            COMMENT 'CRON / DELAY / MANUAL / MANUAL_RETRY',
  `parent_execution_id`        VARCHAR(64)  CHARACTER SET ascii COLLATE ascii_bin NULL
                                            COMMENT '手动重试来源执行 ID',
  `worker_id`                  VARCHAR(64)  CHARACTER SET ascii COLLATE ascii_bin NULL,
  `execute_status`             VARCHAR(16)  NOT NULL DEFAULT 'WAITING'
                                            COMMENT 'WAITING/DISPATCHED/RUNNING/WAITING_RETRY/SUCCESS/FAILED/TIMEOUT',
  `retry_count`                INT          NOT NULL DEFAULT 0
                                            COMMENT '已消耗重试次数，同时等于当前 attempt',
  `max_retry`                  INT          NOT NULL COMMENT '触发时快照',
  `timeout_seconds`            INT          NOT NULL COMMENT '触发时快照',
  `retry_interval_seconds`     INT          NOT NULL COMMENT '触发时快照 T0',
  `max_retry_interval_seconds` INT          NOT NULL COMMENT '触发时快照 Tmax',
  `scheduled_time`             DATETIME(3)  NULL COMMENT '计划触发时间',
  `start_time`                 DATETIME(3)  NULL COMMENT '当前 attempt 开始时间',
  `end_time`                   DATETIME(3)  NULL COMMENT '当前 attempt 结束时间',
  `deadline_time`              DATETIME(3)  NOT NULL
                                            COMMENT '派发阶段=创建+派发超时；RUNNING=开始+业务超时',
  `next_retry_time`            DATETIME(3)  NULL COMMENT 'WAITING_RETRY 的下次派发时间',
  `duration_ms`                BIGINT       NULL COMMENT '当前 attempt 耗时（毫秒）',
  `error_message`              TEXT         NULL COMMENT '最近一次失败原因',
  `create_time`                DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `update_time`                DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
                                            ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_execution_id` (`execution_id`),
  KEY `idx_job_id_id` (`job_id`, `id`),
  KEY `idx_status_deadline` (`execute_status`, `deadline_time`),
  KEY `idx_status_retry` (`execute_status`, `next_retry_time`),
  KEY `idx_create_time` (`create_time`)
) ENGINE=InnoDB
  DEFAULT CHARSET=utf8mb4
  COLLATE=utf8mb4_0900_ai_ci
  COMMENT='任务执行实例表';

-- ------------------------------------------------------------
-- 3. job_log 执行日志表
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `job_log` (
  `id`           BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
  `execution_id` VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  `job_id`       BIGINT      NOT NULL,
  `worker_id`    VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NULL,
  `attempt_no`   INT         NOT NULL DEFAULT 0 COMMENT '写日志时的 retry_count',
  `log_type`     VARCHAR(16) NOT NULL DEFAULT 'EXECUTION' COMMENT 'EXECUTION / STATE',
  `log_level`    VARCHAR(8)  NOT NULL DEFAULT 'INFO' COMMENT 'DEBUG / INFO / WARN / ERROR',
  `log_content`  TEXT        NOT NULL,
  `create_time`  DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  KEY `idx_execution_id_id` (`execution_id`, `id`)
) ENGINE=InnoDB
  DEFAULT CHARSET=utf8mb4
  COLLATE=utf8mb4_0900_ai_ci
  COMMENT='任务执行日志表';

-- ------------------------------------------------------------
-- 4. worker_node Worker 节点表
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `worker_node` (
  `id`                  BIGINT      NOT NULL AUTO_INCREMENT COMMENT '主键',
  `worker_id`           VARCHAR(64) CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  `worker_ip`           VARCHAR(64) NOT NULL COMMENT '容器 IP 或主机名',
  `worker_port`         INT         NOT NULL COMMENT '应用端口',
  `worker_status`       VARCHAR(16) NOT NULL DEFAULT 'OFFLINE' COMMENT 'ONLINE / OFFLINE',
  `last_heartbeat_time` DATETIME(3) NULL,
  `register_time`       DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `update_time`         DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
                                   ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_worker_id` (`worker_id`)
) ENGINE=InnoDB
  DEFAULT CHARSET=utf8mb4
  COLLATE=utf8mb4_0900_ai_ci
  COMMENT='Worker 节点表';

-- ------------------------------------------------------------
-- 5. job_outbox 消息投递记录表
-- ------------------------------------------------------------
CREATE TABLE IF NOT EXISTS `job_outbox` (
  `id`              BIGINT        NOT NULL AUTO_INCREMENT COMMENT '主键',
  `event_id`        CHAR(36)      CHARACTER SET ascii COLLATE ascii_bin NOT NULL
                                  COMMENT '消息唯一 ID（messageId）',
  `event_type`      VARCHAR(32)   NOT NULL DEFAULT 'JOB_DISPATCH',
  `execution_id`    VARCHAR(64)   CHARACTER SET ascii COLLATE ascii_bin NOT NULL,
  `attempt_no`      INT           NOT NULL DEFAULT 0 COMMENT '等于 execution.retry_count',
  `payload`         JSON          NOT NULL COMMENT '完整消息体',
  `publish_status`  VARCHAR(16)   NOT NULL DEFAULT 'PENDING'
                                  COMMENT 'PENDING / SENDING / PUBLISHED / FAILED',
  `retry_count`     INT           NOT NULL DEFAULT 0 COMMENT '发布失败/租约回收次数',
  `next_retry_time` DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
                                  COMMENT 'PENDING=下次投递时间；SENDING=租约到期时间',
  `last_error`      VARCHAR(1024) NULL,
  `published_time`  DATETIME(3)   NULL,
  `create_time`     DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  `update_time`     DATETIME(3)   NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
                                  ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_event_id` (`event_id`),
  UNIQUE KEY `uk_execution_attempt` (`execution_id`, `event_type`, `attempt_no`),
  KEY `idx_publish_scan` (`publish_status`, `next_retry_time`, `id`)
) ENGINE=InnoDB
  DEFAULT CHARSET=utf8mb4
  COLLATE=utf8mb4_0900_ai_ci
  COMMENT='Outbox 消息投递记录表';
