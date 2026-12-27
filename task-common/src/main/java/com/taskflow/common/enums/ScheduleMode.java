package com.taskflow.common.enums;

/**
 * 任务的调度模式。
 *
 * <p>调度模式与 {@link JobType} 回答的是两个不同问题：
 * JobType 决定 Worker 怎样执行，ScheduleMode 决定任务何时产生执行实例。</p>
 */
public enum ScheduleMode {
    /** 按 Cron 表达式周期触发。 */
    CRON,
    /** 在 next_trigger_time 指定的时间触发一次，触发后自动停用。 */
    DELAY
}
