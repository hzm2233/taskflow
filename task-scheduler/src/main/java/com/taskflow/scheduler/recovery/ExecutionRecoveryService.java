package com.taskflow.scheduler.recovery;

import com.taskflow.common.constant.TaskFlowConstants;
import com.taskflow.common.enums.ExecutionStatus;
import com.taskflow.common.util.BackoffUtils;
import com.taskflow.dao.entity.JobExecutionDO;
import com.taskflow.dao.mapper.JobExecutionMapper;
import com.taskflow.dao.mapper.JobLogMapper;
import com.taskflow.dao.support.JobLogFactory;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * 单个执行的超时恢复事务。
 *
 * <p>只基于 deadline_time 判断超时，不因为 Redis 心跳丢失直接判定执行失败。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ExecutionRecoveryService {

    private final JobExecutionMapper jobExecutionMapper;
    private final JobLogMapper jobLogMapper;

    /**
     * 把一条超时执行从旧状态推进到 TIMEOUT，并按预算决定是否转 WAITING_RETRY。
     *
     * <p>只使用 deadline_time 判断，不看 Redis 心跳；CAS 条件保证不会覆盖 Worker
     * 刚刚写入的 SUCCESS/FAILED。</p>
     *
     * @param execution 扫描到的超时执行快照
     * @param now       数据库当前时间，用于计算下次重试时间
     */
    @Transactional(rollbackFor = Exception.class)
    public void recover(JobExecutionDO execution, LocalDateTime now) {
        // 当前 attempt 与预算来自执行快照。
        int attempt = execution.getRetryCount() == null ? 0 : execution.getRetryCount();
        int maxRetry = execution.getMaxRetry() == null ? 0 : execution.getMaxRetry();
        String status = execution.getExecuteStatus();
        String error = buildRecoveryError(execution);

        // 1. 旧状态 -> TIMEOUT。expectedStatus + attempt + deadline 条件防止并发覆盖。
        int rows = jobExecutionMapper.markTimeoutForRecovery(
                execution.getExecutionId(), status, attempt, error);
        if (rows == 0) {
            log.debug("recovery transition lost or no longer timed out, executionId={}",
                    execution.getExecutionId());
            return;
        }

        // 2. 记录恢复扫描产生的超时事实。
        jobLogMapper.insert(JobLogFactory.state(
                execution.getExecutionId(),
                execution.getJobId(),
                execution.getWorkerId(),
                attempt,
                status + " -> TIMEOUT (recovery), deadline=" + execution.getDeadlineTime()
                        + ", error=" + error));

        // 3. 有预算则进入 WAITING_RETRY，交给重试派发扫描；否则保持 TIMEOUT 终态。
        if (attempt < maxRetry) {
            int nextAttempt = attempt + 1;
            long delaySeconds = nextRetryDelay(execution, nextAttempt);
            LocalDateTime nextRetryTime = now.plusSeconds(delaySeconds);
            int retryRows = jobExecutionMapper.markRecoveryRetry(
                    execution.getExecutionId(), attempt, nextRetryTime);
            if (retryRows > 0) {
                jobLogMapper.insert(JobLogFactory.state(
                        execution.getExecutionId(),
                        execution.getJobId(),
                        execution.getWorkerId(),
                        nextAttempt,
                        "TIMEOUT -> WAITING_RETRY (recovery, nextAttempt=" + nextAttempt
                                + ", nextRetryTime=" + nextRetryTime + ")"));
                log.info("recovered timed out execution and scheduled retry, executionId={}, nextAttempt={}",
                        execution.getExecutionId(), nextAttempt);
            } else {
                log.warn("recovery retry transition not applied, executionId={}, attempt={}",
                        execution.getExecutionId(), attempt);
            }
        } else {
            log.warn("recovered timed out execution without retry budget, executionId={}, attempt={}",
                    execution.getExecutionId(), attempt);
        }
    }

    /**
     * 根据超时时的状态生成可读的恢复原因，区分“未被 Worker 领取”和“执行中断”。
     *
     * @param execution 超时执行快照
     * @return 写入 last_error/日志的错误说明
     */
    private String buildRecoveryError(JobExecutionDO execution) {
        if (ExecutionStatus.WAITING.name().equals(execution.getExecuteStatus())
                || ExecutionStatus.DISPATCHED.name().equals(execution.getExecuteStatus())) {
            return "dispatch timeout, deadline=" + execution.getDeadlineTime()
                    + ", no worker claimed the message";
        }
        return "execution timeout, deadline=" + execution.getDeadlineTime()
                + ", worker=" + execution.getWorkerId();
    }

    /**
     * 计算下一次重试的退避延迟；执行快照缺失配置时回退到系统默认值。
     *
     * @param execution   超时执行快照
     * @param nextAttempt 即将执行的重试序号
     * @return 延迟秒数
     */
    private long nextRetryDelay(JobExecutionDO execution, int nextAttempt) {
        long base = execution.getRetryIntervalSeconds() == null
                ? TaskFlowConstants.DEFAULT_RETRY_INTERVAL_SECONDS
                : execution.getRetryIntervalSeconds();
        long max = execution.getMaxRetryIntervalSeconds() == null
                ? TaskFlowConstants.DEFAULT_MAX_RETRY_INTERVAL_SECONDS
                : execution.getMaxRetryIntervalSeconds();
        return BackoffUtils.computeDelaySeconds(nextAttempt, base, max);
    }
}
