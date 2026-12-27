package com.taskflow.scheduler.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 自动重试派发扫描配置。
 */
@Data
@ConfigurationProperties(prefix = "taskflow.retry")
public class RetryProperties {

    /**
     * 两轮重试派发扫描之间的固定延迟（毫秒）。
     */
    private long scanIntervalMs = 1000L;

    /**
     * 应用启动后首轮重试扫描的延迟（毫秒），避免与基础设施初始化竞争。
     */
    private long scanInitialDelayMs = 2000L;

    /**
     * 单轮最多处理的到期重试执行数。
     */
    private int batchSize = 200;
}
