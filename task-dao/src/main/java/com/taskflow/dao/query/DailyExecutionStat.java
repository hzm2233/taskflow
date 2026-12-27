package com.taskflow.dao.query;

import lombok.Data;

/**
 * 按天聚合的执行统计。
 */
@Data
public class DailyExecutionStat {

    /** 统计日期，格式 yyyy-MM-dd。 */
    private String statDate;

    /** 当天执行成功次数。 */
    private Long successCount;

    /** 当天执行失败次数。 */
    private Long failedCount;

    /** 当天执行超时次数。 */
    private Long timeoutCount;
}
