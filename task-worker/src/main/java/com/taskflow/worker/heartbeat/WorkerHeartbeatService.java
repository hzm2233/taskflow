package com.taskflow.worker.heartbeat;

import com.taskflow.api.worker.WorkerHeartbeatPayload;
import com.taskflow.common.constant.TaskFlowConstants;
import com.taskflow.common.util.JsonUtils;
import com.taskflow.dao.mapper.WorkerNodeMapper;
import com.taskflow.worker.config.WorkerProperties;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RBucket;
import org.redisson.api.RedissonClient;
import org.redisson.client.codec.StringCodec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.time.ZoneId;

/**
 * Worker 注册与心跳。
 *
 * <p>Redis Key 是存活参考：worker:heartbeat:{workerId}，TTL 30s，10s 刷新。
 * DB worker_node 保存持久信息；心跳失效不直接判定执行失败。</p>
 */
@Slf4j
@Service
public class WorkerHeartbeatService {

    /** 节点 Mapper：upsert 在线状态、停机时置 OFFLINE。 */
    private final WorkerNodeMapper workerNodeMapper;
    /** Redisson 客户端：维护心跳 Key。 */
    private final RedissonClient redissonClient;
    /** Worker 身份与心跳配置。 */
    private final WorkerProperties properties;
    /** 本实例 HTTP 端口，写入节点信息。 */
    private final int port;
    /** 本实例注册 IP，构造时解析一次。 */
    private final String ip;
    /** 进程启动时间，写入心跳 payload。 */
    private final OffsetDateTime startTime;

    /**
     * 构造心跳服务：解析注册 IP 并记录启动时间。
     *
     * @param workerNodeMapper 节点 Mapper
     * @param redissonClient   Redisson 客户端
     * @param properties       Worker 配置
     * @param workerZoneId     Worker 时区
     * @param port             本实例端口，默认 8082
     */
    public WorkerHeartbeatService(WorkerNodeMapper workerNodeMapper,
                                  RedissonClient redissonClient,
                                  WorkerProperties properties,
                                  ZoneId workerZoneId,
                                  @Value("${server.port:8082}") int port) {
        this.workerNodeMapper = workerNodeMapper;
        this.redissonClient = redissonClient;
        this.properties = properties;
        this.port = port;
        // IP 只解析一次，避免每次心跳都做网络探测。
        this.ip = resolveIp(properties);
        this.startTime = OffsetDateTime.now(workerZoneId);
    }

    /**
     * 应用就绪后立即注册：写 DB worker_node + 写 Redis 心跳 Key。
     */
    @EventListener(ApplicationReadyEvent.class)
    public void register() {
        // 启动时同步完成一次心跳，确保节点马上对调度端可见。
        beat();
        log.info("worker registered, workerId={}, ip={}, port={}",
                properties.getId(), ip, port);
    }

    /**
     * 定时心跳：每 10s 刷新一次，TTL 30s，允许连续丢失两次。
     */
    @Scheduled(
            fixedDelayString = "${taskflow.worker.heartbeat-interval-ms:10000}",
            initialDelayString = "${taskflow.worker.heartbeat-initial-delay-ms:2000}"
    )
    public void heartbeat() {
        beat();
    }

    /**
     * 优雅停机：删除 Redis Key 并把 DB 状态置 OFFLINE。
     * 崩溃停机时 Redis Key 由 TTL 过期，DB 状态由 Admin 检查器修正。
     */
    @PreDestroy
    public void shutdown() {
        String workerId = properties.getId();
        try {
            // 删除心跳 Key，节点立即从存活列表消失，无需等待 TTL。
            redissonClient.getBucket(heartbeatKey(workerId), StringCodec.INSTANCE).delete();
        } catch (Exception e) {
            log.warn("failed to delete worker heartbeat key, workerId={}", workerId, e);
        }
        try {
            // DB 标记为 OFFLINE，保留历史节点信息供审计。
            workerNodeMapper.markOffline(workerId);
        } catch (Exception e) {
            log.warn("failed to mark worker offline, workerId={}", workerId, e);
        }
        log.info("worker offline, workerId={}", workerId);
    }

    /**
     * 单次心跳：DB upsert + Redis SET EX。
     */
    private void beat() {
        String workerId = properties.getId();
        try {
            // 1. 持久化节点信息与最后心跳时间，首次插入 register_time。
            workerNodeMapper.upsertOnline(workerId, ip, port);

            // 2. Redis 心跳值包含节点身份、启动时间与最近心跳时间。
            WorkerHeartbeatPayload payload = WorkerHeartbeatPayload.builder()
                    .workerId(workerId)
                    .ip(ip)
                    .port(port)
                    .startTime(startTime)
                    .lastBeatAt(System.currentTimeMillis())
                    .build();

            // 3. TTL 由配置控制；Key 过期即视为节点失联（仅用于状态展示，不判定执行失败）。
            RBucket<String> bucket = redissonClient.getBucket(
                    heartbeatKey(workerId), StringCodec.INSTANCE);
            bucket.set(JsonUtils.toJson(payload),
                    Duration.ofSeconds(properties.getHeartbeatTtlSeconds()));
            log.debug("worker heartbeat, workerId={}, ttl={}s",
                    workerId, properties.getHeartbeatTtlSeconds());
        } catch (Exception e) {
            // 心跳失败只记录日志，下一次定时任务会重试；不阻断正在执行的任务。
            log.error("worker heartbeat failed, workerId={}", workerId, e);
        }
    }

    /** 拼接心跳 Key，统一前缀便于按前缀扫描在线节点。 */
    private String heartbeatKey(String workerId) {
        return TaskFlowConstants.WORKER_HEARTBEAT_KEY_PREFIX + workerId;
    }

    /** 解析注册 IP：配置优先，未配置时探测本机地址。 */
    private String resolveIp(WorkerProperties workerProperties) {
        // 显式配置了 ip 时优先使用，去掉首尾空格。
        if (StringUtils.hasText(workerProperties.getIp())) {
            return workerProperties.getIp().trim();
        }
        try {
            // 未配置时探测本机地址。
            return InetAddress.getLocalHost().getHostAddress();
        } catch (UnknownHostException e) {
            // 探测失败降级为 unknown，不阻断 Worker 启动。
            log.warn("cannot resolve worker ip, fallback to unknown", e);
            return "unknown";
        }
    }
}
