package com.taskflow.worker.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.ZoneId;

/**
 * Worker 的时间计算统一使用显式时区，与调度端保持一致。
 */
@Configuration
public class WorkerTimeConfig {

    /**
     * 注册 ZoneId Bean，供结果写回与心跳计算时间使用。
     *
     * @param properties Worker 配置
     * @return 配置的时区对象
     */
    @Bean
    public ZoneId workerZoneId(WorkerProperties properties) {
        return ZoneId.of(properties.getZoneId());
    }
}
