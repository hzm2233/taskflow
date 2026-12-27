package com.taskflow.admin;

import com.taskflow.admin.config.AdminProperties;
import com.taskflow.admin.config.DlqProperties;
import com.taskflow.admin.config.MallJobProperties;
import com.taskflow.admin.config.TaskFlowInternalProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * TaskFlow 管理服务启动类。
 */
@SpringBootApplication(scanBasePackages = "com.taskflow") // 扫描 com.taskflow 下所有模块提供的 Bean
@EnableScheduling // 开启 @Scheduled，用于定时修正 Worker 在线状态
@EnableConfigurationProperties({
        AdminProperties.class,
        DlqProperties.class,
        TaskFlowInternalProperties.class,
        MallJobProperties.class
}) // 绑定管理、DLQ 和内部集成配置
public class TaskAdminApplication {

    public static void main(String[] args) {
        // 启动 Spring Boot 应用
        SpringApplication.run(TaskAdminApplication.class, args);
    }
}
