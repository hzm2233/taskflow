package com.taskflow.dao.mapper;

import com.taskflow.dao.query.DailyExecutionStat;
import com.taskflow.dao.query.DashboardCounters;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Dashboard 统计查询。只读，不修改业务表。
 */
@Mapper
public interface StatisticsMapper {

    /**
     * 用一条 SQL 聚合 Dashboard 各项计数，减少页面加载时的数据库往返。
     *
     * @param todayStart 今日零点，用于统计今日成功/失败/超时
     * @return 聚合计数对象
     */
    DashboardCounters selectCounters(@Param("todayStart") LocalDateTime todayStart);
//     开始结束的时间
    /**
     * 按天聚合 [startTime, endTime) 区间内的成功/失败/超时次数。
     *
     * @param startTime 区间起（含）
     * @param endTime   区间止（不含）
     * @return 按日期升序排列的趋势数据，无数据的日期由 Service 补 0
     */
    List<DailyExecutionStat> selectDailyTrend(@Param("startTime") LocalDateTime startTime,
                                              @Param("endTime") LocalDateTime endTime);
}
