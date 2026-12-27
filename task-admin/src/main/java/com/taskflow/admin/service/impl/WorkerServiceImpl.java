package com.taskflow.admin.service.impl;

import com.taskflow.admin.service.WorkerService;
import com.taskflow.admin.vo.WorkerVO;
import com.taskflow.common.constant.TaskFlowConstants;
import com.taskflow.common.enums.WorkerStatus;
import com.taskflow.common.exception.BizException;
import com.taskflow.common.exception.ErrorCode;
import com.taskflow.dao.entity.WorkerNodeDO;
import com.taskflow.dao.mapper.WorkerNodeMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RedissonClient;
import org.redisson.client.codec.StringCodec;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.List;

/**
 * Worker 节点查询：状态以 Redis 心跳实时判断，读 Redis 失败时回退 DB 状态。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WorkerServiceImpl implements WorkerService {

    private final WorkerNodeMapper workerNodeMapper;
    private final RedissonClient redissonClient;

    /**
     * 查询所有 Worker 节点，并结合 Redis 心跳计算实时状态。
     */
    @Override
    public List<WorkerVO> list() {
        // 1. 读取持久化节点信息；DB 故障直接返回 500。
        List<WorkerNodeDO> nodes;
        try {
            nodes = workerNodeMapper.selectList(null);
        } catch (Exception e) {
            log.error("failed to load worker nodes", e);
            throw new BizException(ErrorCode.INTERNAL_ERROR, "查询 Worker 节点失败");
        }

        // 2. 每个节点检查一次心跳 Key，转换为 VO 后按 workerId 排序。
        return nodes.stream()
                .map(this::toVO) // DO -> VO，同时查一次 Redis 心跳
                .sorted(Comparator.comparing(WorkerVO::getWorkerId)) // 按 workerId 字典序，稳定展示
                .toList();
    }

    /**
     * DB 节点信息 + Redis 心跳 -> VO。
     * Redis 不可用时回退到 DB 状态，避免页面整体不可用。
     */
    private WorkerVO toVO(WorkerNodeDO node) {
        boolean online;
        try {
            // 心跳 Key 存在即在线，前缀与 Worker 端注册时一致
            online = redissonClient
                    .getBucket(TaskFlowConstants.WORKER_HEARTBEAT_KEY_PREFIX + node.getWorkerId(),
                            StringCodec.INSTANCE)
                    .isExists();
        } catch (Exception e) {
            // Redis 不可用时回退 DB 状态，只记录告警，不影响页面
            log.warn("failed to check worker heartbeat, workerId={}", node.getWorkerId(), e);
            online = WorkerStatus.ONLINE.name().equals(node.getWorkerStatus());
        }

        // 组装对外 VO，字段与 worker_node 一一对应
        return WorkerVO.builder()
                .workerId(node.getWorkerId())
                .workerIp(node.getWorkerIp())
                .workerPort(node.getWorkerPort())
                .workerStatus(online ? WorkerStatus.ONLINE.name() : WorkerStatus.OFFLINE.name()) // 实时状态优先
                .lastHeartbeatTime(node.getLastHeartbeatTime())
                .registerTime(node.getRegisterTime())
                .build();
    }
}
