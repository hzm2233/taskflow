package com.taskflow.admin.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 管理服务配置。
 */
@Data
@ConfigurationProperties(prefix = "taskflow.admin") // 对应 application.yml 中的 taskflow.admin 节点
public class AdminProperties {

    /**
     * Cron 校验/下一次触发计算使用的显式时区。
     */
    private String zoneId = "Asia/Shanghai"; // 默认使用东八区

    /**
     * 手动立即执行时，执行记录允许在派发阶段等待的时长。
     */
    private int dispatchTimeoutSeconds = 300; // 默认 300 秒

    /**
     * 执行记录查询未指定时间范围时，默认查询最近 N 天。
     */
    private int executionQueryDefaultDays = 7; // 默认最近 7 天
}
