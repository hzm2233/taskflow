package com.taskflow.admin.vo;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 延迟任务注册结果。
 */
@Data
@Builder
public class DelayJobVO {

    /** 任务 ID，Mall 可持久化用于审计与取消。 */
    private Long jobId;

    /** 任务名称。 */
    private String jobName;

    /** 计划执行时间。 */
    private LocalDateTime executeAt;

    /** 当前状态；延迟任务触发或取消后为 DISABLED。 */
    private String jobStatus;

    /** 固定为 DELAY。 */
    private String scheduleMode;

    /** true 表示本次请求命中了幂等键，返回的是之前创建的任务。 */
    private boolean idempotentReplay;
}
