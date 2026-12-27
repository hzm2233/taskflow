package com.taskflow.admin.vo;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 手动立即执行结果。
 */
@Data
@Builder
public class TriggerResultVO {

    /** 本次手动执行创建的全局唯一执行 ID。 */
    private String executionId;

    /** 被触发的任务 ID。 */
    private Long jobId;

    /** 触发方式，手动立即执行固定为 MANUAL。 */
    private String triggerType;

    /** 计划触发时间，即本次手动触发时刻。 */
    private LocalDateTime scheduledTime;

    /** 执行状态，创建后为 WAITING，等待派发。 */
    private String executeStatus;
}
