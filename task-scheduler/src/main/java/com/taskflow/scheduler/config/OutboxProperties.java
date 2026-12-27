package com.taskflow.scheduler.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Outbox Publisher 配置。
 */
@Data
@ConfigurationProperties(prefix = "taskflow.outbox")
public class OutboxProperties {

    /**
     * 维护时可临时关闭发布，不影响已生成的 PENDING 记录。
     */
    private boolean enabled = true;

    /**
     * 两轮发布扫描之间的固定延迟（毫秒）：上一轮执行结束后再等待该时长。
     */
    private long pollIntervalMs = 1000L;

    /**
     * 应用启动后首轮发布扫描的延迟（毫秒），避免与数据库/RabbitMQ 初始化竞争。
     */
    private long initialDelayMs = 2000L;

    /**
     * 单轮最多扫描的 Outbox 记录数，防止一次处理过多导致事务/网络压力过大。
     */
    private int batchSize = 100;

    /**
     * SENDING 租约时长，过期后可被任意 Scheduler 重新抢占。
     */
    private int leaseSeconds = 60;

    /**
     * 等待 Broker Publisher Confirm 的超时时间（毫秒）；超时按发送失败处理。
     */
    private int confirmTimeoutMs = 3000;

    /**
     * 发布失败的最大重试次数；达到上限后 Outbox 置为 FAILED，等待人工排查。
     */
    private int maxRetry = 10;

    /**
     * 指数退避的基准间隔（秒），实际延迟随重试次数指数增长。
     */
    private long baseBackoffSeconds = 5L;

    /**
     * 指数退避的延迟上限（秒），避免重试间隔无限增长。
     */
    private long maxBackoffSeconds = 300L;
}
