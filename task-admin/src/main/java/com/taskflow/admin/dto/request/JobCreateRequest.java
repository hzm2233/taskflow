package com.taskflow.admin.dto.request;

import com.taskflow.common.constant.TaskFlowConstants;
import com.taskflow.common.enums.JobStatus;
import com.taskflow.common.enums.JobType;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.Map;

/**
 * 创建任务请求。
 */
@Data
public class JobCreateRequest {

    /** 任务名称，仅用于展示与检索。 */
    @NotBlank
    @Size(max = 128)
    private String jobName;

    /** 任务组：DEFAULT 走业务队列，LOADTEST 走独立压测队列。 */
    @Pattern(regexp = "DEFAULT|LOADTEST", message = "jobGroup 只能是 DEFAULT 或 LOADTEST")
    private String jobGroup = TaskFlowConstants.DEFAULT_JOB_GROUP;

    /** Worker 端 @TaskHandler 名称，必须与执行器注册名一致。 */
    @NotBlank
    @Size(max = 128)
    private String handlerName;

    /** Spring 6 段 Cron 表达式（秒 分 时 日 月 周）。 */
    @NotBlank
    @Size(max = 128)
    private String cronExpression;

    /**
     * P0 只支持 BEAN。
     */
    private JobType jobType = JobType.BEAN;

    /** 任务参数，Worker 会作为 Map 传给 Handler。 */
    private Map<String, Object> jobParams;

    /** 初始状态，默认 DISABLED，避免创建即触发。 */
    private JobStatus jobStatus = JobStatus.DISABLED;

    /** 单次执行超时（秒）。 */
    @Min(1)
    @Max(86400)
    private Integer timeoutSeconds = TaskFlowConstants.DEFAULT_TIMEOUT_SECONDS;

    /** 最大重试次数（不含首次执行），0 表示不重试。 */
    @Min(0)
    @Max(20)
    private Integer maxRetry = TaskFlowConstants.DEFAULT_MAX_RETRY;

    /** 首次重试间隔 T0（秒）。 */
    @Min(1)
    @Max(86400)
    private Integer retryIntervalSeconds = TaskFlowConstants.DEFAULT_RETRY_INTERVAL_SECONDS;

    /** 重试间隔上限 Tmax（秒），不能小于 T0。 */
    @Min(1)
    @Max(604800)
    private Integer maxRetryIntervalSeconds = TaskFlowConstants.DEFAULT_MAX_RETRY_INTERVAL_SECONDS;

    /** 任务描述。 */
    @Size(max = 512)
    private String description;
}
