package com.taskflow.worker.config;

import com.taskflow.api.mq.JobMqTopology;
import com.taskflow.common.util.JsonUtils;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.support.converter.DefaultJackson2JavaTypeMapper;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Worker 作为消费者声明同一套拓扑，并配置 JSON 消息转换器。
 *
 * <p>交换机、队列、死信绑定由 JobMqTopology 统一定义，与生产端保持完全一致，
 * 避免因拓扑差异导致消息无法路由。</p>
 */
@Configuration
public class RabbitTopologyConfig {

    /**
     * 声明任务派发所需的交换机、队列、死信队列及绑定。
     *
     * @return 可一次性批量声明的拓扑集合
     */
    @Bean
    public Declarables jobTopology() {
        return JobMqTopology.declarables();
    }

    /**
     * JSON 消息转换器：按消息头中的类型信息反序列化为具体消息类。
     *
     * @return Jackson 消息转换器
     */
    @Bean
    public MessageConverter jsonMessageConverter() {
        // 复用全局 JsonUtils.MAPPER，保证与生产端序列化规则一致。
        Jackson2JsonMessageConverter converter = new Jackson2JsonMessageConverter(JsonUtils.MAPPER);
        DefaultJackson2JavaTypeMapper typeMapper = new DefaultJackson2JavaTypeMapper();
        // 白名单信任包：只允许反序列化为任务消息类，防止恶意类型注入。
        typeMapper.setTrustedPackages("com.taskflow.api.message");
        converter.setJavaTypeMapper(typeMapper);
        return converter;
    }
}
