package com.taskflow.admin.vo;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * Worker 节点视图。workerStatus 以 Redis 心跳实时判断为准，DB 状态作为兜底。
 */
@Data
@Builder
public class WorkerVO {

    /** Worker 唯一标识（如 worker-01），与 Redis 心跳 Key 对应。 */
    private String workerId;

    /** Worker IP 或容器 IP。 */
    private String workerIp;

    /** Worker 应用端口。 */
    private Integer workerPort;

    /** Worker 状态：ONLINE / OFFLINE，优先按 Redis 心跳判定。 */
    private String workerStatus;

    /** 最后一次心跳时间。 */
    private LocalDateTime lastHeartbeatTime;

    /** 首次注册时间，后续心跳不覆盖。 */
    private LocalDateTime registerTime;
}
