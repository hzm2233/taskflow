package com.taskflow.admin.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.ZoneId;

/**
 * Admin 侧的显式时区。Cron 校验与下一次触发计算必须使用该 Bean。
 */
@Configuration
public class AdminTimeConfig {

    /**
     * 将配置中的 zoneId 转换为 ZoneId Bean，供 Cron 计算注入。
     */
    @Bean
    public ZoneId adminZoneId(AdminProperties properties) {
        // 按配置的时区字符串创建 ZoneId；非法值会在启动时直接失败
        return ZoneId.of(properties.getZoneId());
    }
}
