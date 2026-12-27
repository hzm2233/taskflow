-- ============================================================
-- TaskFlow 压测监控、任务组隔离升级脚本
-- 执行库：taskflow
-- 说明：可重复执行前请先用 information_schema 检查 job_group 是否已存在
-- ============================================================

USE `taskflow`;

-- 1. 执行快照保存任务组。历史记录统一回填 DEFAULT，重试时沿用原任务组。
ALTER TABLE `job_execution`
    ADD COLUMN `job_group` VARCHAR(64) NOT NULL DEFAULT 'DEFAULT'
        COMMENT '触发时任务组快照，用于队列隔离' AFTER `job_id`,
    ADD KEY `idx_job_group_status` (`job_group`, `execute_status`);

-- 2. 帮助压测结果统计和后续清理。
ALTER TABLE `job_info`
    ADD KEY `idx_job_group_deleted` (`job_group`, `deleted`);

-- 3. job_outbox 已有 idx_publish_scan；本轮无需修改表结构。
-- 4. Prometheus 指标和压测 Handler 由应用代码提供，不需要额外数据库表。
