package com.taskflow.common.enums;

/**
 * 任务类型。P0 只实现 BEAN，HTTP 为后续扩展点。
 */
public enum JobType {
    /** 调用 Spring 容器内的 Bean 方法执行任务。 */
    BEAN,
    /** 通过 HTTP 请求调用外部服务执行任务，属于后续扩展点。 */
    HTTP
}
