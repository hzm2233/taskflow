package com.taskflow.api.spi;

import lombok.Builder;
import lombok.Getter;

import java.time.OffsetDateTime;
import java.util.Map;

/**
 * JobContext 默认实现，由 Worker 组装。
 */
// Lombok：为所有字段生成 getter，从而满足 JobContext 接口
@Getter
// Lombok：Builder 模式，Worker 按需逐项组装上下文
@Builder
public class DefaultJobContext implements JobContext {

    /** 业务执行 ID；自动重试的多个 attempt 共用同一个 ID。 */
    private final String executionId;

    /** 任务 ID。 */
    private final Long jobId;

    /** 任务名称快照，便于日志与排查。 */
    private final String jobName;

    /** Worker 端 @TaskHandler 注册的名称。 */
    private final String handlerName;

    /** 已解析的任务参数，Handler 可直接读取。 */
    private final Map<String, Object> params;

    /** 当前 attempt 序号，从 0 开始。 */
    private final int retryCount;

    /** 本次执行的超时秒数快照。 */
    private final int timeoutSeconds;

    /** 执行该任务的 Worker 实例 ID，用于定位节点。 */
    private final String workerId;

    /** 计划触发时间（Cron 周期点或手动触发时间）。 */
    private final OffsetDateTime triggerTime;

    /** 链路追踪 ID，用于串联 Scheduler/RabbitMQ/Worker 日志。 */
    private final String traceId;

    /** 任务日志记录器，日志最终写入 job_log 表。 */
    private final JobLogger logger;
}
