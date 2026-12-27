package com.taskflow.worker.log;

import com.taskflow.api.spi.JobLogger;
import com.taskflow.common.enums.LogType;
import com.taskflow.dao.entity.JobLogDO;
import com.taskflow.dao.mapper.JobLogMapper;
import lombok.extern.slf4j.Slf4j;

/**
 * 将 Handler 日志写入 job_log(log_type=EXECUTION)。
 *
 * <p>日志写入失败不阻断业务执行：业务结果比日志更重要，失败仅记录到应用日志。</p>
 */
@Slf4j
public class JobLogAppender implements JobLogger {

    /** 业务日志 Mapper。 */
    private final JobLogMapper jobLogMapper;
    /** 所属执行记录 ID，日志按执行维度归档。 */
    private final String executionId;
    /** 所属任务 ID。 */
    private final Long jobId;
    /** 当前 Worker 标识。 */
    private final String workerId;
    /** 本次执行的 attempt 序号，用于区分重试轮次。 */
    private final int attemptNo;

    /**
     * 构造一次执行的日志写入器。
     *
     * @param jobLogMapper 业务日志 Mapper
     * @param executionId  执行记录 ID
     * @param jobId        任务 ID
     * @param workerId     当前 Worker 标识
     * @param attemptNo    本次执行的 attempt 序号
     */
    public JobLogAppender(JobLogMapper jobLogMapper,
                          String executionId,
                          Long jobId,
                          String workerId,
                          int attemptNo) {
        this.jobLogMapper = jobLogMapper;
        this.executionId = executionId;
        this.jobId = jobId;
        this.workerId = workerId;
        this.attemptNo = attemptNo;
    }

    /** {@inheritDoc} */
    @Override
    public void info(String message) {
        append("INFO", message);
    }

    /** {@inheritDoc} */
    @Override
    public void warn(String message) {
        append("WARN", message);
    }

    /** {@inheritDoc} */
    @Override
    public void error(String message) {
        append("ERROR", message);
    }

    /** {@inheritDoc} */
    @Override
    public void error(String message, Throwable throwable) {
        // 异常信息直接拼接到日志内容，随业务日志一起落库。
        append("ERROR", message + ": " + throwable);
    }

    /**
     * 组装并插入一条 EXECUTION 类型日志。
     *
     * @param level   日志级别
     * @param content 日志内容
     */
    private void append(String level, String content) {
        try {
            JobLogDO logEntry = new JobLogDO();
            logEntry.setExecutionId(executionId);
            logEntry.setJobId(jobId);
            logEntry.setWorkerId(workerId);
            logEntry.setAttemptNo(attemptNo);
            // 固定为执行日志，区别于调度/状态类日志。
            logEntry.setLogType(LogType.EXECUTION.name());
            logEntry.setLogLevel(level);
            logEntry.setLogContent(content);
            jobLogMapper.insert(logEntry);
        } catch (RuntimeException e) {
            // 日志落库失败只告警，不影响 Handler 执行与结果写回。
            log.warn("failed to persist job log, executionId={}, level={}, content={}",
                    executionId, level, content, e);
        }
    }
}
