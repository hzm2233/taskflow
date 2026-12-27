package com.taskflow.worker.handler.loadtest;

import com.taskflow.api.spi.JobContext;
import com.taskflow.api.spi.JobHandler;
import com.taskflow.api.spi.TaskHandler;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

/**
 * 压测耗时 Handler：按 sleepMs 模拟正常慢任务，用于观察并发和排队。
 */
@TaskHandler("loadSleepHandler")
@ConditionalOnProperty(name = "taskflow.loadtest.enabled", havingValue = "true")
public class LoadSleepHandler implements JobHandler {

    @Override
    public void execute(JobContext context) throws InterruptedException {
        // 默认睡眠 1 秒；上限 1 小时，避免误配置堵塞线程池。
        long sleepMs = LoadtestSupport.boundedLong(
                context, "sleepMs", 1000L, 0L, 3_600_000L);
        context.getLogger().info("loadtest sleep start, sleepMs=" + sleepMs);
        try {
            Thread.sleep(sleepMs);
        } catch (InterruptedException e) {
            // 引擎超时会 cancel(true)，恢复中断标记后向上抛出，避免假装执行成功。
            Thread.currentThread().interrupt();
            throw e;
        }
        context.getLogger().info("loadtest sleep finish, sleepMs=" + sleepMs);
    }
}
