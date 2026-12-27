package com.taskflow.admin.support;

import com.taskflow.api.message.JobDispatchMessage;
import com.taskflow.api.mq.MqConstants;
import com.taskflow.common.util.JsonUtils;
import com.taskflow.common.util.UuidUtils;
import com.taskflow.dao.entity.JobExecutionDO;
import com.taskflow.dao.entity.JobOutboxDO;
import com.taskflow.dao.mapper.JobExecutionMapper;
import com.taskflow.dao.mapper.JobLogMapper;
import com.taskflow.dao.mapper.JobOutboxMapper;
import com.taskflow.dao.support.JobLogFactory;
import com.taskflow.dao.support.JobOutboxFactory;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Objects;

/**
 * 手动触发/手动重试共用的执行装配：execution + outbox + 状态日志。
 */
@Component
@RequiredArgsConstructor
public class ManualExecutionLauncher {

    private final JobExecutionMapper jobExecutionMapper;
    private final JobOutboxMapper jobOutboxMapper;
    private final JobLogMapper jobLogMapper;
    private final ZoneId zoneId; // Cron/消息时间转换使用的显式时区

    /**
     * 在同一事务内写 execution + Outbox + 创建状态日志。
     *
     * <p>手动触发与手动重试共用，保证两处组装字段/消息完全一致。</p>
     *
     * @param stateDescription 日志中的触发说明，如 MANUAL / MANUAL_RETRY, parent=...
     */
    @Transactional(rollbackFor = Exception.class) // 三张表写入必须原子
    public void launch(JobExecutionDO execution, String stateDescription) {
        // 计划触发时间是消息时间字段的基础，必须存在
        Objects.requireNonNull(execution.getScheduledTime(), "scheduledTime 不能为空");
        // 手动触发/重试的 retry_count 均为 0，这里兜底 null
        int attempt = execution.getRetryCount() == null ? 0 : execution.getRetryCount();
        LocalDateTime triggerTime = execution.getScheduledTime();

        // 1. 先落执行记录，后续 Outbox 与日志通过 executionId 关联
        jobExecutionMapper.insert(execution);

        // 2. 生成消息唯一 ID，并组装派发消息体
        String eventId = UuidUtils.newUuid();
        JobDispatchMessage message = JobDispatchMessage.builder()
                .messageId(eventId) // 与 Outbox.event_id 一致
                .executionId(execution.getExecutionId())
                .jobId(execution.getJobId())
                .jobName(execution.getJobName()) // 使用执行快照，而非最新任务配置
                // 手动触发/重试必须沿用执行快照中的任务组，否则 LOADTEST 会误投到默认队列。
                .jobGroup(execution.getJobGroup())
                .handlerName(execution.getHandlerName())
                .jobParams(execution.getJobParams())
                .retryCount(attempt) // 本次 attempt 序号
                .maxRetry(execution.getMaxRetry())
                .timeoutSeconds(execution.getTimeoutSeconds())
                .triggerTime(triggerTime.atZone(zoneId).toOffsetDateTime()) // 带时区的触发时间
                .producedAt(triggerTime.atZone(zoneId).toOffsetDateTime()) // 生产时间
                .traceId(execution.getExecutionId()) // 用执行 ID 作为链路追踪 ID
                .build();

        // 3. 构造 PENDING Outbox，由 Scheduler 的投递器异步发 MQ
        JobOutboxDO outbox = JobOutboxFactory.pendingDispatch(
                eventId,
                MqConstants.EVENT_TYPE_JOB_DISPATCH,
                execution.getExecutionId(),
                attempt,
                JsonUtils.toJson(message), // 消息体 JSON
                triggerTime); // PENDING 状态下的下次投递时间
        jobOutboxMapper.insert(outbox);

        // 4. 写 STATE 审计日志，记录“创建 -> 等待派发”
        jobLogMapper.insert(JobLogFactory.state(
                execution.getExecutionId(),
                execution.getJobId(),
                null, // 手动触发没有 Worker，workerId 为 null
                attempt,
                "CREATED -> WAITING (" + stateDescription + "), scheduledTime=" + triggerTime));
    }
}
