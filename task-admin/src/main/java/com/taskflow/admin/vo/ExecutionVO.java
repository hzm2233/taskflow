package com.taskflow.admin.vo;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 执行记录视图。
 */
@Data
@Builder
public class ExecutionVO {

    /** 数据库自增主键。 */
    private Long id;

    /** 全局唯一执行 ID（UUID），幂等与 MQ 消息关联的核心键。 */
    private String executionId;

    /** 所属任务 ID。 */
    private Long jobId;

    /** 触发时任务组快照，用于区分业务执行与压测执行。 */
    private String jobGroup;

    /** 触发时任务名称快照，任务改名后历史仍可读。 */
    private String jobName;

    /** 触发时 Handler 名称快照。 */
    private String handlerName;

    /** 触发方式：CRON / MANUAL / MANUAL_RETRY。 */
    private String triggerType;

    /** 手动重试时的原执行 ID；普通执行与自动重试为 null。 */
    private String parentExecutionId;

    /** 当前 attempt 的 Worker ID。 */
    private String workerId;

    /** 执行状态：WAITING/DISPATCHED/RUNNING/WAITING_RETRY/SUCCESS/FAILED/TIMEOUT。 */
    private String executeStatus;

    /** 已消耗的重试次数，同时等于当前 attempt 序号。 */
    private Integer retryCount;

    /** 触发时最大重试次数快照（不含首次执行）。 */
    private Integer maxRetry;

    /** 触发时单次执行超时秒数快照。 */
    private Integer timeoutSeconds;

    /** 计划触发时间（Cron 周期点或手动触发时间）。 */
    private LocalDateTime scheduledTime;

    /** 当前 attempt 的开始时间。 */
    private LocalDateTime startTime;

    /** 当前 attempt 的结束时间。 */
    private LocalDateTime endTime;

    /** 当前状态的最迟处理时间：派发阶段为创建+派发超时，RUNNING 为开始+业务超时。 */
    private LocalDateTime deadlineTime;

    /** WAITING_RETRY 状态下下一次派发的时间。 */
    private LocalDateTime nextRetryTime;

    /** 当前 attempt 耗时（毫秒）。 */
    private Long durationMs;

    /** 最近一次失败或超时的原因。 */
    private String errorMessage;

    /** 创建时间。 */
    private LocalDateTime createTime;

    /** 更新时间。 */
    private LocalDateTime updateTime;
}
