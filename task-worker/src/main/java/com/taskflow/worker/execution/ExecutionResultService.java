package com.taskflow.worker.execution;

import com.taskflow.common.constant.TaskFlowConstants;
import com.taskflow.common.metrics.TaskFlowMetrics;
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
import java.time.ZoneId;

/**
 * 执行结果写回。
 *
 * <p>所有 UPDATE 都带 executionId + workerId + attempt 条件，迟到结果不会覆盖新 attempt。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ExecutionResultService {

    /** 执行记录 Mapper：以 CAS 方式更新状态。 */
    private final JobExecutionMapper jobExecutionMapper;
    /** 日志 Mapper：记录状态流转审计日志。 */
    private final JobLogMapper jobLogMapper;
    /** Worker 时区：计算下一次重试时间时使用，保证与调度端一致。 */
    private final ZoneId workerZoneId;
    /** 执行结果指标：按 Handler 和终态/重试结果计数。 */
    private final TaskFlowMetrics metrics;

    /**
     * 成功结果写回。
     *
     * @param execution 执行快照
     * @param workerId  当前 Worker 标识
     * @return true=已写入；false=迟到/重复结果（CAS未命中），调用方应 ACK
     */
    @Transactional(rollbackFor = Exception.class)
    public boolean reportSuccess(JobExecutionDO execution, String workerId) {
        // 取快照中的 attempt，作为 CAS 条件的一部分。
        int attempt = attempt(execution);
        // 仅当状态为 RUNNING 且 workerId/attempt 匹配时才置 SUCCESS。
        int rows = jobExecutionMapper.markSuccess(
                execution.getExecutionId(), workerId, attempt);
        // CAS 未命中：结果迟到或已被新 attempt 覆盖，直接忽略。
        if (rows == 0) {
            logLateResult(execution, workerId, attempt);
            return false;
        }
        // 状态日志与结果更新同事务写入，保证审计完整。
        jobLogMapper.insert(JobLogFactory.state(
                execution.getExecutionId(), execution.getJobId(),
                workerId, attempt, "RUNNING -> SUCCESS"));
        metrics.recordExecution(execution.getHandlerName(), "success");
        return true;
    }

    /**
     * 失败结果写回。
     *
     * <p>不可重试或预算耗尽 -> FAILED；否则 -> WAITING_RETRY 并计算下一次重试时间。</p>
     *
     * @param execution    执行快照
     * @param workerId     当前 Worker 标识
     * @param error        导致失败的异常
     * @param nonRetryable 是否不可重试（如 Handler 缺失、参数非法）
     * @return true=已写入；false=迟到/重复结果
     */
    @Transactional(rollbackFor = Exception.class)
    public boolean reportFailure(JobExecutionDO execution,
                                 String workerId,
                                 Throwable error,
                                 boolean nonRetryable) {
        // 解析 attempt、最大重试次数与错误摘要。
        int attempt = attempt(execution);
        int maxRetry = maxRetry(execution);
        String message = formatError(error);

        // 不可重试异常，或已达到最大重试次数：直接置 FAILED 终态。
        if (nonRetryable || attempt >= maxRetry) {
            // CAS 置 FAILED，附带错误摘要；未命中说明结果迟到。
            int rows = jobExecutionMapper.markFailed(
                    execution.getExecutionId(), workerId, attempt, message);
            if (rows == 0) {
                logLateResult(execution, workerId, attempt);
                return false;
            }
            jobLogMapper.insert(JobLogFactory.state(
                    execution.getExecutionId(), execution.getJobId(),
                    workerId, attempt, "RUNNING -> FAILED, error=" + message));
            metrics.recordExecution(execution.getHandlerName(), "failed");
            log.warn("execution failed, executionId={}, attempt={}, nonRetryable={}",
                    execution.getExecutionId(), attempt, nonRetryable);
            return true;
        }

        // 仍有重试预算：递增 attempt 并按退避算法计算下一次重试时间。
        int nextAttempt = attempt + 1;
        LocalDateTime nextRetryTime = nextRetryTime(execution, nextAttempt);
        // 置 WAITING_RETRY，由调度端在 nextRetryTime 之后重新派发。
        int rows = jobExecutionMapper.markWaitingRetry(
                execution.getExecutionId(), workerId, attempt, nextRetryTime, message);
        if (rows == 0) {
            logLateResult(execution, workerId, attempt);
            return false;
        }
        jobLogMapper.insert(JobLogFactory.state(
                execution.getExecutionId(), execution.getJobId(),
                workerId, nextAttempt,
                "RUNNING -> WAITING_RETRY (nextAttempt=" + nextAttempt
                        + ", nextRetryTime=" + nextRetryTime + "), error=" + message));
        metrics.recordExecution(execution.getHandlerName(), "retry_scheduled");
        log.info("execution scheduled for retry, executionId={}, nextAttempt={}, nextRetryTime={}",
                execution.getExecutionId(), nextAttempt, nextRetryTime);
        return true;
    }

    /**
     * Worker 本地超时写回。
     *
     * <p>先写 TIMEOUT 记录事实；仍有预算时再转 WAITING_RETRY，交给 Scheduler 重试派发。</p>
     *
     * @param execution 执行快照
     * @param workerId  当前 Worker 标识
     * @return true=已写入；false=迟到/重复结果
     */
    @Transactional(rollbackFor = Exception.class)
    public boolean reportTimeout(JobExecutionDO execution, String workerId) {
        // 解析 attempt、最大重试次数与超时时长，用于生成错误摘要。
        int attempt = attempt(execution);
        int maxRetry = maxRetry(execution);
        int timeoutSeconds = timeoutSeconds(execution);
        String message = "execution timeout after " + timeoutSeconds + "s";

        // 先落 TIMEOUT 记录事实，作为审计与恢复扫描的依据。
        int rows = jobExecutionMapper.markTimeout(
                execution.getExecutionId(), workerId, attempt, message);
        if (rows == 0) {
            logLateResult(execution, workerId, attempt);
            return false;
        }
        jobLogMapper.insert(JobLogFactory.state(
                execution.getExecutionId(), execution.getJobId(),
                workerId, attempt, "RUNNING -> TIMEOUT, error=" + message));

        // 仍有重试预算：再迁移到 WAITING_RETRY，交给调度端重新派发。
        if (attempt < maxRetry) {
            int nextAttempt = attempt + 1;
            LocalDateTime nextRetryTime = nextRetryTime(execution, nextAttempt);
            // 条件更新 TIMEOUT -> WAITING_RETRY，避免与其他结果写回竞争。
            int retryRows = jobExecutionMapper.markTimeoutRetry(
                    execution.getExecutionId(), attempt, nextRetryTime);
            if (retryRows > 0) {
                jobLogMapper.insert(JobLogFactory.state(
                        execution.getExecutionId(), execution.getJobId(),
                        workerId, nextAttempt,
                        "TIMEOUT -> WAITING_RETRY (nextAttempt=" + nextAttempt
                                + ", nextRetryTime=" + nextRetryTime + ")"));
                log.info("execution timeout scheduled for retry, executionId={}, nextAttempt={}",
                        execution.getExecutionId(), nextAttempt);
                metrics.recordExecution(execution.getHandlerName(), "timeout_retry");
            } else {
                metrics.recordExecution(execution.getHandlerName(), "timeout");
                log.warn("timeout retry transition not applied, executionId={}, attempt={}",
                        execution.getExecutionId(), attempt);
            }
        } else {
            // 预算耗尽：保持 TIMEOUT 终态，不再重试。
            metrics.recordExecution(execution.getHandlerName(), "timeout");
            log.warn("execution timed out without retry budget, executionId={}, attempt={}",
                    execution.getExecutionId(), attempt);
        }
        return true;
    }

    /** 取 attempt，null 视为首次执行 0。 */
    private int attempt(JobExecutionDO execution) {
        return execution.getRetryCount() == null ? 0 : execution.getRetryCount();
    }

    /** 取最大重试次数，null 视为 0（不重试）。 */
    private int maxRetry(JobExecutionDO execution) {
        return execution.getMaxRetry() == null ? 0 : execution.getMaxRetry();
    }

    /** 取超时秒数，null 使用全局默认值。 */
    private int timeoutSeconds(JobExecutionDO execution) {
        return execution.getTimeoutSeconds() == null
                ? TaskFlowConstants.DEFAULT_TIMEOUT_SECONDS : execution.getTimeoutSeconds();
    }

    /**
     * 计算下一次重试时间：按指数退避并受上限约束，基于 Worker 时区。
     *
     * @param execution   执行快照
     * @param nextAttempt 下一次 attempt 序号
     * @return 下一次重试的本地时间
     */
    private LocalDateTime nextRetryTime(JobExecutionDO execution, int nextAttempt) {
        // 基础重试间隔，null 使用默认值。
        long base = execution.getRetryIntervalSeconds() == null
                ? TaskFlowConstants.DEFAULT_RETRY_INTERVAL_SECONDS
                : execution.getRetryIntervalSeconds();
        // 最大重试间隔上限，null 使用默认值。
        long max = execution.getMaxRetryIntervalSeconds() == null
                ? TaskFlowConstants.DEFAULT_MAX_RETRY_INTERVAL_SECONDS
                : execution.getMaxRetryIntervalSeconds();
        // 根据下一次 attempt 计算退避秒数。
        long delaySeconds = BackoffUtils.computeDelaySeconds(nextAttempt, base, max);
        // 以 Worker 时区当前时间为基准加延迟。
        return LocalDateTime.now(workerZoneId).plusSeconds(delaySeconds);
    }

    /**
     * 把异常转为可落库的错误摘要，并截断到字段允许的最大长度。
     *
     * @param error 异常，可能为 null
     * @return 错误摘要
     */
    private String formatError(Throwable error) {
        if (error == null) {
            return "unknown error";
        }
        String message = error.toString();
        // 超过列长度上限则截断，避免写库失败。
        if (message.length() > TaskFlowConstants.MAX_ERROR_MESSAGE_LENGTH) {
            return message.substring(0, TaskFlowConstants.MAX_ERROR_MESSAGE_LENGTH);
        }
        return message;
    }

    /** 记录迟到/重复结果，便于排查重复投递或超时竞态。 */
    private void logLateResult(JobExecutionDO execution, String workerId, int attempt) {
        log.warn("late or duplicate result ignored, executionId={}, workerId={}, attempt={}",
                execution.getExecutionId(), workerId, attempt);
    }
}
