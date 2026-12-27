package com.taskflow.worker.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Worker 调用 Mall 内部接口的配置。
 */
@Data
@ConfigurationProperties(prefix = "taskflow.mall")
public class MallIntegrationProperties {

    /** Mall 后端基础地址，例如 http://mall-api:8080。 */
    private String baseUrl = "http://127.0.0.1:8080";

    /** 与 Mall 的 mall.internal.token 保持一致。 */
    private String internalToken = "";

    /** HTTP 建连超时（毫秒）。 */
    private int connectTimeoutMs = 3000;

    /** HTTP 读取超时（毫秒）。 */
    private int readTimeoutMs = 30000;
}
