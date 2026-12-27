package com.taskflow.admin.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Mall 对接所需的默认 Cron 任务配置。
 */
@Data
@ConfigurationProperties(prefix = "taskflow.integration.mall-jobs")
public class MallJobProperties {

    /** 是否在 Admin 启动时自动创建支付核对、每日统计任务。 */
    private boolean enabled = true;

    /** 支付核对 Cron，默认每 5 分钟一次。 */
    private String paymentReconcileCron = "0 */5 * * * *";

    /** 每日订单统计 Cron，默认每天 00:05 统计前一天。 */
    private String dailyStatisticsCron = "0 5 0 * * *";

    /** 单次支付核对最多查询多少笔待支付订单。 */
    private int paymentReconcileLimit = 100;

    /** HTTP Handler 单次执行超时秒数。 */
    private int timeoutSeconds = 120;

    /** 失败最大重试次数。 */
    private int maxRetry = 3;

    /** 首次重试间隔秒数。 */
    private int retryIntervalSeconds = 30;

    /** 最大重试间隔秒数。 */
    private int maxRetryIntervalSeconds = 300;
}
