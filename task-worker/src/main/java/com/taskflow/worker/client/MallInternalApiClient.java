package com.taskflow.worker.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.taskflow.api.spi.NonRetryableJobException;
import com.taskflow.common.util.JsonUtils;
import com.taskflow.worker.config.MallIntegrationProperties;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestTemplate;

import java.util.Map;

/**
 * Worker 调用 Mall 内部接口的唯一出口。
 *
 * <p>集中处理基础地址、内部令牌、HTTP 异常和 Mall 统一响应结构，
 * 避免三个业务 Handler 各自复制一套易错逻辑。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MallInternalApiClient {

    /** Mall 统一响应中的成功业务码。 */
    private static final int MALL_SUCCESS_CODE = 200;

    private final RestTemplate restTemplate;
    private final MallIntegrationProperties properties;

    /**
     * 启动时检查关键令牌配置。
     *
     * <p>这里只告警而不阻止 Worker 启动：TaskFlow 仍可执行不依赖 Mall 的普通任务。
     * 但一旦 Mall 任务执行，缺少令牌会明确失败，而不是静默跳过。</p>
     */
    @PostConstruct
    public void warnIfTokenMissing() {
        if (!StringUtils.hasText(properties.getInternalToken())) {
            log.error("MALL_INTERNAL_TOKEN 未配置：Mall 支付核对、每日统计和超时关单任务将无法执行");
        }
    }

    /**
     * 向 Mall 发送 POST，并返回统一响应中的 data 节点。
     *
     * <p>网络错误、Mall 5xx 与未知业务码抛出普通异常，交给 TaskFlow 自动重试；
     * 401/403/400/404 等确定性错误抛出 {@link NonRetryableJobException}，避免无意义重试。</p>
     *
     * @param path Mall 内部接口路径，必须以 / 开头
     * @param body JSON 请求体
     * @return 响应中的 data 节点，可能为 MissingNode
     */
    public JsonNode post(String path, Map<String, Object> body) {
        // 1. 令牌缺失属于部署配置错误，重试也不会自行恢复。
        if (!StringUtils.hasText(properties.getInternalToken())) {
            throw new NonRetryableJobException(
                    "MALL_INTERNAL_TOKEN 未配置（配置项 taskflow.mall.internal-token），"
                            + "无法调用 Mall 内部接口");
        }

        String baseUrl = trimTrailingSlash(properties.getBaseUrl());
        String url = baseUrl + path;

        // 2. 每次请求都使用相同内部令牌；令牌只存在于请求头，不写日志。
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("X-Internal-Token", properties.getInternalToken());
        HttpEntity<Map<String, Object>> entity = new HttpEntity<>(body, headers);

        try {
            ResponseEntity<String> response = restTemplate.exchange(
                    url, HttpMethod.POST, entity, String.class);
            JsonNode root = parseBody(response.getBody());
            int code = root.path("code").asInt(-1);

            // 3. Mall 的业务异常通常仍使用 HTTP 200，必须检查响应体 code。
            if (code != MALL_SUCCESS_CODE) {
                String message = root.path("message").asText("Mall 返回未知错误");
                if (isNonRetryableBusinessCode(code)) {
                    throw new NonRetryableJobException(
                            "Mall 内部接口返回不可重试错误: url=" + path
                                    + ", code=" + code + ", message=" + message);
                }
                throw new IllegalStateException(
                        "Mall 内部接口返回失败: url=" + path
                                + ", code=" + code + ", message=" + message);
            }
            return root.path("data");
        } catch (HttpStatusCodeException e) {
            int status = e.getStatusCode().value();
            // 4. 401/403/普通 4xx 是确定性失败；408/429 仍值得退避重试。
            if (status >= 400 && status < 500 && status != 408 && status != 429) {
                throw new NonRetryableJobException(
                        "Mall 内部接口 HTTP 错误: status=" + status
                                + ", body=" + abbreviate(e.getResponseBodyAsString()),
                        e);
            }
            throw new IllegalStateException(
                    "Mall 内部接口 HTTP 可重试错误: status=" + status, e);
        } catch (ResourceAccessException e) {
            // 5. 建连/读取超时、连接拒绝等基础设施错误交给 TaskFlow 重试。
            log.warn("Mall internal API network error, url={}", path, e);
            throw new IllegalStateException("无法连接 Mall 内部接口: " + path, e);
        }
    }

    private JsonNode parseBody(String body) {
        if (!StringUtils.hasText(body)) {
            throw new IllegalStateException("Mall 内部接口返回空响应");
        }
        try {
            return JsonUtils.readTree(body);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("Mall 内部接口响应不是合法 JSON", e);
        }
    }

    private boolean isNonRetryableBusinessCode(int code) {
        return code == 400 || code == 401 || code == 403 || code == 404;
    }

    private String trimTrailingSlash(String value) {
        String result = value == null ? "" : value.trim();
        while (result.endsWith("/")) {
            result = result.substring(0, result.length() - 1);
        }
        return result;
    }

    private String abbreviate(String value) {
        if (value == null) {
            return "";
        }
        return value.length() <= 512 ? value : value.substring(0, 512) + "...";
    }
}
