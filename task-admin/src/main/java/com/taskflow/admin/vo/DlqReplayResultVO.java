package com.taskflow.admin.vo;

import lombok.Builder;
import lombok.Data;

/**
 * 死信重放结果。
 */
@Data
@Builder
public class DlqReplayResultVO {

    /** 被重放消息的唯一 ID。 */
    private String messageId;

    /** 被重放消息所属的执行 ID。 */
    private String executionId;

    /**
     * 是否已经成功重新投递到正常交换机。
     */
    private boolean replayed;

    /**
     * 失败/补充说明，成功时为 null。
     */
    private String message;
}
