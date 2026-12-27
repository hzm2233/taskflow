package com.taskflow.api.message;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.OffsetDateTime;

/**
 * 任务派发消息。
 *
 * <p>messageId 每条消息唯一（每次自动重试都会生成新的 Outbox 记录），
 * executionId 在同一次执行的所有 attempt 中保持不变，retryCount 标识当前 attempt。</p>
 */
// Lombok：自动生成 getter/setter、toString、equals/hashCode
@Data
// Lombok：提供链式 Builder，Scheduler 组装派发消息时使用
@Builder
// 无参构造：Worker 消费端用 Jackson 反序列化 JSON 消息时需要
@NoArgsConstructor
// 全参构造：便于测试或手动构造完整消息
@AllArgsConstructor
public class JobDispatchMessage {

    /** 消息唯一 ID，等于 Outbox event_id，每次投递都不同。 */
    private String messageId;

    /** 业务执行 ID；自动重试的多个 attempt 共享同一个 executionId。 */
    private String executionId;

    /** 任务 ID。 */
    private Long jobId;

    /** 任务名称快照，便于日志/排查。 */
    private String jobName;

    /** 任务组快照；DEFAULT 走业务队列，LOADTEST 走压测队列。 */
    private String jobGroup;

    /** Worker 端 @TaskHandler 名称。 */
    private String handlerName;

    /**
     * 任务参数 JSON 字符串，Worker 负责解析为 Map。
     */
    private String jobParams;

    /**
     * 当前 attempt 序号，从 0 开始；必须与 job_execution.retry_count 一致才能抢占。
     */
    private int retryCount;

    /** 触发时最大重试次数快照。 */
    private int maxRetry;

    /** 触发时执行超时秒数快照。 */
    private int timeoutSeconds;

    /** 计划触发时间（Cron 周期点/手动触发时间）。 */
    private OffsetDateTime triggerTime;

    /** 本次消息的生成时间。 */
    private OffsetDateTime producedAt;

    /** 链路追踪 ID，用于串联 Scheduler/RabbitMQ/Worker 日志。 */
    private String traceId;
}
