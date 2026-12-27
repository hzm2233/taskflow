package com.taskflow.scheduler.outbox;

import com.taskflow.api.message.JobDispatchMessage;
import com.taskflow.api.mq.JobGroupRouting;
import com.taskflow.api.mq.MqConstants;
import com.taskflow.common.util.JsonUtils;
import com.taskflow.dao.entity.JobOutboxDO;
import com.taskflow.scheduler.config.OutboxProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.core.ReturnedMessage;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * 发送 Outbox 消息并等待 Publisher Confirm / Returned。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RabbitMessageSender {

    private final RabbitTemplate rabbitTemplate;
    private final OutboxProperties properties;

    /**
     * 发送一条 Outbox 消息并等待 Confirm/Returned。
     *
     * <p>不抛异常：所有发送失败都转换为 SendResult，由 Publisher 决定退避/FAILED。</p>
     *
     * @param outbox 待发送的 Outbox 记录，payload 为 JobDispatchMessage 的 JSON
     * @return 发送结果；成功表示 Confirm ACK 且未被退回
     */
    public SendResult send(JobOutboxDO outbox) {
        // 1. 构造持久化 JSON 消息，消息头保留业务关联信息。
        MessageProperties messageProperties = new MessageProperties();
        // JSON + UTF-8：消费端按统一格式反序列化。
        messageProperties.setContentType(MessageProperties.CONTENT_TYPE_JSON);
        messageProperties.setContentEncoding(StandardCharsets.UTF_8.name());
        // PERSISTENT：Broker 持久化消息，降低宕机丢消息风险。
        messageProperties.setDeliveryMode(MessageDeliveryMode.PERSISTENT);
        // messageId 使用事件 ID，便于追踪与去重。
        messageProperties.setMessageId(outbox.getEventId());
        // correlationId 使用执行 ID，把同一次执行的多次尝试关联起来。
        messageProperties.setCorrelationId(outbox.getExecutionId());
        messageProperties.setTimestamp(new Date());
        // 事件类型与重试次数随消息下发，消费端可用于路由与幂等判断。
        messageProperties.setHeader(MqConstants.HEADER_EVENT_TYPE, outbox.getEventType());
        messageProperties.setHeader(MqConstants.HEADER_RETRY_COUNT, outbox.getAttemptNo());
        // 消费者据此反序列化为 JobDispatchMessage，避免类型推断依赖。
        messageProperties.setHeader(MqConstants.HEADER_MESSAGE_TYPE, JobDispatchMessage.class.getName());

        Message message = new Message(
                outbox.getPayload().getBytes(StandardCharsets.UTF_8), messageProperties);
        // CorrelationData 的 id 与 messageId 一致，用于关联 Confirm。
        CorrelationData correlationData = new CorrelationData(outbox.getEventId());

        try {
            // 路由准备：从执行快照解析任务组；旧消息没有 jobGroup 时自动回退 DEFAULT。
            JobDispatchMessage dispatchMessage = JsonUtils.fromJson(
                    outbox.getPayload(), JobDispatchMessage.class);
            String routingKey = JobGroupRouting.dispatchRoutingKey(dispatchMessage.getJobGroup());

            // 2. 发送；mandatory=true + ReturnsCallback 时，不可路由会通过 Returned 返回。
            rabbitTemplate.send(MqConstants.JOB_EXCHANGE, routingKey,
                    message, correlationData);

            // 3. 等待 Broker Confirm，超时按失败处理（可能已发送，依靠消费幂等兜底）。
            CorrelationData.Confirm confirm = correlationData.getFuture()
                    .get(properties.getConfirmTimeoutMs(), TimeUnit.MILLISECONDS);
            if (confirm == null) {
                return SendResult.failed("publisher confirm missing");
            }
            if (!confirm.isAck()) {
                return SendResult.failed("publisher nack: " + confirm.getReason());
            }

            // 4. Confirm ACK 仍可能不可路由，必须检查 Returned。
            ReturnedMessage returned = correlationData.getReturned();
            if (returned != null) {
                return SendResult.failed("message unroutable: " + returned.getReplyText()
                        + ", exchange=" + returned.getExchange()
                        + ", routingKey=" + returned.getRoutingKey());
            }
            // Confirm ACK 且没有 Returned，视为本次投递成功。
            return SendResult.ok();
        } catch (TimeoutException e) {
            return SendResult.failed("publisher confirm timeout after "
                    + properties.getConfirmTimeoutMs() + "ms");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return SendResult.failed("publisher interrupted");
        } catch (ExecutionException e) {
            Throwable cause = e.getCause() == null ? e : e.getCause();
            return SendResult.failed("publisher confirm failed: " + cause);
        } catch (AmqpException e) {
            return SendResult.failed("amqp error: " + e.getMessage());
        } catch (Exception e) {
            log.warn("unexpected send error, eventId={}", outbox.getEventId(), e);
            return SendResult.failed("unexpected error: " + e.getMessage());
        }
    }
}
