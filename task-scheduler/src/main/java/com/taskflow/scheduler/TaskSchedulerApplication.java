package com.taskflow.scheduler;

import com.taskflow.scheduler.config.OutboxProperties;
import com.taskflow.scheduler.config.RecoveryProperties;
import com.taskflow.scheduler.config.RetryProperties;
import com.taskflow.scheduler.config.SchedulerProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Scheduler 服务启动类。
 *
 * <p>负责扫描整个 com.taskflow 包、开启 @Scheduled 定时任务，并注册调度扫描、
 * Outbox 发布、重试派发与超时恢复四组配置属性。</p>
 */
// 扫描 com.taskflow 下的公共组件与 DAO，保证 Mapper/工具类可被注入。
@SpringBootApplication(scanBasePackages = "com.taskflow")
// 启用定时任务，Cron 扫描、Outbox 发布、重试与恢复都依赖该注解。
@EnableScheduling
// 显式绑定各 @ConfigurationProperties 前缀，启动即完成配置校验与装配。
@EnableConfigurationProperties({
        SchedulerProperties.class,
        OutboxProperties.class,
        RetryProperties.class,
        RecoveryProperties.class
})
public class TaskSchedulerApplication {

    /**
     * 服务入口：启动 Spring Boot 应用。
     *
     * @param args 命令行参数
     */
    public static void main(String[] args) {
        SpringApplication.run(TaskSchedulerApplication.class, args);
    }
}
