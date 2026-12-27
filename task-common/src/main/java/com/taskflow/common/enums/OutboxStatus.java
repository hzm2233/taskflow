package com.taskflow.common.enums;

/**
 * Outbox 消息发布状态。
 */
public enum OutboxStatus {
    /** 待发送：消息已写入 Outbox 表，尚未被投递线程处理。 */
    PENDING,
    /** 发送中：已被某个投递线程抢占，防止重复投递。 */
    SENDING,
    /** 已发布：已成功投递到消息中间件，终态。 */
    PUBLISHED,
    /** 发布失败：投递出错，允许重新投递。 */
    FAILED
}
