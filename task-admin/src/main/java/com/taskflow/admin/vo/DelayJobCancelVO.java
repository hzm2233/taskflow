package com.taskflow.admin.vo;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 延迟任务取消结果。
 */
@Data
@Builder
public class DelayJobCancelVO {

    /** 任务 ID。 */
    private Long jobId;

    /** true 表示任务已被取消；重复取消尚未执行的任务同样返回 true。 */
    private boolean cancelled;

    /** true 表示任务已经产生执行实例，不能再取消。 */
    private boolean alreadyExecuted;

    /** 当前任务状态。 */
    private String jobStatus;

    /** 剩余计划时间；取消后为 null。 */
    private LocalDateTime executeAt;
}
