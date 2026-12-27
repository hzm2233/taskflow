package com.taskflow.admin.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 死信队列管理配置。
 *
 * <p>Admin 不参与业务消息发布，这里只通过 RabbitMQ Management HTTP API 做运维操作：
 * 查看死信、人工重放。管理 API 使用 15672 端口，与 AMQP 5672 分离。</p>
 */
@Data
@ConfigurationProperties(prefix = "taskflow.dlq") // 对应 application.yml 中的 taskflow.dlq 节点
public class DlqProperties {

    /**
     * 是否启用 DLQ 管理接口。关闭后 Controller 仍存在，但 Service 会拒绝操作。
     */
    private boolean enabled = true;

    /**
     * RabbitMQ Management HTTP API 地址，例如 http://localhost:15672。
     */
    private String managementUrl = "http://localhost:15672";

    /** Management API 用户名。 */
    private String username = "taskflow";

    /**
     * Management API 密码。
     * 默认值仅用于本地开发，生产环境应通过 RABBITMQ_PASSWORD 环境变量注入。
     */
    private String password = "taskflow";

    /**
     * RabbitMQ vhost，默认 "/"。
     */
    private String vhost = "/";

    /**
     * 死信队列名称。
     */
    private String deadQueue = "taskflow.job.dead.queue";

    /**
     * 正常任务交换机。
     */
    private String exchange = "taskflow.job.exchange";

    /**
     * 重放时使用的正常路由键。
     */
    private String routingKey = "job.dispatch";

    /**
     * 死信交换机，重放失败时用于把消息退回 DLQ。
     */
    private String deadLetterExchange = "taskflow.job.dlx";

    /**
     * 死信路由键。
     */
    private String deadRoutingKey = "job.dead";

    /**
     * 单次最多查看多少条死信，Controller 会限制在 1~100。
     */
    private int listLimit = 50;

    /** 连接 Management API 的超时时间（毫秒）。 */
    private int connectTimeoutMs = 3000;

    /** 读取 Management API 响应的超时时间（毫秒）。 */
    private int readTimeoutMs = 5000;
}
