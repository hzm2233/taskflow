package com.taskflow.worker.handler.loadtest;

import com.taskflow.api.spi.JobContext;
import com.taskflow.api.spi.JobHandler;
import com.taskflow.api.spi.TaskHandler;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

/**
 * 压测持续失败 Handler：每次执行都抛异常，用于验证重试预算和 DLQ。
 */
@TaskHandler("loadAlwaysFailHandler")
@ConditionalOnProperty(name = "taskflow.loadtest.enabled", havingValue = "true")
public class LoadAlwaysFailHandler implements JobHandler {

    @Override
    public void execute(JobContext context) {
        // 每次 attempt 都失败，最终由 ResultService 按 maxRetry 写入 FAILED。
        throw new IllegalStateException(
                "loadtest always fail, attempt=" + context.getRetryCount());
    }
}
