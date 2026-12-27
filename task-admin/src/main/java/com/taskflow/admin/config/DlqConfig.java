package com.taskflow.admin.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestTemplate;

/**
 * DLQ 管理专用 HTTP 客户端。
 *
 * <p>只访问 RabbitMQ Management API，不创建 AMQP 连接，因此不会让 Admin 的健康检查
 * 依赖 RabbitMQ。</p>
 */
@Configuration
public class DlqConfig {

    /**
     * 创建只用于 DLQ 运维接口的 RestTemplate。
     */
    @Bean
    public RestTemplate dlqRestTemplate(DlqProperties properties) {
        // 简单的阻塞式 HTTP 客户端足够承载运维页面的低频请求。
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        // 连接超时：避免 Management API 不可达时请求线程长时间占用
        factory.setConnectTimeout(properties.getConnectTimeoutMs());
        // 读取超时：限制单次查询/重放的最长等待时间
        factory.setReadTimeout(properties.getReadTimeoutMs());
        // 使用带超时配置的工厂创建 RestTemplate
        return new RestTemplate(factory);
    }
}
