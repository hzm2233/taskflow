package com.taskflow.worker.handler.loadtest;

import com.taskflow.api.spi.JobContext;
import com.taskflow.api.spi.JobHandler;
import com.taskflow.api.spi.TaskHandler;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

/**
 * 压测成功 Handler：只写执行日志，不访问数据库或外部服务。
 */
@TaskHandler("loadSuccessHandler")
@ConditionalOnProperty(name = "taskflow.loadtest.enabled", havingValue = "true")
public class LoadSuccessHandler implements JobHandler {

    @Override
    public void execute(JobContext context) {
        // 成功路径保持最小开销，用于测调度、RabbitMQ 与 Worker 的基础吞吐。
        context.getLogger().info("loadtest success, executionId=" + context.getExecutionId()
                + ", attempt=" + context.getRetryCount());
    }
}
