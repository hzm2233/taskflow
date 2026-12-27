package com.taskflow.dao.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * job_execution 任务执行实例表。
 *
 * <p>一次调度产生一行；自动重试复用同一行并通过 retry_count 标识 attempt，
 * 手动重试会创建新的 execution_id。</p>
 */
@Data
@TableName("job_execution")
public class JobExecutionDO {

    /** 数据库自增主键。 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 全局唯一执行 ID（UUID），幂等与 MQ 消息关联的核心键。 */
    private String executionId;

    /** 所属任务 ID。 */
    private Long jobId;

    /** 触发时的任务组快照，用于选择派发队列和隔离 Worker。 */
    private String jobGroup;

    /** 触发时任务名称快照，任务改名后历史仍可读。 */
    private String jobName;

    /** 触发时 Handler 名称快照。 */
    private String handlerName;

    /** 触发时任务参数快照，手动重试直接复用。 */
    private String jobParams;

    /** CRON / MANUAL / MANUAL_RETRY。 */
    private String triggerType;

    /** 手动重试时的原执行 ID；普通执行/自动重试为 NULL。 */
    private String parentExecutionId;

    /** 当前 attempt 的 Worker ID。 */
    private String workerId;

    /** 执行状态机：WAITING/DISPATCHED/RUNNING/WAITING_RETRY/SUCCESS/FAILED/TIMEOUT。 */
    private String executeStatus;

    /** 已消耗的重试次数，同时等于当前 attempt 序号。 */
    private Integer retryCount;

    /** 触发时最大重试次数快照。 */
    private Integer maxRetry;

    /** 触发时超时秒数快照。 */
    private Integer timeoutSeconds;

    /** 触发时首次重试间隔快照。 */
    private Integer retryIntervalSeconds;

    /** 触发时最大重试间隔快照。 */
    private Integer maxRetryIntervalSeconds;

    /** 计划触发时间（Cron 周期点 / 手动触发时间）。 */
    private LocalDateTime scheduledTime;

    /** 当前 attempt 开始时间。 */
    private LocalDateTime startTime;

    /** 当前 attempt 结束时间。 */
    private LocalDateTime endTime;

    /**
     * 当前状态的最迟处理时间：
     * WAITING/DISPATCHED = 创建+派发超时；RUNNING = 开始+业务超时。
     */
    private LocalDateTime deadlineTime;

    /** WAITING_RETRY 的下一次派发时间。 */
    private LocalDateTime nextRetryTime;

    /** 当前 attempt 耗时（毫秒）。 */
    private Long durationMs;

    /** 最近一次失败/超时原因。 */
    private String errorMessage;

    /** 创建时间。 */
    private LocalDateTime createTime;

    /** 更新时间。 */
    private LocalDateTime updateTime;
}
