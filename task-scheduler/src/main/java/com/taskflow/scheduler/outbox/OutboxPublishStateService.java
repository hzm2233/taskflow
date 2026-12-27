package com.taskflow.scheduler.outbox;

import com.taskflow.common.constant.TaskFlowConstants;
import com.taskflow.common.enums.OutboxStatus;
import com.taskflow.common.util.BackoffUtils;
import com.taskflow.dao.entity.JobExecutionDO;
import com.taskflow.dao.entity.JobOutboxDO;
import com.taskflow.dao.mapper.JobExecutionMapper;
import com.taskflow.dao.mapper.JobLogMapper;
import com.taskflow.dao.mapper.JobOutboxMapper;
import com.taskflow.dao.support.JobLogFactory;
import com.taskflow.scheduler.config.OutboxProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * Outbox 投递状态落库。
 *
 * <p>成功时在同一事务中更新 Outbox、执行状态与状态日志；失败时按退避策略回到 PENDING，
 * 超过最大次数进入 FAILED。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OutboxPublishStateService {

    private final JobOutboxMapper jobOutboxMapper;
    private final JobExecutionMapper jobExecutionMapper;
    private final JobLogMapper jobLogMapper;
    private final OutboxProperties properties;

    /**
     * 发布成功状态落库。
     *
     * <p>Outbox 更新与执行 DISPATCHED 更新在同一事务中；如果 Worker 已经先抢占为 RUNNING，
     * markDispatched 会影响 0 行，此时只更新 Outbox，不写误导性的状态日志。</p>
     *
     * @param outbox      已完成发送的 Outbox 记录
     * @param now         数据库当前时间，用作发布时间
     * @param leaseExpiry 本次发送持有的租约到期时间，用于校验归属
     */
    @Transactional(rollbackFor = Exception.class)
    public void markPublished(JobOutboxDO outbox, LocalDateTime now, LocalDateTime leaseExpiry) {
        // 1. 校验租约归属：慢实例不能覆盖已被其他实例重新抢占的 SENDING 行。
        int outboxRows = jobOutboxMapper.markPublished(outbox.getId(), now, leaseExpiry);
        if (outboxRows == 0) {
            log.warn("outbox lease lost before marking published, eventId={}", outbox.getEventId());
            return;
        }

        // 2. 查询执行快照，用于写状态日志（job_log 需要 jobId）。
        JobExecutionDO execution = jobExecutionMapper.selectByExecutionId(outbox.getExecutionId());
        if (execution == null) {
            log.warn("execution not found for published outbox, executionId={}", outbox.getExecutionId());
            return;
        }

        // 3. 只有仍是 WAITING 时才推进到 DISPATCHED；RUNNING/终态保持不变。
        int executionRows = jobExecutionMapper.markDispatched(outbox.getExecutionId(), now);
        if (executionRows > 0) {
            jobLogMapper.insert(JobLogFactory.state(
                    outbox.getExecutionId(),
                    execution.getJobId(),
                    null,
                    outbox.getAttemptNo(),
                    "WAITING -> DISPATCHED (messageId=" + outbox.getEventId() + ")"));
        }
        log.debug("outbox published, eventId={}, executionId={}, attempt={}",
                outbox.getEventId(), outbox.getExecutionId(), outbox.getAttemptNo());
    }

    /**
     * 发布失败状态落库。
     *
     * <p>未达最大次数回到 PENDING，按指数退避设置下次投递时间；
     * 达到上限置 FAILED，等待人工排查（DLQ/管理页）。</p>
     *
     * @param outbox      发送失败的 Outbox 记录
     * @param now         数据库当前时间，用作失败时间与退避基准
     * @param leaseExpiry 本次发送持有的租约到期时间，用于校验归属
     * @param error       失败原因，落库前会按列长度截断
     */
    @Transactional(rollbackFor = Exception.class)
    public void markPublishFailed(JobOutboxDO outbox, LocalDateTime now,
                                  LocalDateTime leaseExpiry, String error) {
        // 1. 计算下一轮发布次数与目标状态。
        int nextRetryCount = outbox.getRetryCount() + 1;
        boolean exhausted = nextRetryCount >= properties.getMaxRetry();
        String targetStatus = exhausted
                ? OutboxStatus.FAILED.name() : OutboxStatus.PENDING.name();

        // 2. 未耗尽时计算带抖动的指数退避；耗尽时 next_retry_time 不再有实际意义。
        LocalDateTime nextRetryTime = now;
        if (!exhausted) {
            long delaySeconds = BackoffUtils.computeDelaySeconds(
                    nextRetryCount,
                    properties.getBaseBackoffSeconds(),
                    properties.getMaxBackoffSeconds());
            nextRetryTime = now.plusSeconds(delaySeconds);
        }

        // 3. 带租约归属校验地更新；last_error 只保留数据库列可容纳的长度。
        String lastError = truncate(error);
        int rows = jobOutboxMapper.markPublishFailed(
                outbox.getId(), targetStatus, nextRetryTime, lastError, now, leaseExpiry);
        if (rows == 0) {
            log.warn("outbox lease lost before marking failed, eventId={}", outbox.getEventId());
            return;
        }

        // 4. FAILED 需要更高等级日志，便于告警/人工处理。
        if (exhausted) {
            log.error("outbox publish failed permanently, eventId={}, executionId={}, retryCount={}, error={}",
                    outbox.getEventId(), outbox.getExecutionId(), nextRetryCount, lastError);
        } else {
            log.warn("outbox publish failed, eventId={}, executionId={}, retryCount={}, nextRetryTime={}, error={}",
                    outbox.getEventId(), outbox.getExecutionId(), nextRetryCount, nextRetryTime, lastError);
        }
    }

    /**
     * 按 last_error 列的最大长度截断错误信息，避免超长值导致写入失败。
     *
     * @param error 原始异常信息，可能为 null
     * @return 可安全落库的错误文本
     */
    private String truncate(String error) {
        String value = error == null ? "unknown error" : error;
        if (value.length() <= TaskFlowConstants.MAX_OUTBOX_ERROR_LENGTH) {
            return value;
        }
        return value.substring(0, TaskFlowConstants.MAX_OUTBOX_ERROR_LENGTH);
    }
}
