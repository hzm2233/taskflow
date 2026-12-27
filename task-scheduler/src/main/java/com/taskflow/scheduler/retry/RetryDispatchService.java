package com.taskflow.scheduler.retry;

import com.taskflow.dao.entity.JobExecutionDO;
import com.taskflow.dao.entity.JobOutboxDO;
import com.taskflow.dao.mapper.JobExecutionMapper;
import com.taskflow.dao.mapper.JobLogMapper;
import com.taskflow.dao.mapper.JobOutboxMapper;
import com.taskflow.dao.support.JobLogFactory;
import com.taskflow.scheduler.config.SchedulerProperties;
import com.taskflow.scheduler.support.DispatchMessageFactory;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * 单个执行的重试派发事务。
 *
 * <p>复用同一 executionId；生成 attempt=retryCount 的新 Outbox。CAS 保证多 Scheduler 下只派发一次。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RetryDispatchService {

    private final JobExecutionMapper jobExecutionMapper;
    private final JobOutboxMapper jobOutboxMapper;
    private final JobLogMapper jobLogMapper;
    private final DispatchMessageFactory dispatchMessageFactory;
    private final SchedulerProperties schedulerProperties;

    /**
     * 为一条到期的 WAITING_RETRY 执行生成新的派发消息。
     *
     * <p>CAS 抢占、Outbox、状态日志在同一事务内，只有抢占成功者可以写 Outbox。</p>
     *
     * @param execution 到期的 WAITING_RETRY 执行快照
     * @param now       数据库当前时间，用于 CAS 与派发截止时间计算
     */
    @Transactional(rollbackFor = Exception.class)
    public void dispatch(JobExecutionDO execution, LocalDateTime now) {
        // attempt 是当前已消耗的重试次数，也是本次消息的 retryCount 与 Outbox attempt_no。
        int attempt = execution.getRetryCount() == null ? 0 : execution.getRetryCount();
        // 重试派发后重新进入 WAITING，需要重置派发超时 deadline。
        LocalDateTime dispatchDeadline = now.plusSeconds(schedulerProperties.getDispatchTimeoutSeconds());

        // CAS：WAITING_RETRY -> WAITING，多个 Scheduler 只有一个能成功。
        int rows = jobExecutionMapper.casRetryDispatch(
                execution.getExecutionId(), now, dispatchDeadline);
        if (rows == 0) {
            log.debug("retry dispatch lost or no longer due, executionId={}", execution.getExecutionId());
            return;
        }

        // 用执行快照重新组装消息；执行 ID 不变，retryCount 递增。
        JobOutboxDO outbox = dispatchMessageFactory.build(execution, now, now);
        jobOutboxMapper.insert(outbox);

        // 记录“重试等待 -> 再次等待 Worker 抢占”的状态变化。
        jobLogMapper.insert(JobLogFactory.state(
                execution.getExecutionId(),
                execution.getJobId(),
                null,
                attempt,
                "WAITING_RETRY -> WAITING (retry dispatch, attempt=" + attempt + ")"));

        log.info("retry dispatched, executionId={}, attempt={}, eventId={}",
                execution.getExecutionId(), attempt, outbox.getEventId());
    }
}
