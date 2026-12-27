package com.taskflow.common.enums;

/**
 * 日志类型：业务执行日志 / 状态流转审计。
 */
public enum LogType {
    /** 业务执行日志：任务代码运行时的输出与异常信息。 */
    EXECUTION,
    /** 状态流转审计日志：记录状态变更前后的值与变更原因。 */
    STATE
}
