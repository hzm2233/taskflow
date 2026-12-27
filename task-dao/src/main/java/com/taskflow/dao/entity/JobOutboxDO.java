package com.taskflow.dao.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * job_outbox Transactional Outbox 消息表。
 *
 * <p>业务事务内写入 PENDING，Publisher 通过租约抢占 SENDING，Confirm 后 PUBLISHED。
 * next_retry_time 在 PENDING 表示下次投递时间，在 SENDING 表示租约到期时间。</p>
 */
@Data
@TableName("job_outbox")
public class JobOutboxDO {

    /** 自增主键。 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 消息唯一 ID（UUID），同时作为 AMQP messageId。 */
    private String eventId;

    /** 事件类型，当前固定 JOB_DISPATCH。 */
    private String eventType;

    /** 关联执行 ID。 */
    private String executionId;

    /** attempt 序号，等于 execution.retry_count。 */
    private Integer attemptNo;

    /** 完整 JobDispatchMessage JSON。 */
    private String payload;

    /** PENDING / SENDING / PUBLISHED / FAILED。 */
    private String publishStatus;

    /** 发布失败/租约回收次数。 */
    private Integer retryCount;

    /** PENDING=下次投递时间；SENDING=租约到期时间。 */
    private LocalDateTime nextRetryTime;

    /** 最近一次发布失败原因。 */
    private String lastError;

    /** Confirm 成功后的发布时间。 */
    private LocalDateTime publishedTime;

    /** 创建时间。 */
    private LocalDateTime createTime;

    /** 更新时间。 */
    private LocalDateTime updateTime;
}
