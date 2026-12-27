package com.taskflow.common.api;

import com.taskflow.common.exception.ErrorCode;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 统一响应结果。
 *
 * <p>所有 Controller 接口统一返回该结构：{@code code} 为 0 表示成功，
 * 非 0 表示失败，具体含义见 {@link ErrorCode}；{@code message} 可直接展示给前端。</p>
 *
 * @param <T> 业务数据类型
 */
@Data
public class R<T> implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 业务状态码：0 成功，其余为错误码。 */
    private int code;

    /** 可直接展示给前端的提示。 */
    private String message;

    /** 业务数据；失败响应中通常为 null。 */
    private T data;

    /**
     * 成功且无数据。
     *
     * @param <T> 数据类型
     * @return code=0、data=null 的成功响应
     */
    public static <T> R<T> ok() {
        // 复用带数据的成功构造，只是数据传 null
        return ok(null);
    }

    /**
     * 成功并携带数据。
     *
     * @param data 业务数据
     * @param <T>  数据类型
     * @return code 与 message 取自 {@link ErrorCode#SUCCESS} 的成功响应
     */
    public static <T> R<T> ok(T data) {
        // 创建空响应对象后逐项填充
        R<T> result = new R<>();
        // 成功码固定为 0
        result.setCode(ErrorCode.SUCCESS.getCode());
        // 提示语使用统一的“成功”文案
        result.setMessage(ErrorCode.SUCCESS.getMessage());
        result.setData(data);
        return result;
    }

    /**
     * 使用预定义错误码构造失败响应。
     *
     * @param errorCode 预定义错误码
     * @param <T>       数据类型
     * @return code 与 message 均来自该错误码的失败响应
     */
    public static <T> R<T> fail(ErrorCode errorCode) {
        // 直接透传错误码自带的 code 与文案
        return fail(errorCode.getCode(), errorCode.getMessage());
    }

    /**
     * 使用预定义错误码 + 自定义提示。
     *
     * @param errorCode 预定义错误码，决定响应中的 code
     * @param message   覆盖错误码默认文案的自定义提示
     * @param <T>       数据类型
     * @return 指定 code 与自定义 message 的失败响应
     */
    public static <T> R<T> fail(ErrorCode errorCode, String message) {
        // code 仍取错误码，message 使用调用方传入的文案
        return fail(errorCode.getCode(), message);
    }

    /**
     * 自定义 code/message。
     *
     * @param code    业务状态码
     * @param message 提示信息
     * @param <T>     数据类型
     * @return data 为 null 的失败响应
     */
    public static <T> R<T> fail(int code, String message) {
        // 失败响应只填充 code 与 message，data 保持 null
        R<T> result = new R<>();
        result.setCode(code);
        result.setMessage(message);
        return result;
    }
}
