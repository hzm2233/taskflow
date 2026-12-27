package com.taskflow.admin.support;

import com.taskflow.admin.vo.ExecutionLogVO;
import com.taskflow.admin.vo.ExecutionVO;
import com.taskflow.dao.entity.JobExecutionDO;
import com.taskflow.dao.entity.JobLogDO;

/**
 * 执行记录/日志 VO 转换。
 */
public final class ExecutionConverter {

    /** 工具类不允许实例化。 */
    private ExecutionConverter() {
    }

    /**
     * job_execution Entity -> ExecutionVO。
     * 字段一一映射，不暴露 Entity 给 Controller。
     */
    public static ExecutionVO toVO(JobExecutionDO execution) {
        return ExecutionVO.builder()
                .id(execution.getId())
                .executionId(execution.getExecutionId())
                .jobId(execution.getJobId())
                .jobGroup(execution.getJobGroup())
                .jobName(execution.getJobName())
                .handlerName(execution.getHandlerName())
                .triggerType(execution.getTriggerType())
                .parentExecutionId(execution.getParentExecutionId())
                .workerId(execution.getWorkerId())
                .executeStatus(execution.getExecuteStatus())
                .retryCount(execution.getRetryCount())
                .maxRetry(execution.getMaxRetry())
                .timeoutSeconds(execution.getTimeoutSeconds())
                .scheduledTime(execution.getScheduledTime())
                .startTime(execution.getStartTime())
                .endTime(execution.getEndTime())
                .deadlineTime(execution.getDeadlineTime())
                .nextRetryTime(execution.getNextRetryTime())
                .durationMs(execution.getDurationMs())
                .errorMessage(execution.getErrorMessage())
                .createTime(execution.getCreateTime())
                .updateTime(execution.getUpdateTime())
                .build();
    }

    /**
     * job_log Entity -> ExecutionLogVO。
     * log_type/log_level 原样透传，前端按类型着色。
     */
    public static ExecutionLogVO toLogVO(JobLogDO log) {
        return ExecutionLogVO.builder()
                .id(log.getId())
                .executionId(log.getExecutionId())
                .jobId(log.getJobId())
                .workerId(log.getWorkerId())
                .attemptNo(log.getAttemptNo())
                .logType(log.getLogType())
                .logLevel(log.getLogLevel())
                .logContent(log.getLogContent())
                .createTime(log.getCreateTime())
                .build();
    }
}
