package com.taskflow.scheduler.outbox;

/**
 * 单条 Outbox 消息的发送结果。
 *
 * @param success 是否投递成功（Confirm ACK 且未被退回）
 * @param error   失败原因；成功时为 null
 */
public record SendResult(boolean success, String error) {

    /**
     * 构造成功结果。
     *
     * @return 成功且无错误信息的发送结果
     */
    public static SendResult ok() {
        return new SendResult(true, null);
    }

    /**
     * 构造失败结果。
     *
     * @param error 失败原因，用于日志与 Outbox.last_error
     * @return 失败结果
     */
    public static SendResult failed(String error) {
        return new SendResult(false, error);
    }
}
