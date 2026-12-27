package com.taskflow.dao.query;

import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDateTime;

/**
 * 执行记录查询条件。管理面查询必须带时间范围，保证 idx_create_time 有效。
 */
@Data
public class ExecutionPageQuery {

    //页码，从 1 开始
    private long page = 1L;

    //每页条数
    private long size = 10L;

    //按任务 ID 过滤
    private Long jobId;

    //按任务组过滤：DEFAULT 为业务任务，LOADTEST 为压测任务
    private String jobGroup;

    //按执行 ID 精确过滤
    private String executionId;

    //按执行状态过滤（如 RUNNING/SUCCESS/FAILED/TIMEOUT/WAITING_RETRY）
    private String executeStatus;

    //创建时间范围起（含），ISO 日期时间格式入参
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
    private LocalDateTime startTime;

    //创建时间范围止（不含），ISO 日期时间格式入参
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
    private LocalDateTime endTime;
}
