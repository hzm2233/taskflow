package com.taskflow.admin.service;

import com.taskflow.admin.vo.DashboardOverviewVO;
import com.taskflow.admin.vo.TrendPointVO;

import java.util.List;

/**
 * Dashboard 统计。
 */
public interface DashboardService {

    /**
     * 首页概览：聚合计数 + 最近执行。
     */
    DashboardOverviewVO overview();

    /**
     * 近 N 天成功/失败/超时趋势，缺失日期补 0。
     *
     * @param days 天数，实现层会限制在 1~30
     */
    List<TrendPointVO> trend(int days);
}
