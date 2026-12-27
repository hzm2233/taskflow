package com.taskflow.worker.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Worker 身份、心跳与时区配置，前缀 taskflow.worker。
 */
@Data
@ConfigurationProperties(prefix = "taskflow.worker")
public class WorkerProperties {

    /**
     * 实例唯一标识，例如 worker-01。多实例部署时必须不同。
     */
    private String id = "worker-local";

    /**
     * 注册到数据库的 IP；为空时由 Worker 启动时探测。
     */
    private String ip = "";

    /** 心跳间隔毫秒数：定时任务的 fixedDelay，默认 10s。 */
    private long heartbeatIntervalMs = 10000L;

    /** Redis 心跳 Key 的 TTL 秒数，默认 30s；过期即视为节点失联。 */
    private int heartbeatTtlSeconds = 30;

    /** Worker 计算时间使用的时区，与调度端保持一致。 */
    private String zoneId = "Asia/Shanghai";

    /**
     * 当前 Worker 监听的派发队列。
     *
     * <p>普通 Worker 使用业务队列；压测 Worker 配置为 LOADTEST 队列后，
     * 只会消费对应任务组，实现物理隔离。</p>
     */
    private String dispatchQueue = "taskflow.job.dispatch.queue";
}
