package com.taskflow.worker.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 任务执行线程池配置，前缀 taskflow.executor。
 */
@Data
@ConfigurationProperties(prefix = "taskflow.executor")
public class ExecutorProperties {

    /** 核心线程数，默认 8。 */
    private int coreSize = 8;

    /** 最大线程数，默认 16。 */
    private int maxSize = 16;

    /** 有界任务队列容量，默认 100；满后拒绝并交由上层按可重试失败处理。 */
    private int queueCapacity = 100;

    /** 非核心线程空闲存活秒数，默认 60。 */
    private long keepAliveSeconds = 60L;
}
