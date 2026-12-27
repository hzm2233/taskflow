package com.taskflow.api.spi;

/**
 * 任务执行日志接口，由 Worker 实现并持久化到 job_log。
 */
public interface JobLogger {

    /**
     * 记录 INFO 级别日志。
     *
     * @param message 日志内容
     */
    void info(String message);

    /**
     * 记录 WARN 级别日志。
     *
     * @param message 日志内容
     */
    void warn(String message);

    /**
     * 记录 ERROR 级别日志。
     *
     * @param message 日志内容
     */
    void error(String message);

    /**
     * 记录 ERROR 级别日志，并附带异常堆栈。
     *
     * @param message 日志内容
     * @param throwable 异常对象
     */
    void error(String message, Throwable throwable);
}
