package com.taskflow.scheduler.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 超时与故障恢复扫描配置。
 */
@Data
@ConfigurationProperties(prefix = "taskflow.recovery")
public class RecoveryProperties {

    /**
     * 两轮超时恢复扫描之间的固定延迟（毫秒）。
     */
    private long scanIntervalMs = 5000L;

    /**
     * 应用启动后首轮恢复扫描的延迟（毫秒），避免抢在初始化完成前执行。
     */
    private long scanInitialDelayMs = 5000L;

    /**
     * 单轮最多处理的超时执行数，避免一次扫描锁住过多行。
     */
    private int batchSize = 200;

    /**
     * 在 deadline_time 之后额外等待的时间，给 Worker 留出结果落库与 ACK 的尾部时间。
     */
    private int graceSeconds = 30;
}
