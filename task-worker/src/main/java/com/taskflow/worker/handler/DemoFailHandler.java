package com.taskflow.worker.handler;

import com.taskflow.api.spi.JobContext;
import com.taskflow.api.spi.JobHandler;
import com.taskflow.api.spi.NonRetryableJobException;
import com.taskflow.api.spi.TaskHandler;

/**
 * 演示失败任务。参数 nonRetryable=true 时抛不可重试异常。
 *
 * <p>handler 名称 demoFailHandler，用于联调失败、重试与死信链路。</p>
 */
@TaskHandler("demoFailHandler")
public class DemoFailHandler implements JobHandler {

    /**
     * 固定抛出失败，用于演示失败链路。
     *
     * @param context 执行上下文
     * @throws Exception nonRetryable=true 时抛不可重试异常，否则抛可重试异常
     */
    @Override
    public void execute(JobContext context) throws Exception {
        // 记录开始日志，便于核对当前 attempt。
        context.getLogger().warn("demo fail handler start, executionId="
                + context.getExecutionId() + ", attempt=" + context.getRetryCount());

        // 参数 nonRetryable=true 时抛不可重试异常，结果直接 FAILED。
        if (Boolean.TRUE.equals(context.getParams().get("nonRetryable"))) {
            throw new NonRetryableJobException("demo non-retryable failure");
        }
        // 默认抛可重试异常，由重试预算决定是否转 WAITING_RETRY。
        throw new IllegalStateException("demo retryable failure, executionId="
                + context.getExecutionId());
    }
}
