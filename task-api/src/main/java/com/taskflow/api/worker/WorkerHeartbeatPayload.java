package com.taskflow.api.worker;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.OffsetDateTime;

/**
 * Redis 心跳值。
 *
 * <p>Worker 周期性写入 Redis，供调度端判断节点是否存活。</p>
 */
// Lombok：自动生成 getter/setter、toString、equals/hashCode
@Data
// Lombok：提供链式 Builder，Worker 上报心跳时组装
@Builder
// 无参构造：从 Redis 反序列化 JSON 时需要
@NoArgsConstructor
// 全参构造：便于测试或手动构造
@AllArgsConstructor
public class WorkerHeartbeatPayload {

    /** Worker 唯一标识。 */
    private String workerId;

    /** 节点 IP/容器 IP。 */
    private String ip;

    /** 应用端口。 */
    private int port;

    /** 进程启动时间。 */
    private OffsetDateTime startTime;

    /** 最近一次心跳的 epoch 毫秒。 */
    private long lastBeatAt;
}
