package com.taskflow.dao.support;

import com.taskflow.common.enums.OutboxStatus;
import com.taskflow.dao.entity.JobOutboxDO;

import java.time.LocalDateTime;
import java.util.Objects;

/**
 * Outbox 记录工厂。本阶段只负责落库为 PENDING，不负责投递。
 */
public final class JobOutboxFactory {

    /** 工具类不允许实例化。 */
    private JobOutboxFactory() {
    }

    /**
     * 构造一条 PENDING 的派发 Outbox。
     *
     * <p>attemptNo 与 execution.retry_count 一致，唯一键
     * (execution_id, event_type, attempt_no) 防止同一 attempt 重复写消息。</p>
     *
     * @param eventId       消息唯一 ID（messageId）
     * @param eventType     事件类型，派发固定为 JOB_DISPATCH
     * @param executionId   所属执行 ID
     * @param attemptNo     当前 attempt 序号，与 execution.retry_count 一致
     * @param payload       完整消息体 JSON
     * @param nextRetryTime 下一次允许投递的时间
     * @return 未落库的 PENDING Outbox 记录
     */
    public static JobOutboxDO pendingDispatch(String eventId,
                                              String eventType,
                                              String executionId,
                                              int attemptNo,
                                              String payload,
                                              LocalDateTime nextRetryTime) {
        // 必填参数校验：缺失会导致消息无法投递或无法关联执行，立即失败。
        Objects.requireNonNull(eventId, "eventId 不能为空");
        Objects.requireNonNull(eventType, "eventType 不能为空");
        Objects.requireNonNull(executionId, "executionId 不能为空");
        Objects.requireNonNull(payload, "payload 不能为空");
        Objects.requireNonNull(nextRetryTime, "nextRetryTime 不能为空");

        JobOutboxDO outbox = new JobOutboxDO();
        outbox.setEventId(eventId);         // 消息唯一 ID，对应 AMQP messageId
        outbox.setEventType(eventType);     // 事件类型，参与唯一键
        outbox.setExecutionId(executionId); // 关联执行，参与唯一键
        outbox.setAttemptNo(attemptNo);     // attempt 序号，参与唯一键，防止重复写消息
        outbox.setPayload(payload);         // 完整消息体，投递时直接发送
        outbox.setPublishStatus(OutboxStatus.PENDING.name()); // 初始状态：等待扫描投递
        outbox.setRetryCount(0);            // 尚未发生发布失败或租约回收
        outbox.setNextRetryTime(nextRetryTime); // PENDING 状态下表示下次投递时间
        return outbox;
    }
}
