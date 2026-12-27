package com.taskflow.worker.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestTemplate;

/**
 * Worker 调用 Mall 内部 HTTP 接口的客户端配置。
 *
 * <p>显式设置连接与读取超时，避免 Mall 卡顿时无限占用 Worker 任务线程。</p>
 */
@Configuration
public class RestTemplateConfig {

    /**
     * 构建带超时的 RestTemplate。
     *
     * @param properties Mall 集成配置
     * @return HTTP 客户端
     */
    @Bean
    public RestTemplate restTemplate(MallIntegrationProperties properties) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        // 建连超时只覆盖 TCP 建连阶段。
        factory.setConnectTimeout(properties.getConnectTimeoutMs());
        // 读取超时覆盖 Mall 业务查询与统计聚合耗时，应小于任务 timeoutSeconds。
        factory.setReadTimeout(properties.getReadTimeoutMs());
        return new RestTemplate(factory);
    }
}
