package com.taskflow.admin.dto.request;

import com.taskflow.common.constant.TaskFlowConstants;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * 延迟任务注册请求。
 *
 * <p>该接口只创建 BEAN + DELAY 任务，执行仍由 Worker 现有 Handler 完成。</p>
 */
@Data
public class DelayJobCreateRequest {

    /**
     * 外部系统幂等键。
     *
     * <p>同一业务只生成一次延迟任务。网络重试、响应丢失后的再次提交必须复用该值。</p>
     */
    @NotBlank
    @Size(max = 128)
    private String idempotencyKey;

    /** 任务展示名称。 */
    @NotBlank
    @Size(max = 128)
    private String jobName;

    /** 任务组：DEFAULT 走业务队列，LOADTEST 走独立压测队列。 */
    @Pattern(regexp = "DEFAULT|LOADTEST", message = "jobGroup 只能是 DEFAULT 或 LOADTEST")
    private String jobGroup = TaskFlowConstants.DEFAULT_JOB_GROUP;

    /** Worker 端 @TaskHandler 名称。 */
    @NotBlank
    @Size(max = 128)
    private String handlerName;

    /**
     * 计划执行时间。
     *
     * <p>正常注册应传未来时间。若 TaskFlow 恢复后正在补偿一条已经过期的业务任务，
     * 服务端会把它收敛为“立即执行”，避免永久拒绝。</p>
     */
    @NotNull
    private LocalDateTime executeAt;

    /** Worker Handler 参数。 */
    private Map<String, Object> jobParams;

    /** 单次执行超时（秒）。 */
    @Min(1)
    @Max(86400)
    private Integer timeoutSeconds = TaskFlowConstants.DEFAULT_TIMEOUT_SECONDS;

    /** 最大重试次数（不含首次执行）。 */
    @Min(0)
    @Max(20)
    private Integer maxRetry = TaskFlowConstants.DEFAULT_MAX_RETRY;

    /** 首次重试间隔（秒）。 */
    @Min(1)
    @Max(86400)
    private Integer retryIntervalSeconds = TaskFlowConstants.DEFAULT_RETRY_INTERVAL_SECONDS;

    /** 最大重试间隔（秒）。 */
    @Min(1)
    @Max(604800)
    private Integer maxRetryIntervalSeconds = TaskFlowConstants.DEFAULT_MAX_RETRY_INTERVAL_SECONDS;

    /** 任务描述。 */
    @Size(max = 512)
    private String description;
}
