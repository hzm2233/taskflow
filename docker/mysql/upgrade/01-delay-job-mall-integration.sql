-- ============================================================
-- TaskFlow 延迟任务与 Mall 接入升级脚本
-- 适用版本：已存在阶段七 5 张核心表的 TaskFlow
-- 执行库：taskflow
-- ============================================================

USE `taskflow`;

-- 1. 新增调度模式。已有任务全部是 Cron，因此默认值设为 CRON。
ALTER TABLE `job_info`
    ADD COLUMN `schedule_mode` VARCHAR(16) NOT NULL DEFAULT 'CRON'
        COMMENT 'CRON / DELAY' AFTER `job_type`;

-- 2. 新增外部系统幂等键。Cron 任务保持 NULL，MySQL 唯一索引允许多个 NULL。
ALTER TABLE `job_info`
    ADD COLUMN `idempotency_key` VARCHAR(128) NULL
        COMMENT '外部系统注册幂等键' AFTER `schedule_mode`,
    ADD UNIQUE KEY `uk_job_idempotency` (`idempotency_key`);

-- 3. 延迟任务没有 Cron 表达式，必须允许 NULL。
ALTER TABLE `job_info`
    MODIFY COLUMN `cron_expression` VARCHAR(128) NULL
        COMMENT 'Spring Cron（CRON 任务必填）';

-- 4. 历史执行记录的注释更新。字段类型不变，无需数据迁移。
ALTER TABLE `job_execution`
    MODIFY COLUMN `trigger_type` VARCHAR(16) NOT NULL DEFAULT 'CRON'
        COMMENT 'CRON / DELAY / MANUAL / MANUAL_RETRY';

-- 5. 可选：确认 Mall 所需的两个周期任务可以由 Admin 启动时自动创建。
--    Admin 会使用以下幂等键：
--      system:mall:payment-reconcile:v1
--      system:mall:daily-statistics:v1
--    如果希望手工创建，也可将 TASKFLOW_MALL_JOBS_ENABLED 设为 false 后通过管理 API 创建。
