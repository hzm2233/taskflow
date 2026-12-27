package com.taskflow.common.enums;

/**
 * 任务启用状态。
 */
public enum JobStatus {
    /** 任务启用，可被调度器正常触发。 */
    ENABLED,
    /** 任务已停用，调度器跳过触发，但定义与历史记录保留。 */
    DISABLED
}
