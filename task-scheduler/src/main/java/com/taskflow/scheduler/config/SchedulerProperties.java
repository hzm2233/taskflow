package com.taskflow.scheduler.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 调度扫描配置。
 */
@Data
@ConfigurationProperties(prefix = "taskflow.scheduler")
public class SchedulerProperties {

    /**
     * 是否启用到期任务扫描。测试或维护时可临时关闭。
     */
    private boolean scanEnabled = true;

    /**
     * 两轮到期任务扫描之间的固定延迟（毫秒）。
     */
    private long scanIntervalMs = 1000L;

    /**
     * 应用启动后首次扫描的延迟，避免与基础设施初始化竞争。
     */
    private long scanInitialDelayMs = 1500L;

    /**
     * 单轮最多扫描的到期任务数，防止一次加载过多任务。
     */
    private int scanBatchSize = 200;

    /**
     * WAITING / DISPATCHED 状态的派发超时时间。
     */
    private int dispatchTimeoutSeconds = 300;

    /**
     * FIRE_ONCE：过期任务补一次后直接推进到未来；SKIP：超过阈值的过期任务直接跳过。
     */
    private String misfirePolicy = "FIRE_ONCE";

    /**
     * SKIP 策略下判定“过期过久”的阈值（秒）。
     */
    private int misfireThresholdSeconds = 60;

    /**
     * 显式时区，禁止依赖 JVM 默认时区。
     */
    private String zoneId = "Asia/Shanghai";
}
