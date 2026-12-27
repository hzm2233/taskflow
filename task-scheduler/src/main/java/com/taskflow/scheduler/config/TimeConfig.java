package com.taskflow.scheduler.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.ZoneId;

/**
 * 显式 ZoneId 注入。CronExpression.next 必须基于该 ZoneId 计算，禁止使用系统默认时区。
 */
@Configuration
public class TimeConfig {

    /**
     * 从配置读取显式时区并注册为 Bean，供 Cron 计算与时间转换统一使用。
     *
     * @param properties 调度配置，提供 taskflow.scheduler.zone-id
     * @return 调度使用的固定时区
     */
    @Bean
    public ZoneId taskFlowZoneId(SchedulerProperties properties) {
        return ZoneId.of(properties.getZoneId());
    }
}
