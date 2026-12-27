package com.taskflow.common.exception;

import java.io.Serial;

/**
 * 业务异常，由全局异常处理器统一转换为响应。
 *
 * <p>继承 {@link RuntimeException}，无需在方法签名中显式声明；
 * 携带业务错误码 {@code code}，{@link GlobalExceptionHandler} 会据此映射 HTTP 状态码并写入响应体。</p>
 */
public class BizException extends RuntimeException {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 业务错误码，取值见 {@link ErrorCode}。 */
    private final int code;

    /**
     * 使用错误码自带的默认提示构造异常。
     *
     * @param errorCode 预定义错误码
     */
    public BizException(ErrorCode errorCode) {
        // 异常 message 直接使用错误码的默认文案
        super(errorCode.getMessage());
        // 保存错误码，供全局异常处理器映射 HTTP 状态
        this.code = errorCode.getCode();
    }

    /**
     * 使用错误码 + 自定义提示构造异常。
     *
     * @param errorCode 预定义错误码，决定业务 code
     * @param message   覆盖默认文案的自定义提示
     */
    public BizException(ErrorCode errorCode, String message) {
        // message 使用调用方自定义文案，不再使用错误码默认文案
        super(message);
        this.code = errorCode.getCode();
    }

    /**
     * 使用错误码 + 根因异常构造异常。
     *
     * @param errorCode 预定义错误码
     * @param cause     导致本次失败的根因异常，保留完整堆栈
     */
    public BizException(ErrorCode errorCode, Throwable cause) {
        // 同时传入默认文案与根因，便于日志排查
        super(errorCode.getMessage(), cause);
        this.code = errorCode.getCode();
    }

    /**
     * 使用完全自定义的 code 与 message 构造异常。
     *
     * @param code    自定义业务错误码
     * @param message 自定义提示
     */
    public BizException(int code, String message) {
        super(message);
        this.code = code;
    }

    /**
     * 获取业务错误码。
     *
     * @return 业务错误码
     */
    public int getCode() {
        return code;
    }
}
