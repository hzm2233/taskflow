package com.taskflow.worker.handler.loadtest;

import com.taskflow.api.spi.JobContext;
import com.taskflow.api.spi.JobHandler;
import com.taskflow.api.spi.TaskHandler;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

/**
 * 压测偶发失败 Handler：attempt 小于 failAttempts 时失败，之后成功。
 */
@TaskHandler("loadFlakyHandler")
@ConditionalOnProperty(name = "taskflow.loadtest.enabled", havingValue = "true")
public class LoadFlakyHandler implements JobHandler {

    @Override
    public void execute(JobContext context) {
        // failAttempts=2 表示第 0、1 次失败，第 2 次成功；默认只失败一次。
        long failAttempts = LoadtestSupport.boundedLong(
                context, "failAttempts", 1L, 0L, 100L);
        if (context.getRetryCount() < failAttempts) {
            // 普通 RuntimeException 会触发 TaskFlow 自动重试。
            throw new IllegalStateException(
                    "loadtest injected failure, attempt=" + context.getRetryCount());
        }
        context.getLogger().info("loadtest flaky recovered, attempt=" + context.getRetryCount());
    }
}
