package com.taskflow.scheduler.support;

import com.taskflow.api.message.JobDispatchMessage;
import com.taskflow.api.mq.MqConstants;
import com.taskflow.common.util.JsonUtils;
import com.taskflow.common.util.UuidUtils;
import com.taskflow.dao.entity.JobExecutionDO;
import com.taskflow.dao.entity.JobOutboxDO;
import com.taskflow.dao.support.JobOutboxFactory;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Objects;

/**
 * 从执行快照构建新的派发 Outbox。Cron 触发与重试派发共用，保证消息结构一致。
 */
@Component
@RequiredArgsConstructor
public class DispatchMessageFactory {

    /** 显式调度时区，用于把 LocalDateTime 转成带偏移的 OffsetDateTime。 */
    private final ZoneId zoneId;

    /**
     * 从执行快照构建一条 PENDING 的派发 Outbox。
     *
     * <p>Cron 首次派发与自动重试共用；attempt 来自 execution.retry_count，
     * nextRetryTime 对 PENDING 表示可立即投递。</p>
     *
     * @param execution     执行快照，提供消息体所需字段
     * @param producedAt    消息生产时间（数据库时间）
     * @param nextRetryTime Outbox 可被扫描投递的时间
     * @return 待插入的 PENDING Outbox 记录
     */
    public JobOutboxDO build(JobExecutionDO execution,
                             LocalDateTime producedAt,
                             LocalDateTime nextRetryTime) {
        // 防御性校验：缺少执行快照或时间无法构建有效消息。
        Objects.requireNonNull(execution, "execution 不能为空");
        Objects.requireNonNull(producedAt, "producedAt 不能为空");
        Objects.requireNonNull(nextRetryTime, "nextRetryTime 不能为空");

        // 当前已消耗的重试次数；首次派发为 0。
        int attempt = execution.getRetryCount() == null ? 0 : execution.getRetryCount();
        // 计划触发时间缺失时退化为生产时间，保证消息字段非空。
        LocalDateTime triggerTime = execution.getScheduledTime() == null
                ? producedAt : execution.getScheduledTime();

        // 每条消息生成独立事件 ID，用于 Outbox 主键关联与发送确认。
        String eventId = UuidUtils.newUuid();
        JobDispatchMessage message = JobDispatchMessage.builder()
                .messageId(eventId)
                .executionId(execution.getExecutionId())
                .jobId(execution.getJobId())
                .jobName(execution.getJobName())
                .jobGroup(execution.getJobGroup())
                .handlerName(execution.getHandlerName())
                .jobParams(execution.getJobParams())
                .retryCount(attempt)
                .maxRetry(execution.getMaxRetry())
                .timeoutSeconds(execution.getTimeoutSeconds())
                .triggerTime(triggerTime.atZone(zoneId).toOffsetDateTime())
                .producedAt(producedAt.atZone(zoneId).toOffsetDateTime())
                .traceId(UuidUtils.newUuid())
                .build();

        // 统一落为 PENDING，等待 Outbox Publisher 扫描发送。
        return JobOutboxFactory.pendingDispatch(
                eventId,
                MqConstants.EVENT_TYPE_JOB_DISPATCH,
                execution.getExecutionId(),
                attempt,
                JsonUtils.toJson(message),
                nextRetryTime);
    }
}
