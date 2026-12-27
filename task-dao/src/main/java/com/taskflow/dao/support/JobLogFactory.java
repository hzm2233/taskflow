package com.taskflow.dao.support;

import com.taskflow.common.constant.TaskFlowConstants;
import com.taskflow.common.enums.LogType;
import com.taskflow.dao.entity.JobLogDO;

import java.util.Objects;

/**
 * 状态流转审计日志工厂。job_log.log_type=STATE 记录所有状态变更。
 */
public final class JobLogFactory {

    /** 工具类不允许实例化。 */
    private JobLogFactory() {
    }

    /**
     * 构造一条 STATE 类型审计日志。
     *
     * @param executionId 所属执行 ID
     * @param jobId       所属任务 ID
     * @param workerId    产生该状态变更的 Worker ID；调度器写入时为 null
     * @param attemptNo   当前 attempt 序号（等于当时的 retry_count）
     * @param content     状态变更描述，例如 "WAITING -> RUNNING by worker-01 (attempt=0)"
     * @return 未落库的 STATE 审计日志
     */
    public static JobLogDO state(String executionId,
                                 Long jobId,
                                 String workerId,
                                 int attemptNo,
                                 String content) {
        // 必填参数校验：缺失会导致审计日志无法关联执行，立即失败。
        Objects.requireNonNull(executionId, "executionId 不能为空");
        Objects.requireNonNull(jobId, "jobId 不能为空");
        Objects.requireNonNull(content, "content 不能为空");

        JobLogDO log = new JobLogDO();
        log.setExecutionId(executionId); // 关联到具体执行
        log.setJobId(jobId);             // 冗余任务 ID，便于按任务聚合查询
        log.setWorkerId(workerId);       // 记录变更来源；调度器操作时允许为 null
        log.setAttemptNo(attemptNo);     // 标记该状态属于第几次 attempt
        log.setLogType(LogType.STATE.name()); // 固定 STATE，与 Handler 业务日志区分
        log.setLogLevel(TaskFlowConstants.LOG_LEVEL_INFO); // 状态审计统一使用 INFO
        log.setLogContent(content);      // 状态变更文本，便于人工追溯
        return log;
    }
}
