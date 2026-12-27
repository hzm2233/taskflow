package com.taskflow.common.exception;

import com.taskflow.common.api.R;
import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.stream.Collectors;

/**
 * 全局异常处理。只处理 Controller 层抛出的异常，不吞掉业务日志。
 *
 * <p>按异常类型分别转换为统一的 {@link R} 响应：可预期的业务/参数错误记 warn，
 * 未预期异常记 error 并保留堆栈；响应体不暴露内部实现细节。</p>
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    /**
     * 处理业务异常：按业务码映射 HTTP 状态，并回传原始 code/message。
     *
     * @param ex 业务异常
     * @return 携带业务码与提示的统一响应
     */
    @ExceptionHandler(BizException.class)
    public ResponseEntity<R<Void>> handleBizException(BizException ex) {
        // 业务异常属于可预期失败，用 warn 记录，避免污染 error 日志
        log.warn("业务异常: code={}, message={}", ex.getCode(), ex.getMessage());
        // 将业务码映射为对应的 HTTP 状态码
        HttpStatus status = switch (ex.getCode()) {
            // 身份认证与授权失败必须返回真实 HTTP 语义，便于调用方区分“不可重试”错误。
            case 401 -> HttpStatus.UNAUTHORIZED;
            case 403 -> HttpStatus.FORBIDDEN;
            // 资源不存在类：通用 404、任务/执行记录/消息/Worker 不存在
            case 404, 10001, 10004, 10006, 10008 -> HttpStatus.NOT_FOUND;
            // 状态冲突类：通用 409、任务正在执行中
            case 409, 10003 -> HttpStatus.CONFLICT;
            // 其余业务码（含参数错误、任务停用等）统一按 400 返回，具体原因看响应体 code
            default -> HttpStatus.BAD_REQUEST;
        };
        return ResponseEntity.status(status).body(R.fail(ex.getCode(), ex.getMessage()));
    }

    /**
     * 处理 RequestBody 字段校验失败（@Valid + 字段约束）。
     *
     * @param ex 方法参数校验异常
     * @return 400 响应，message 汇总所有字段错误
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<R<Void>> handleMethodArgumentNotValid(MethodArgumentNotValidException ex) {
        // 汇总所有字段错误，格式为“字段: 提示”，多条之间用分号分隔
        String message = ex.getBindingResult().getFieldErrors().stream()
                .map(this::formatFieldError)
                .collect(Collectors.joining("; "));
        log.warn("参数校验失败: {}", message);
        return ResponseEntity.badRequest().body(R.fail(ErrorCode.BAD_REQUEST, message));
    }

    /**
     * 处理方法参数级约束校验失败（@Validated + 方法参数上的约束注解）。
     *
     * @param ex 约束违反异常
     * @return 400 响应，message 汇总所有违反项
     */
    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<R<Void>> handleConstraintViolation(ConstraintViolationException ex) {
        // 拼接“属性路径: 校验提示”，多条之间用分号分隔
        String message = ex.getConstraintViolations().stream()
                .map(v -> v.getPropertyPath() + ": " + v.getMessage())
                .collect(Collectors.joining("; "));
        log.warn("参数校验失败: {}", message);
        return ResponseEntity.badRequest().body(R.fail(ErrorCode.BAD_REQUEST, message));
    }

    /**
     * 处理请求体无法解析（JSON 语法错误、类型不匹配、请求体缺失等）。
     *
     * @param ex 消息不可读异常
     * @return 400 响应，仅提示“请求体格式错误”
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<R<Void>> handleUnreadableMessage(HttpMessageNotReadableException ex) {
        log.warn("请求体无法解析: {}", ex.getMessage());
        // 不把底层解析细节返回给前端，统一使用友好提示
        return ResponseEntity.badRequest().body(R.fail(ErrorCode.BAD_REQUEST, "请求体格式错误"));
    }

    /**
     * 兜底处理所有未预期异常。
     *
     * @param ex 未处理异常
     * @return 500 响应，仅返回通用错误提示
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<R<Void>> handleUnexpected(Exception ex) {
        // error 级别记录完整堆栈，便于排查；响应体不暴露异常细节
        log.error("未处理异常", ex);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(R.fail(ErrorCode.INTERNAL_ERROR));
    }

    /**
     * 将单个字段错误格式化为“字段名: 校验提示”。
     *
     * @param fieldError 字段错误
     * @return 格式化后的错误描述
     */
    private String formatFieldError(FieldError fieldError) {
        return fieldError.getField() + ": " + fieldError.getDefaultMessage();
    }
}
