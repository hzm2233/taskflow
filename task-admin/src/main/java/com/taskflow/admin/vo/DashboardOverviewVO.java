package com.taskflow.admin.vo;

import lombok.Builder;
import lombok.Data;

import java.util.List;

/**
 * Dashboard 概览。
 *
 * <p>计数来自一条聚合 SQL；Worker 在线数实时取自 Redis 心跳；最近执行复用执行分页查询。</p>
 */
@Data
@Builder
public class DashboardOverviewVO {

    /** 任务总数（未逻辑删除）。 */
    private long totalJobs;

    /** 已启用任务数（job_status=ENABLED 且未删除）。 */
    private long enabledJobs;

    /** 今日执行成功数（数据库当天 00:00 起，execute_status=SUCCESS）。 */
    private long todaySuccess;

    /** 今日执行失败数（数据库当天 00:00 起，execute_status=FAILED）。 */
    private long todayFailed;

    /** 今日执行超时数（数据库当天 00:00 起，execute_status=TIMEOUT）。 */
    private long todayTimeout;

    /** 当前处于 RUNNING 状态的执行数。 */
    private long runningExecutions;

    /** 当前处于 WAITING_RETRY（等待自动重试派发）的执行数。 */
    private long waitingRetryExecutions;

    /** 待投递的 Outbox 消息数（publish_status 为 PENDING 或 SENDING）。 */
    private long pendingOutbox;

    /** 在线 Worker 数，以 Redis 心跳状态为准。 */
    private long onlineWorkers;

    /** 已注册的 Worker 总数（含离线节点）。 */
    private long totalWorkers;

    /** 最近执行记录，首页取最新 10 条。 */
    private List<ExecutionVO> recentExecutions;
}
