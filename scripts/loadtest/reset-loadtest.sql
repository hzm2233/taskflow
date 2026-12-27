-- ============================================================
-- 只清理 LOADTEST 任务，不触碰 DEFAULT 业务任务。
-- 该脚本由 reset-loadtest.ps1 在独立压测 MySQL 中执行。
-- ============================================================

USE `taskflow`;

-- 先删除依赖 execution_id 的日志和 Outbox，再删除执行记录与任务定义。
DELETE FROM `job_log`
WHERE `execution_id` IN (
    SELECT `execution_id`
    FROM `job_execution`
    WHERE `job_group` = 'LOADTEST'
);

DELETE FROM `job_outbox`
WHERE `execution_id` IN (
    SELECT `execution_id`
    FROM `job_execution`
    WHERE `job_group` = 'LOADTEST'
);

DELETE FROM `job_execution` WHERE `job_group` = 'LOADTEST';
DELETE FROM `job_info` WHERE `job_group` = 'LOADTEST';
DELETE FROM `worker_node` WHERE `worker_id` LIKE 'loadtest-%';
