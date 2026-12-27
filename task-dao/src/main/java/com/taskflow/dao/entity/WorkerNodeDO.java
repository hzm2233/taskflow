package com.taskflow.dao.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * worker_node Worker 节点持久化信息。
 *
 * <p>Redis 心跳是存活参考；本表保存注册信息与 Admin 检查器修正后的状态。</p>
 */
@Data
@TableName("worker_node")
public class WorkerNodeDO {

    /** 自增主键。 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** Worker 唯一标识（如 worker-01），与 Redis 心跳 Key 对应。 */
    private String workerId;

    /** Worker IP 或容器 IP。 */
    private String workerIp;

    /** Worker HTTP 端口。 */
    private Integer workerPort;

    /** ONLINE / OFFLINE；由 Worker 心跳和 Admin 检查器维护。 */
    private String workerStatus;

    /** 最后一次心跳时间。 */
    private LocalDateTime lastHeartbeatTime;

    /** 首次注册时间；后续心跳不覆盖。 */
    private LocalDateTime registerTime;

    /** 更新时间。 */
    private LocalDateTime updateTime;
}
