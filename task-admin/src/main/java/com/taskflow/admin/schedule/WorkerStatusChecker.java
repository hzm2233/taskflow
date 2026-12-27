package com.taskflow.admin.schedule;

import com.taskflow.common.constant.TaskFlowConstants;
import com.taskflow.common.enums.WorkerStatus;
import com.taskflow.dao.entity.WorkerNodeDO;
import com.taskflow.dao.mapper.WorkerNodeMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RedissonClient;
import org.redisson.client.codec.StringCodec;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 根据 Redis 心跳 Key 修正 worker_node 在线状态。
 *
 * <p>Redis 是存活参考；本检查器只更新节点状态，不修改任何执行记录。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WorkerStatusChecker {

    /** Worker 节点持久化 Mapper。 */
    private final WorkerNodeMapper workerNodeMapper;
    /** Redisson 客户端，用于检查心跳 Key 是否存在。 */
    private final RedissonClient redissonClient;

    /**
     * 读取 worker_node，并用 Redis 心跳修正 ONLINE/OFFLINE。
     * 这里只更新节点状态，不修改任何执行记录。
     */
    @Scheduled(
            fixedDelayString = "${taskflow.admin.worker-check-interval-ms:15000}", // 上次执行结束后间隔 15s
            initialDelayString = "${taskflow.admin.worker-check-initial-delay-ms:5000}" // 启动后延迟 5s 再执行
    )
    public void checkWorkers() {
        List<WorkerNodeDO> nodes;
        try {
            // 读取全部 Worker 节点；DB 异常只记录日志，等下一轮重试
            nodes = workerNodeMapper.selectList(null);
        } catch (Exception e) {
            log.error("failed to load worker nodes", e);
            return;
        }

        // 逐个节点比对 Redis 心跳与 DB 状态
        for (WorkerNodeDO node : nodes) {
            boolean online;
            try {
                // 心跳 Key 存在即视为在线；Key 前缀 + workerId 与 Worker 端约定一致
                online = redissonClient
                        .getBucket(TaskFlowConstants.WORKER_HEARTBEAT_KEY_PREFIX + node.getWorkerId(),
                                StringCodec.INSTANCE)
                        .isExists();
            } catch (Exception e) {
                // Redis 异常时跳过该节点，保留 DB 原状态，避免误判离线
                log.warn("failed to check worker heartbeat, workerId={}", node.getWorkerId(), e);
                continue;
            }

            // 根据心跳结果计算期望状态
            String expectedStatus = online
                    ? WorkerStatus.ONLINE.name() : WorkerStatus.OFFLINE.name();
            // 状态一致则无需更新，减少数据库写入
            if (expectedStatus.equals(node.getWorkerStatus())) {
                continue;
            }

            try {
                // 只按 workerId 更新状态列，不触碰其他字段
                int rows = workerNodeMapper.updateStatus(node.getWorkerId(), expectedStatus);
                if (rows > 0) {
                    log.info("worker status changed, workerId={}, {} -> {}",
                            node.getWorkerId(), node.getWorkerStatus(), expectedStatus);
                }
            } catch (Exception e) {
                // 单节点更新失败不影响本轮其他节点
                log.warn("failed to update worker status, workerId={}", node.getWorkerId(), e);
            }
        }
    }
}
