package com.taskflow.admin.service.impl;

import com.taskflow.admin.service.DashboardService;
import com.taskflow.admin.service.ExecutionService;
import com.taskflow.admin.service.WorkerService;
import com.taskflow.admin.vo.DashboardOverviewVO;
import com.taskflow.admin.vo.ExecutionVO;
import com.taskflow.admin.vo.TrendPointVO;
import com.taskflow.admin.vo.WorkerVO;
import com.taskflow.common.enums.WorkerStatus;
import com.taskflow.dao.mapper.JobInfoMapper;
import com.taskflow.dao.mapper.StatisticsMapper;
import com.taskflow.dao.query.DailyExecutionStat;
import com.taskflow.dao.query.DashboardCounters;
import com.taskflow.dao.query.ExecutionPageQuery;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Dashboard 统计实现。工作节点状态实时来自 WorkerService（Redis 心跳）。
 */
@Service
@RequiredArgsConstructor
public class DashboardServiceImpl implements DashboardService {

    /** 趋势查询最多 30 天，避免一次查询过大范围。 */
    private static final int MAX_TREND_DAYS = 30;

    private final StatisticsMapper statisticsMapper;
    private final JobInfoMapper jobInfoMapper;
    private final WorkerService workerService;
    private final ExecutionService executionService;

    /**
     * 首页概览：
     * 1. 用一条聚合 SQL 取任务/执行/Outbox 计数；
     * 2. Worker 在线数通过 Redis 心跳实时计算；
     * 3. 最近执行复用 ExecutionService 分页（默认最近 7 天、10 条）。
     */
    @Override
    public DashboardOverviewVO overview() {
        // 1. “今日”从数据库时间的当天 00:00 开始。
        LocalDateTime now = jobInfoMapper.selectDbNow(); // 数据库当前时间，避免应用时钟偏差
        LocalDateTime todayStart = now.toLocalDate().atStartOfDay(); // 当天 00:00:00
        DashboardCounters counters = statisticsMapper.selectCounters(todayStart); // 一条 SQL 聚合所有计数
        // 聚合结果为 null 时用空对象兜底，避免后续 NPE
        if (counters == null) {
            counters = new DashboardCounters();
        }

        // 2. Worker 状态以 Redis 心跳为准，DB 状态只作为回退。
        List<WorkerVO> workers = workerService.list();
        // 统计心跳判定为 ONLINE 的节点数
        long onlineWorkers = workers.stream()
                .filter(w -> WorkerStatus.ONLINE.name().equals(w.getWorkerStatus()))
                .count();

        // 3. 最近执行复用已有分页逻辑。
        ExecutionPageQuery query = new ExecutionPageQuery();
        query.setPage(1L); // 第一页
        query.setSize(10L); // 首页只展示 10 条
        List<ExecutionVO> recentExecutions = executionService.page(query).getRecords();

        // 4. 组装概览 VO；计数全部来自聚合结果，Worker 数来自实时心跳
        return DashboardOverviewVO.builder()
                .totalJobs(counters.getTotalJobs())
                .enabledJobs(counters.getEnabledJobs())
                .todaySuccess(counters.getTodaySuccess())
                .todayFailed(counters.getTodayFailed())
                .todayTimeout(counters.getTodayTimeout())
                .runningExecutions(counters.getRunningExecutions())
                .waitingRetryExecutions(counters.getWaitingRetryExecutions())
                .pendingOutbox(counters.getPendingOutbox())
                .onlineWorkers(onlineWorkers)
                .totalWorkers(workers.size())
                .recentExecutions(recentExecutions)
                .build();
    }

    /**
     * 近 N 天趋势：数据库只返回有数据的日期，应用层补 0 保证图表连续。
     */
    @Override
    public List<TrendPointVO> trend(int days) {
        // 1. 限制 1~30 天，避免一次查询过大范围。
        int effectiveDays = Math.min(Math.max(1, days), MAX_TREND_DAYS); // 参数兜底
        LocalDateTime now = jobInfoMapper.selectDbNow(); // 以数据库时间为准
        LocalDate today = now.toLocalDate(); // 今天
        LocalDateTime start = today.minusDays(effectiveDays - 1L).atStartOfDay(); // 起始日 00:00（含今天共 N 天）
        LocalDateTime end = today.plusDays(1).atStartOfDay(); // 结束边界为明天 00:00（左闭右开）

        // 2. 查询按天聚合的 SUCCESS/FAILED/TIMEOUT。
        List<DailyExecutionStat> stats = statisticsMapper.selectDailyTrend(start, end);
        Map<String, DailyExecutionStat> byDate = new HashMap<>();
        // 以日期为 key 建索引，便于后面补点
        for (DailyExecutionStat stat : stats) {
            byDate.put(stat.getStatDate(), stat);
        }

        // 3. 从起始日到今天逐日补点。
        List<TrendPointVO> points = new ArrayList<>(effectiveDays);
        for (int i = 0; i < effectiveDays; i++) {
            // 依次生成 N 天中的每一天
            LocalDate date = today.minusDays(effectiveDays - 1L - i);
            String key = date.format(DateTimeFormatter.ISO_LOCAL_DATE); // yyyy-MM-dd
            DailyExecutionStat stat = byDate.get(key);
            // 当天无数据时补 0，保证前端折线连续
            points.add(TrendPointVO.builder()
                    .date(key)
                    .success(value(stat == null ? null : stat.getSuccessCount()))
                    .failed(value(stat == null ? null : stat.getFailedCount()))
                    .timeout(value(stat == null ? null : stat.getTimeoutCount()))
                    .build());
        }
        return points;
    }

    /**
     * null 计数按 0 处理。
     */
    private long value(Long value) {
        return value == null ? 0L : value;
    }
}
