package com.taskflow.admin.service.impl;

import com.taskflow.admin.config.DlqProperties;
import com.taskflow.admin.vo.DlqMessageVO;
import com.taskflow.admin.vo.DlqReplayResultVO;
import com.taskflow.common.util.JsonUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

import java.net.URI;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * DLQ 管理服务的 HTTP 契约测试：不依赖真实 RabbitMQ。
 */
class DlqServiceImplTest {

    private MockRestServiceServer server; // 模拟 Management API 的服务端
    private DlqServiceImpl service; // 被测服务
    private String messagePayload; // 复用的合法 JobDispatchMessage JSON

    @BeforeEach
    void setUp() {
        // 1. 构造测试配置，指向模拟的 Management API
        DlqProperties properties = new DlqProperties();
        properties.setManagementUrl("http://rabbitmq:15672");
        properties.setUsername("taskflow");
        properties.setPassword("taskflow");
        properties.setVhost("/");
        properties.setDeadQueue("taskflow.job.dead.queue");
        properties.setExchange("taskflow.job.exchange");
        properties.setRoutingKey("job.dispatch");
        properties.setDeadLetterExchange("taskflow.job.dlx");
        properties.setDeadRoutingKey("job.dead");

        // 2. 用 MockRestServiceServer 绑定 RestTemplate，拦截 HTTP 请求
        RestTemplate restTemplate = new RestTemplate();
        server = MockRestServiceServer.bindTo(restTemplate).build();
        service = new DlqServiceImpl(properties, restTemplate);

        // 3. 准备一条合法的业务消息体，供各用例复用
        messagePayload = """
                {"messageId":"m1","executionId":"e1","jobId":10,"jobName":"demo",
                 "handlerName":"demoSuccessHandler","jobParams":"{}","retryCount":2,
                 "maxRetry":3,"timeoutSeconds":30,
                 "triggerTime":"2026-12-12T00:00:00+08:00",
                 "producedAt":"2026-12-12T00:00:00+08:00","traceId":"t1"}
                """.replace("\n", "").trim();
    }

    @Test
    void listReadsDlqWithoutConsuming() {
        // 模拟 Management API 返回一条死信
        String responseJson = JsonUtils.toJson(List.of(Map.of(
                "payload", messagePayload,
                "properties", Map.of(
                        "message_id", "m1",
                        "correlation_id", "e1",
                        "headers", Map.of("x-event-type", "JOB_DISPATCH")),
                "redelivered", true,
                "exchange", "taskflow.job.dlx",
                "routing_key", "job.dead")));

        // 断言请求 URL 与 ack_requeue_true 请求体，并返回模拟响应
        server.expect(requestTo(URI.create(
                        "http://rabbitmq:15672/api/queues/%2F/taskflow.job.dead.queue/get")))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().json(
                        "{\"count\":10,\"ackmode\":\"ack_requeue_true\","
                                + "\"encoding\":\"auto\",\"truncate\":50000}"))
                .andRespond(withSuccess(responseJson, MediaType.APPLICATION_JSON));

        // 调用查看接口
        List<DlqMessageVO> messages = service.list(10);

        // 校验返回条数与关键字段映射
        assertEquals(1, messages.size());
        DlqMessageVO message = messages.get(0);
        assertEquals("m1", message.getMessageId());
        assertEquals("e1", message.getExecutionId());
        assertEquals(10L, message.getJobId());
        assertEquals("demoSuccessHandler", message.getHandlerName());
        assertEquals(2, message.getRetryCount());
        assertTrue(message.getRedelivered());
        assertEquals("JOB_DISPATCH", message.getHeaders().get("x-event-type"));
        server.verify(); // 确认所有期望请求都已发生
    }

    @Test
    void listReturnsEmptyWhenQueueDoesNotExist() {
        // 模拟队列不存在：Management API 返回 404
        server.expect(requestTo(URI.create(
                        "http://rabbitmq:15672/api/queues/%2F/taskflow.job.dead.queue/get")))
                .andRespond(withStatus(HttpStatus.NOT_FOUND));

        // 服务应吞掉 404 并返回空列表
        assertTrue(service.list(10).isEmpty());
        server.verify();
    }

    @Test
    void replayConsumesOneAndRepublishesToJobExchange() {
        // 模拟取出一条死信时的响应
        String getResponse = JsonUtils.toJson(List.of(Map.of(
                "payload", messagePayload,
                "properties", Map.of(
                        "message_id", "m1",
                        "correlation_id", "e1",
                        "headers", Map.of("x-event-type", "JOB_DISPATCH")),
                "redelivered", true,
                "exchange", "taskflow.job.dlx",
                "routing_key", "job.dead")));

        // 第一次调用：ack_requeue_false 取出一条死信。
        server.expect(requestTo(URI.create(
                        "http://rabbitmq:15672/api/queues/%2F/taskflow.job.dead.queue/get")))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().json(
                        "{\"count\":1,\"ackmode\":\"ack_requeue_false\","
                                + "\"encoding\":\"auto\",\"truncate\":50000}"))
                .andRespond(withSuccess(getResponse, MediaType.APPLICATION_JSON));

        // 第二次调用：发布回 taskflow.job.exchange / job.dispatch。
        server.expect(requestTo(URI.create(
                        "http://rabbitmq:15672/api/exchanges/%2F/taskflow.job.exchange/publish")))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().string(org.hamcrest.Matchers.containsString(
                        "\"routing_key\":\"job.dispatch\"")))
                .andExpect(content().string(org.hamcrest.Matchers.containsString(
                        "\"payload_encoding\":\"string\"")))
                .andRespond(withSuccess("{\"routed\":true}", MediaType.APPLICATION_JSON));

        // 执行重放
        DlqReplayResultVO result = service.replayOne();

        // 校验重放成功与消息标识
        assertTrue(result.isReplayed());
        assertEquals("m1", result.getMessageId());
        assertEquals("e1", result.getExecutionId());
        server.verify();
    }
}
