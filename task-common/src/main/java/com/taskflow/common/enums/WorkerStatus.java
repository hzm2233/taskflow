package com.taskflow.common.enums;

/**
 * Worker 节点状态。
 */
public enum WorkerStatus {
    /** 在线：心跳正常，可接收并执行任务。 */
    ONLINE,
    /** 离线：主动下线或心跳过期，不再分配任务。 */
    OFFLINE
}
