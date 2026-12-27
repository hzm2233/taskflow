package com.taskflow.admin.service.impl;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.taskflow.admin.config.DlqProperties;
import com.taskflow.admin.service.DlqService;
import com.taskflow.admin.vo.DlqMessageVO;
import com.taskflow.admin.vo.DlqReplayResultVO;
import com.taskflow.api.message.JobDispatchMessage;
import com.taskflow.common.exception.BizException;
import com.taskflow.common.exception.ErrorCode;
import com.taskflow.common.util.JsonUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 基于 RabbitMQ Management HTTP API 的 DLQ 管理。
 *
 * <p>查看使用 ack_requeue_true（只读，不消费）；重放使用 ack_requeue_false（消费一条）
 * 并把消息重新发布到正常交换机。重放失败会尽力退回死信队列。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DlqServiceImpl implements DlqService {

    /** 单次查看死信的最大条数。 */
    private static final int MAX_LIST_LIMIT = 100;

    private final DlqProperties properties; // DLQ 相关配置（地址、队列名、交换机等）
    private final RestTemplate dlqRestTemplate; // 只访问 Management API 的 HTTP 客户端

    /**
     * 查看死信消息：ack_requeue_true 读取后消息仍保留在队列。
     */
    @Override
    public List<DlqMessageVO> list(int limit) {
        ensureEnabled(); // 功能开关关闭时直接拒绝
        int effectiveLimit = Math.min(Math.max(1, limit), MAX_LIST_LIMIT); // 条数限制在 1~100

        JsonNode messages;
        try {
            // ack_requeue_true：查看后消息仍留在 DLQ，不会消费。
            messages = postForJson(queueGetUrl(), getBody(effectiveLimit, "ack_requeue_true"));
        } catch (HttpClientErrorException.NotFound e) {
            // 队列尚未创建（例如从未产生死信）时返回空列表，而不是 500。
            return Collections.emptyList();
        } catch (RestClientException e) {
            // 其他 HTTP 异常统一转为内部错误，附带原因便于排查
            throw new BizException(ErrorCode.INTERNAL_ERROR,
                    "RabbitMQ 管理接口调用失败: " + e.getMessage());
        }

        // 响应不是数组时视为空队列
        if (messages == null || !messages.isArray()) {
            return Collections.emptyList();
        }
        List<DlqMessageVO> result = new ArrayList<>(messages.size());
        // 逐条消息转换为前端 VO
        for (JsonNode node : messages) {
            result.add(toVO(node));
        }
        return result;
    }

    /**
     * 取出最早的一条死信并重新发布到正常交换机。
     */
    @Override
    public DlqReplayResultVO replayOne() {
        ensureEnabled(); // 功能开关关闭时直接拒绝

        JsonNode messages;
        try {
            // ack_requeue_false：取出并确认一条消息，接下来必须重新发布。
            messages = postForJson(queueGetUrl(), getBody(1, "ack_requeue_false"));
        } catch (HttpClientErrorException.NotFound e) {
            // 队列不存在说明没有可重放的消息
            throw new BizException(ErrorCode.CONFLICT, "死信队列不存在或为空");
        } catch (RestClientException e) {
            throw new BizException(ErrorCode.INTERNAL_ERROR,
                    "RabbitMQ 管理接口调用失败: " + e.getMessage());
        }

        // 取不到消息时按冲突处理，提示队列为空
        if (messages == null || !messages.isArray() || messages.isEmpty()) {
            throw new BizException(ErrorCode.CONFLICT, "死信队列为空");
        }

        JsonNode node = messages.get(0); // 取最早的一条
        String payload = text(node, "payload"); // 原始消息体
        // 没有 payload 无法重放，直接报内部错误
        if (payload == null || payload.isBlank()) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "死信消息缺少 payload");
        }

        JsonNode propsNode = node.path("properties"); // 原始消息属性
        Map<String, Object> publishProperties = toPublishProperties(propsNode); // 转为可发布的属性
        JobDispatchMessage message = parseMessage(payload); // 尝试解析业务消息

        // 优先使用业务消息中的 messageId/executionId，方便前端展示与排查。
        String messageId = message != null && message.getMessageId() != null
                ? message.getMessageId() : text(propsNode, "message_id");
        String executionId = message != null && message.getExecutionId() != null
                ? message.getExecutionId() : text(propsNode, "correlation_id");

        boolean routed;
        try {
            // 重新投递到正常交换机，Worker 会按 executionId + retryCount 幂等处理。
            routed = publish(properties.getExchange(), properties.getRoutingKey(),
                    payload, publishProperties);
        } catch (RestClientException e) {
            // 发布异常：尝试退回死信队列，并抛出明确错误
            log.error("dlq replay publish failed, messageId={}, executionId={}",
                    messageId, executionId, e);
            handleReplayFailure(payload, publishProperties, messageId, executionId, e.getMessage());
            return null; // handleReplayFailure 总是抛异常，这里仅为编译可达性
        }

        // 交换机没有路由到任何队列，同样视为重放失败
        if (!routed) {
            log.warn("dlq replay not routed, messageId={}, executionId={}", messageId, executionId);
            handleReplayFailure(payload, publishProperties, messageId, executionId,
                    "主交换机未路由该消息");
        }

        log.info("dlq message replayed, messageId={}, executionId={}", messageId, executionId);
        // 重放成功：返回消息标识，replayed=true
        return DlqReplayResultVO.builder()
                .messageId(messageId)
                .executionId(executionId)
                .replayed(true)
                .build();
    }

    /**
     * 重放失败时尝试把消息退回 DLQ；如果退回失败，明确告知可能丢失。
     */
    private void handleReplayFailure(String payload,
                                     Map<String, Object> publishProperties,
                                     String messageId,
                                     String executionId,
                                     String reason) {
        boolean restored;
        try {
            // 把消息重新投回死信交换机，避免重放失败后消息丢失
            restored = publish(properties.getDeadLetterExchange(), properties.getDeadRoutingKey(),
                    payload, publishProperties);
        } catch (RestClientException e) {
            // 退回也失败：消息已从原队列确认，存在丢失风险
            log.error("dlq restore failed too, messageId={}, executionId={}",
                    messageId, executionId, e);
            throw new BizException(ErrorCode.INTERNAL_ERROR,
                    "重放失败且退回死信队列失败，消息可能丢失: " + reason);
        }

        // 成功退回死信队列
        if (restored) {
            throw new BizException(ErrorCode.INTERNAL_ERROR,
                    "重放失败，消息已退回死信队列: " + reason);
        }
        // 退回交换机也未路由，消息同样可能丢失
        throw new BizException(ErrorCode.INTERNAL_ERROR,
                "重放失败且退回死信队列未路由，消息可能丢失: " + reason);
    }

    /**
     * 调用 Management API 的 publish 接口。
     *
     * @return true 表示 exchange 根据 routingKey 成功路由到至少一个队列
     */
    private boolean publish(String exchange,
                            String routingKey,
                            String payload,
                            Map<String, Object> publishProperties) {
        // 拼接 publish 接口 URL；vhost/exchange 都需要 URL 编码
        String url = baseUrl() + "/api/exchanges/" + encode(properties.getVhost())
                + "/" + encode(exchange) + "/publish";
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("properties", publishProperties); // 保留原消息属性（持久化、headers 等）
        body.put("routing_key", routingKey); // 恢复原路由键
        body.put("payload", payload); // 原始消息体
        body.put("payload_encoding", "string"); // 消息体按字符串发送

        JsonNode response = postForJson(url, body);
        // 只有 routed=true 才表示至少命中一个队列
        return response != null && response.path("routed").asBoolean(false);
    }

    /**
     * 将 Management API 返回的 message 节点转换为前端 VO。
     */
    private DlqMessageVO toVO(JsonNode node) {
        String payload = text(node, "payload"); // 原始消息体
        JsonNode props = node.path("properties"); // 消息属性
        JobDispatchMessage message = parseMessage(payload); // 解析业务消息，失败则为 null

        // 业务字段优先，属性字段兜底；解析失败时对应字段为 null
        return DlqMessageVO.builder()
                .messageId(message != null && message.getMessageId() != null
                        ? message.getMessageId() : text(props, "message_id"))
                .executionId(message != null && message.getExecutionId() != null
                        ? message.getExecutionId() : text(props, "correlation_id"))
                .jobId(message == null ? null : message.getJobId())
                .jobName(message == null ? null : message.getJobName())
                .handlerName(message == null ? null : message.getHandlerName())
                .retryCount(message == null ? null : message.getRetryCount())
                .redelivered(node.path("redelivered").asBoolean(false)) // Broker 是否重投递
                .exchange(text(node, "exchange")) // 原交换机
                .routingKey(text(node, "routing_key")) // 原路由键
                .payload(payload) // 原始 JSON，前端可展开
                .headers(toHeaders(props.path("headers"))) // 原消息头
                .build();
    }

    /**
     * 保留原消息属性（message_id、correlation_id、headers 等），并强制持久化与 JSON 类型。
     */
    private Map<String, Object> toPublishProperties(JsonNode propsNode) {
        Map<String, Object> map = new LinkedHashMap<>();
        if (propsNode != null && propsNode.isObject()) {
            try {
                // Jackson 通用转换：属性结构不固定，转为 Map 保留全部字段
                map = JsonUtils.MAPPER.convertValue(propsNode,
                        new TypeReference<Map<String, Object>>() {
                        });
            } catch (IllegalArgumentException e) {
                // 属性结构异常时退化为空属性，不阻塞重放
                log.warn("failed to convert dlq message properties, use empty properties", e);
                map = new LinkedHashMap<>();
            }
        }
        // 重放到正常队列时必须保持持久化，避免 Broker 重启丢消息。
        map.put("delivery_mode", 2); // 2 = persistent
        map.put("content_type", "application/json"); // Worker 按 JSON 解析
        return map;
    }

    /**
     * 将 headers 节点转为 Map；结构非法时返回空 Map。
     */
    private Map<String, Object> toHeaders(JsonNode headersNode) {
        if (headersNode == null || !headersNode.isObject()) {
            return Collections.emptyMap();
        }
        try {
            return JsonUtils.MAPPER.convertValue(headersNode,
                    new TypeReference<Map<String, Object>>() {
                    });
        } catch (IllegalArgumentException e) {
            return Collections.emptyMap();
        }
    }

    /**
     * 尝试把 payload 解析为 JobDispatchMessage。
     */
    private JobDispatchMessage parseMessage(String payload) {
        if (payload == null || payload.isBlank()) {
            return null;
        }
        try {
            return JsonUtils.fromJson(payload, JobDispatchMessage.class);
        } catch (RuntimeException e) {
            // 死信可能来自格式错误消息，解析失败不应导致列表接口整体失败。
            log.debug("dlq payload is not a valid JobDispatchMessage, payload={}", payload);
            return null;
        }
    }

    /**
     * 安全读取 JSON 节点上的文本字段。
     */
    private String text(JsonNode node, String field) {
        if (node == null) {
            return null;
        }
        JsonNode value = node.get(field);
        // null 节点或 JSON null 都按 Java null 返回
        return value == null || value.isNull() ? null : value.asText();
    }

    /**
     * 构造 /get 接口请求体。
     */
    private Map<String, Object> getBody(int count, String ackMode) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("count", count); // 本次最多读取条数
        body.put("ackmode", ackMode); // ack_requeue_true / ack_requeue_false
        body.put("encoding", "auto"); // 自动识别 payload 编码
        body.put("truncate", 50000); // 单条 payload 最大截断长度
        return body;
    }

    /**
     * 向 Management API 发起 JSON POST，并带回 Basic Auth。
     */
    private JsonNode postForJson(String url, Map<String, Object> body) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON); // 请求体为 JSON
        headers.setBasicAuth(properties.getUsername(), properties.getPassword()); // Management API 认证

        HttpEntity<Map<String, Object>> entity = new HttpEntity<>(body, headers);
        // 使用URI而非String，避免RestTemplate把已编码的 %2F（vhost "/"）再次编码成 %252F。
        ResponseEntity<JsonNode> response =
                dlqRestTemplate.postForEntity(URI.create(url), entity, JsonNode.class);
        return response.getBody();
    }

    /**
     * 死信队列 /get 接口 URL。
     */
    private String queueGetUrl() {
        return baseUrl() + "/api/queues/" + encode(properties.getVhost())
                + "/" + encode(properties.getDeadQueue()) + "/get";
    }

    /**
     * 去掉配置地址末尾的斜杠，避免拼出双斜杠。
     */
    private String baseUrl() {
        String url = properties.getManagementUrl();
        while (url.endsWith("/")) {
            url = url.substring(0, url.length() - 1);
        }
        return url;
    }

    /**
     * URL 编码，专门修正空格与 vhost 的 "/"。
     */
    private String encode(String value) {
        // vhost "/" 必须编码为 %2F；URLEncoder 会把空格变 "+"，这里统一修正。
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }

    /**
     * 功能开关校验。
     */
    private void ensureEnabled() {
        if (!properties.isEnabled()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "DLQ 管理未启用");
        }
    }
}
