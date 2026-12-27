package com.taskflow.api.spi;

import java.io.Serial;

/**
 * 不可重试的业务异常，例如 Handler 不存在、参数非法。Worker 会直接置为 FAILED。
 */
public class NonRetryableJobException extends RuntimeException {

    // 序列化版本号，保证异常在序列化/反序列化时的兼容性
    @Serial
    private static final long serialVersionUID = 1L;

    /**
     * 构造不可重试异常。
     *
     * @param message 失败原因，会记录到执行日志
     */
    public NonRetryableJobException(String message) {
        super(message);
    }

    /**
     * 构造不可重试异常，保留原始异常链。
     *
     * @param message 失败原因
     * @param cause 原始异常
     */
    public NonRetryableJobException(String message, Throwable cause) {
        super(message, cause);
    }
}
