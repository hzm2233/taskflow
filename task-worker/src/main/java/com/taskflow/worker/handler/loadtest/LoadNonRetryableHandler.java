package com.taskflow.worker.handler.loadtest;

import com.taskflow.api.spi.JobContext;
import com.taskflow.api.spi.JobHandler;
import com.taskflow.api.spi.NonRetryableJobException;
import com.taskflow.api.spi.TaskHandler;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

/**
 * 压测不可重试异常 Handler：验证 Worker 不消耗重试预算、直接写 FAILED。
 */
@TaskHandler("loadNonRetryableHandler")
@ConditionalOnProperty(name = "taskflow.loadtest.enabled", havingValue = "true")
public class LoadNonRetryableHandler implements JobHandler {

    @Override
    public void execute(JobContext context) {
        // 模拟 Handler 参数错误等无法通过重试修复的问题。
        throw new NonRetryableJobException("loadtest injected non-retryable error");
    }
}
