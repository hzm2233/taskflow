package com.taskflow.scheduler.config;

import com.taskflow.api.mq.JobMqTopology;
import com.taskflow.common.util.JsonUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Scheduler 作为生产者声明拓扑并配置 JSON 消息转换器。
 */
@Slf4j
@Configuration
public class RabbitPublisherConfig {

    /**
     * 声明 Job 相关的交换机、队列与绑定（生产端幂等声明，已存在则复用）。
     *
     * @return 一次性注册的 MQ 拓扑声明集合
     */
    @Bean
    public Declarables jobTopology() {
        return JobMqTopology.declarables();
    }

    /**
     * 使用统一的 JsonUtils.MAPPER 序列化消息，保证生产端与消费端 JSON 格式一致。
     *
     * @return Jackson JSON 消息转换器
     */
    @Bean
    public MessageConverter jsonMessageConverter() {
        return new Jackson2JsonMessageConverter(JsonUtils.MAPPER);
    }

    /**
     * 消息不可路由时记录日志；具体投递失败仍以 CorrelationData.getReturned() 为准。
     */
    @Bean
    public RabbitTemplate.ReturnsCallback returnedMessageCallback() {
        return returned -> log.warn(
                "RabbitMQ returned message: exchange={}, routingKey={}, replyCode={}, replyText={}",
                returned.getExchange(), returned.getRoutingKey(),
                returned.getReplyCode(), returned.getReplyText());
    }
}
