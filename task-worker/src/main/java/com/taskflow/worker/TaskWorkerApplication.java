package com.taskflow.worker;

import com.taskflow.worker.config.ExecutorProperties;
import com.taskflow.worker.config.MallIntegrationProperties;
import com.taskflow.worker.config.WorkerProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * TaskFlow Worker 启动类。
 *
 * <p>Worker 负责从 RabbitMQ 消费任务派发消息、抢占执行权、调用业务 Handler 执行，
 * 并把执行结果与业务日志写回数据库。</p>
 *
 * <ul>
 *   <li>{@code scanBasePackages = "com.taskflow"}：跨模块扫描 api/common/dao 等共享包下的 Bean。</li>
 *   <li>{@code @EnableScheduling}：启用心跳定时任务（WorkerHeartbeatService#heartbeat）。</li>
 *   <li>{@code @EnableConfigurationProperties}：把 taskflow.worker / taskflow.executor
 *       前缀配置绑定为强类型对象。</li>
 * </ul>
 */
@SpringBootApplication(scanBasePackages = "com.taskflow")
@EnableScheduling
@EnableConfigurationProperties({
        WorkerProperties.class,
        ExecutorProperties.class,
        MallIntegrationProperties.class
})
public class TaskWorkerApplication {

    /**
     * 应用入口：启动 Spring 容器，拉起 MQ 消费者与心跳定时任务。
     *
     * @param args 命令行参数
     */
    public static void main(String[] args) {
        SpringApplication.run(TaskWorkerApplication.class, args);
    }
}
