package com.taskflow.admin.controller;

import com.taskflow.admin.service.DashboardService;
import com.taskflow.admin.vo.DashboardOverviewVO;
import com.taskflow.admin.vo.TrendPointVO;
import com.taskflow.common.api.R;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Dashboard 统计 API。
 */
@Validated // 开启方法参数上的 @Min/@Max 校验
@RestController
@RequestMapping("/api/dashboard") // 统一前缀
@RequiredArgsConstructor
public class DashboardController {

    /** Dashboard 统计服务。 */
    private final DashboardService dashboardService;

    /**
     * 首页概览：任务/执行/Outbox/Worker 聚合计数 + 最近执行。
     */
    @GetMapping("/overview")
    public R<DashboardOverviewVO> overview() {
        // 直接返回统一响应体 R，前端按 code/data 解析
        return R.ok(dashboardService.overview());
    }

    /**
     * 近 N 天成功/失败/超时趋势，缺失日期补 0。
     */
    @GetMapping("/trend")
    public R<List<TrendPointVO>> trend(
            @RequestParam(defaultValue = "7") @Min(1) @Max(30) int days) { // 天数限制在 1~30
        // 返回逐日趋势点列表
        return R.ok(dashboardService.trend(days));
    }
}
