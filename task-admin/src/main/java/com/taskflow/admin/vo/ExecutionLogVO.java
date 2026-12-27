package com.taskflow.admin.vo;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 执行日志视图。
 */
@Data
@Builder
public class ExecutionLogVO {

    /** 日志自增主键。 */
    private Long id;

    /** 所属执行 ID。 */
    private String executionId;

    /** 所属任务 ID，便于按任务查询日志。 */
    private Long jobId;

    /** 产生日志的 Worker；调度器写入的日志为 null。 */
    private String workerId;

    /** 写日志时的 attempt 序号（等于当时的 retry_count）。 */
    private Integer attemptNo;

    /** 日志类型：EXECUTION 为 Handler 业务日志，STATE 为状态流转审计。 */
    private String logType;

    /** 日志级别：DEBUG / INFO / WARN / ERROR。 */
    private String logLevel;

    /** 日志内容。 */
    private String logContent;

    /** 日志创建时间。 */
    private LocalDateTime createTime;
}
