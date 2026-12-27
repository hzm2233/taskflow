package com.taskflow.dao.query;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * Outbox 积压快照。
 *
 * <p>由一条聚合 SQL 同时返回数量与最老待投递时间，避免指标采集时执行多次查询。</p>
 */
@Data
public class OutboxBacklogStats {

    /** 当前 PENDING 或 SENDING 的消息数量。 */
    private Long pendingCount;

    /** 最老待投递消息的创建时间；没有积压时为 null。 */
    private LocalDateTime oldestPendingTime;
}
