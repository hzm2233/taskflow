package com.taskflow.admin.vo;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * 任务详情/列表视图。
 */
@Data
@Builder
public class JobVO {

    /** 数据库自增主键。 */
    private Long id;

    /** 任务名称，仅用于展示与检索，不要求唯一。 */
    private String jobName;

    /** 任务分组，当前固定 DEFAULT，为后续按组路由预留。 */
    private String jobGroup;

    /** Worker 端 @TaskHandler 的名称，必须与执行器注册名一致。 */
    private String handlerName;

    /** 任务类型：BEAN / HTTP；当前只实现 BEAN。 */
    private String jobType;

    /** 调度模式：CRON / DELAY。 */
    private String scheduleMode;

    /** Spring 6 段 Cron 表达式；延迟任务为空。 */
    private String cronExpression;

    /** 任务参数，Worker 会作为 Map 传给 Handler。 */
    private Map<String, Object> jobParams;

    /** 任务状态：ENABLED / DISABLED；只有 ENABLED 会被 Cron 扫描。 */
    private String jobStatus;

    /** 单次执行超时（秒），创建执行时快照到 job_execution。 */
    private Integer timeoutSeconds;

    /** 最大重试次数（不含首次执行）。 */
    private Integer maxRetry;

    /** 首次重试间隔 T0（秒）。 */
    private Integer retryIntervalSeconds;

    /** 重试间隔上限 Tmax（秒）。 */
    private Integer maxRetryIntervalSeconds;

    /** 下一次 Cron 触发时间；DISABLED 或 Cron 无未来触发时为 null。 */
    private LocalDateTime nextTriggerTime;

    /** 任务描述。 */
    private String description;

    /** 乐观锁版本号：Admin 修改与 Scheduler 抢占共用，防止互相覆盖。 */
    private Integer version;

    /** 创建时间。 */
    private LocalDateTime createTime;

    /** 更新时间。 */
    private LocalDateTime updateTime;
}
