package com.taskflow.dao.query;

import lombok.Data;

/**
 * Dashboard 聚合计数。
 */
@Data
public class DashboardCounters {

    //任务总数（不含逻辑删除）
    private long totalJobs;

    //已启用的任务数
    private long enabledJobs;

    //今日执行成功次数
    private long todaySuccess;

    //今日执行失败次数
    private long todayFailed;

    //今日执行超时次数
    private long todayTimeout;

    //当前正在运行的执行条数
    private long runningExecutions;

    //当前等待自动重试的执行条数
    private long waitingRetryExecutions;

    //待投递的 Outbox 消息数
    private long pendingOutbox;
}
