package com.taskflow.dao.support;

import com.taskflow.common.constant.TaskFlowConstants;
import com.taskflow.common.enums.ExecutionStatus;
import com.taskflow.common.enums.TriggerType;
import com.taskflow.dao.entity.JobExecutionDO;
import com.taskflow.dao.entity.JobInfoDO;

import java.time.LocalDateTime;
import java.util.Objects;

/**
 * 执行实例快照工厂。Cron 触发与手动触发共用，避免两处字段映射不一致。
 */
public final class JobExecutionFactory {

    /** 工具类不允许实例化。 */
    private JobExecutionFactory() {
    }

    /**
     * 从任务定义创建一次新的执行快照。
     *
     * <p>timeout/retry/jobParams 均为快照，后续任务配置变化不影响已生成的执行。</p>
     *
     * @param job               任务定义
     * @param executionId       全局唯一执行 ID（UUID）
     * @param triggerType       触发方式：CRON / MANUAL / MANUAL_RETRY
     * @param scheduledTime     计划触发时间
     * @param deadlineTime      派发阶段截止时间（创建 + 派发超时）
     * @param parentExecutionId 手动重试时的原执行 ID，其余场景为 null
     * @return 处于 WAITING 状态的执行实例
     */
    public static JobExecutionDO create(JobInfoDO job,
                                        String executionId,
                                        TriggerType triggerType,
                                        LocalDateTime scheduledTime,
                                        LocalDateTime deadlineTime,
                                        String parentExecutionId) {
        // 必填参数校验：任一为空都说明调用方违反契约，立即失败。
        Objects.requireNonNull(job, "job 不能为空");
        Objects.requireNonNull(executionId, "executionId 不能为空");
        Objects.requireNonNull(triggerType, "triggerType 不能为空");
        Objects.requireNonNull(scheduledTime, "scheduledTime 不能为空");
        Objects.requireNonNull(deadlineTime, "deadlineTime 不能为空");

        JobExecutionDO execution = new JobExecutionDO();
        execution.setExecutionId(executionId);          // 全局唯一执行 ID，用于幂等与 MQ 关联
        execution.setJobId(job.getId());                // 关联的任务定义 ID
        // 任务组随执行快照保存，自动重试时仍路由到原队列。
        execution.setJobGroup(job.getJobGroup() == null
                ? TaskFlowConstants.DEFAULT_JOB_GROUP : job.getJobGroup());
        execution.setJobName(job.getJobName());         // 快照任务名，任务改名后历史仍可读
        execution.setHandlerName(job.getHandlerName()); // 快照 Handler 名，保证执行与配置一致
        String jobParams = job.getJobParams();
        // 参数为空时写入空 JSON 对象，避免下游反序列化 null。
        execution.setJobParams(jobParams == null || jobParams.isBlank() ? "{}" : jobParams);
        execution.setTriggerType(triggerType.name());   // 记录触发来源：CRON / MANUAL / MANUAL_RETRY
        execution.setParentExecutionId(parentExecutionId); // 手动重试指向原执行；普通执行/自动重试为 null
        execution.setExecuteStatus(ExecutionStatus.WAITING.name()); // 新执行从 WAITING 开始，等待 Outbox 派发
        execution.setRetryCount(0);                     // 新执行尚未消耗任何重试次数
        // 以下四项从任务定义快照；配置缺失时回退全局默认值。
        execution.setMaxRetry(job.getMaxRetry() == null
                ? TaskFlowConstants.DEFAULT_MAX_RETRY : job.getMaxRetry());
        execution.setTimeoutSeconds(job.getTimeoutSeconds() == null
                ? TaskFlowConstants.DEFAULT_TIMEOUT_SECONDS : job.getTimeoutSeconds());
        execution.setRetryIntervalSeconds(job.getRetryIntervalSeconds() == null
                ? TaskFlowConstants.DEFAULT_RETRY_INTERVAL_SECONDS : job.getRetryIntervalSeconds());
        execution.setMaxRetryIntervalSeconds(job.getMaxRetryIntervalSeconds() == null
                ? TaskFlowConstants.DEFAULT_MAX_RETRY_INTERVAL_SECONDS : job.getMaxRetryIntervalSeconds());
        execution.setScheduledTime(scheduledTime); // 计划触发时间（Cron 周期点或手动触发时刻）
        execution.setDeadlineTime(deadlineTime);   // 派发阶段的截止时间
        return execution;
    }

    /**
     * 基于已有执行快照创建新执行，供手动重试使用。
     *
     * <p>使用原执行的 handler/jobParams/超时/重试配置快照，retry_count 重置为 0，
     * parentExecutionId 指向原执行。</p>
     *
     * @param source            原执行实例，提供配置快照
     * @param executionId       新执行 ID
     * @param triggerType       触发方式，手动重试固定为 MANUAL_RETRY
     * @param scheduledTime     计划触发时间
     * @param deadlineTime      派发阶段截止时间
     * @param parentExecutionId 原执行 ID，用于追踪重试链路
     * @return 处于 WAITING 状态的新执行实例
     */
    public static JobExecutionDO createFromExecution(JobExecutionDO source,
                                                     String executionId,
                                                     TriggerType triggerType,
                                                     LocalDateTime scheduledTime,
                                                     LocalDateTime deadlineTime,
                                                     String parentExecutionId) {
        // 必填参数校验：任一为空都说明调用方违反契约，立即失败。
        Objects.requireNonNull(source, "source 不能为空");
        Objects.requireNonNull(executionId, "executionId 不能为空");
        Objects.requireNonNull(triggerType, "triggerType 不能为空");
        Objects.requireNonNull(scheduledTime, "scheduledTime 不能为空");
        Objects.requireNonNull(deadlineTime, "deadlineTime 不能为空");

        JobExecutionDO execution = new JobExecutionDO();
        execution.setExecutionId(executionId);          // 新执行使用新的 UUID，不复用原执行 ID
        execution.setJobId(source.getJobId());          // 沿用原执行所属任务
        // 手动重试沿用来源执行的任务组，避免压测任务误投业务队列。
        execution.setJobGroup(source.getJobGroup() == null
                ? TaskFlowConstants.DEFAULT_JOB_GROUP : source.getJobGroup());
        execution.setJobName(source.getJobName());      // 沿用原执行的任务名快照，避免读取最新配置
        execution.setHandlerName(source.getHandlerName()); // 沿用原执行的 Handler 快照
        String jobParams = source.getJobParams();
        // 参数为空时写入空 JSON 对象，避免下游反序列化 null。
        execution.setJobParams(jobParams == null || jobParams.isBlank() ? "{}" : jobParams);
        execution.setTriggerType(triggerType.name());   // 手动重试固定为 MANUAL_RETRY
        execution.setParentExecutionId(parentExecutionId); // 指回原执行，形成重试链路
        execution.setExecuteStatus(ExecutionStatus.WAITING.name()); // 新执行重新从 WAITING 开始
        execution.setRetryCount(0);                     // 手动重试重置重试计数，拥有完整重试预算
        // 以下四项沿用原执行快照；缺失时回退全局默认值。
        execution.setMaxRetry(source.getMaxRetry() == null
                ? TaskFlowConstants.DEFAULT_MAX_RETRY : source.getMaxRetry());
        execution.setTimeoutSeconds(source.getTimeoutSeconds() == null
                ? TaskFlowConstants.DEFAULT_TIMEOUT_SECONDS : source.getTimeoutSeconds());
        execution.setRetryIntervalSeconds(source.getRetryIntervalSeconds() == null
                ? TaskFlowConstants.DEFAULT_RETRY_INTERVAL_SECONDS : source.getRetryIntervalSeconds());
        execution.setMaxRetryIntervalSeconds(source.getMaxRetryIntervalSeconds() == null
                ? TaskFlowConstants.DEFAULT_MAX_RETRY_INTERVAL_SECONDS
                : source.getMaxRetryIntervalSeconds());
        execution.setScheduledTime(scheduledTime); // 新的计划触发时间
        execution.setDeadlineTime(deadlineTime);   // 新的派发截止时间
        return execution;
    }
}
