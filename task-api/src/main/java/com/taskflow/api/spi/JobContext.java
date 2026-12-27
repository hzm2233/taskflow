package com.taskflow.api.spi;

import java.time.OffsetDateTime;
import java.util.Map;

/**
 * 任务执行上下文。Handler 只能通过该接口获取执行信息，避免依赖 Worker 内部类。
 */
public interface JobContext {

    /**
     * 获取业务执行 ID；自动重试的多个 attempt 共用同一个 ID。
     *
     * @return 执行 ID
     */
    String getExecutionId();

    /**
     * 获取任务 ID。
     *
     * @return 任务 ID
     */
    Long getJobId();

    /**
     * 获取任务名称快照。
     *
     * @return 任务名称
     */
    String getJobName();

    /**
     * 获取当前 Handler 注册名称。
     *
     * @return handler 名称
     */
    String getHandlerName();

    /**
     * 获取已解析的任务参数。
     *
     * @return 参数键值对
     */
    Map<String, Object> getParams();

    /**
     * 获取当前 attempt 序号，从 0 开始。
     *
     * @return 重试次数
     */
    int getRetryCount();

    /**
     * 获取本次执行的超时秒数。
     *
     * @return 超时秒数
     */
    int getTimeoutSeconds();

    /**
     * 获取执行该任务的 Worker 实例 ID。
     *
     * @return Worker ID
     */
    String getWorkerId();

    /**
     * 获取计划触发时间。
     *
     * @return 触发时间
     */
    OffsetDateTime getTriggerTime();

    /**
     * 获取链路追踪 ID，用于串联全链路日志。
     *
     * @return traceId
     */
    String getTraceId();

    /**
     * 获取任务日志记录器，写入 job_log 表。
     *
     * @return 日志记录器
     */
    JobLogger getLogger();
}
