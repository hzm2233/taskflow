package com.taskflow.common.exception;

import lombok.Getter;

/**
 * 统一错误码。
 *
 * <p>编码规则：0 表示成功；4xx/5xx 与 HTTP 语义对齐；1xxxx 为 TaskFlow 业务错误。
 * 每个错误码同时携带可直接展示给前端的默认提示。</p>
 */
@Getter
public enum ErrorCode {

    /** 成功。 */
    SUCCESS(0, "成功"),

    /** 通用：请求参数错误。 */
    BAD_REQUEST(400, "请求参数错误"),
    /** 通用：调用方未提供有效身份凭据。 */
    UNAUTHORIZED(401, "未授权"),
    /** 通用：调用方没有访问该接口的权限。 */
    FORBIDDEN(403, "禁止访问"),
    /** 通用：请求的资源不存在。 */
    NOT_FOUND(404, "资源不存在"),
    /** 通用：资源当前状态与操作冲突。 */
    CONFLICT(409, "资源状态冲突"),
    /** 通用：未预期的系统内部错误。 */
    INTERNAL_ERROR(500, "系统内部错误"),

    /** 业务：指定的任务不存在。 */
    JOB_NOT_FOUND(10001, "任务不存在"),
    /** 业务：任务已停用，不能触发或修改。 */
    JOB_DISABLED(10002, "任务已停用"),
    /** 业务：任务已有执行实例在运行，禁止重复触发。 */
    JOB_ALREADY_RUNNING(10003, "任务正在执行中"),
    /** 业务：指定的执行记录不存在。 */
    EXECUTION_NOT_FOUND(10004, "执行记录不存在"),
    /** 业务：Cron 表达式语法不合法。 */
    INVALID_CRON(10005, "Cron 表达式不合法"),
    /** 业务：指定的 Outbox 消息记录不存在。 */
    OUTBOX_NOT_FOUND(10006, "消息记录不存在"),
    /** 业务：只有 FAILED 状态的 Outbox 消息允许重投。 */
    OUTBOX_NOT_FAILED(10007, "只有失败状态的消息可以重新投递"),
    /** 业务：指定的 Worker 节点不存在。 */
    WORKER_NOT_FOUND(10008, "Worker 节点不存在"),
    /** 业务：延迟任务已经触发，不能再去取消。 */
    DELAY_JOB_ALREADY_FIRED(10009, "延迟任务已经触发，无法取消");

    /** 业务状态码。 */
    private final int code;
    /** 默认提示文案。 */
    private final String message;

    /**
     * @param code    业务状态码
     * @param message 默认提示文案
     */
    ErrorCode(int code, String message) {
        this.code = code;
        this.message = message;
    }
}
