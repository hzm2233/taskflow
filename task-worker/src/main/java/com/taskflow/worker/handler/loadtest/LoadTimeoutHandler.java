package com.taskflow.worker.handler.loadtest;

import com.taskflow.api.spi.JobContext;
import com.taskflow.api.spi.JobHandler;
import com.taskflow.api.spi.TaskHandler;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

/**
 * 压测超时 Handler：睡眠时间超过任务 timeoutSeconds，验证 Worker 超时控制。
 */
@TaskHandler("loadTimeoutHandler")
@ConditionalOnProperty(name = "taskflow.loadtest.enabled", havingValue = "true")
public class LoadTimeoutHandler implements JobHandler {

    @Override
    public void execute(JobContext context) throws InterruptedException {
        // 默认比任务超时多睡 2 秒，确保触发 Future.get 超时分支。
        long defaultSleepMs = (context.getTimeoutSeconds() + 2L) * 1000L;
        long sleepMs = LoadtestSupport.boundedLong(
                context, "sleepMs", defaultSleepMs, 0L, 3_700_000L);
        try {
            Thread.sleep(sleepMs);
        } catch (InterruptedException e) {
            // 超时后引擎会中断线程，正确恢复中断标记，避免线程池残留错误状态。
            Thread.currentThread().interrupt();
            throw e;
        }
    }
}
