package com.taskflow.admin.dto.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.Map;

/**
 * 全量更新任务请求。任务状态通过 enable/disable 接口修改，不在此处更新。
 */
@Data
public class JobUpdateRequest {

    /** 任务名称，仅用于展示与检索。 */
    @NotBlank
    @Size(max = 128)
    private String jobName;

    /** Worker 端 @TaskHandler 名称。 */
    @NotBlank
    @Size(max = 128)
    private String handlerName;

    /** Spring 6 段 Cron 表达式（秒 分 时 日 月 周）。 */
    @NotBlank
    @Size(max = 128)
    private String cronExpression;

    /** 任务参数，更新时整体覆盖。 */
    private Map<String, Object> jobParams;

    /** 单次执行超时（秒），全量更新必填。 */
    @NotNull
    @Min(1)
    @Max(86400)
    private Integer timeoutSeconds;

    /** 最大重试次数（不含首次执行）。 */
    @NotNull
    @Min(0)
    @Max(20)
    private Integer maxRetry;

    /** 首次重试间隔 T0（秒）。 */
    @NotNull
    @Min(1)
    @Max(86400)
    private Integer retryIntervalSeconds;

    /** 重试间隔上限 Tmax（秒），不能小于 T0。 */
    @NotNull
    @Min(1)
    @Max(604800)
    private Integer maxRetryIntervalSeconds;

    /** 任务描述。 */
    @Size(max = 512)
    private String description;
}
