package com.taskflow.common.enums;

/**
 * 执行触发方式。
 */
public enum TriggerType {
    /** 由 Cron 定时调度自动触发。 */
    CRON,
    /** 由延迟任务在指定时间自动触发，且只触发一次。 */
    DELAY,
    /** 人工手动触发一次执行。 */
    MANUAL,
    /** 人工对失败执行发起重试。 */
    MANUAL_RETRY
}
