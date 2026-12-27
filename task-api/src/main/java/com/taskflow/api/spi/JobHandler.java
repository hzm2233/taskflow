package com.taskflow.api.spi;

/**
 * Worker 端任务处理器。
 *
 * <p>实现类使用 {@link TaskHandler} 注解注册，handler 名称必须全局唯一。</p>
 */
public interface JobHandler {

    /**
     * 执行任务。抛出异常表示本次 attempt 失败，由 Worker 决定是否重试。
     * 抛出 {@link NonRetryableJobException} 表示不可重试。
     *
     * @param context 任务执行上下文，提供参数、重试次数、日志器等
     * @throws Exception 执行失败时抛出；普通异常可重试，NonRetryableJobException 不重试
     */
    void execute(JobContext context) throws Exception;
}
