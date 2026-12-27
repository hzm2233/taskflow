package com.taskflow.admin.vo;

import lombok.Builder;
import lombok.Data;

import java.util.Map;

/**
 * 死信消息视图。字段来自 RabbitMQ Management API 的消息属性，
 * 以及 payload 中解析出的 JobDispatchMessage。
 */
@Data
@Builder
public class DlqMessageVO {

    /** 消息唯一 ID：优先取消息体，缺失时回退到消息属性的 message_id。 */
    private String messageId;

    /** 所属执行 ID：优先取消息体，缺失时回退到消息属性的 correlation_id。 */
    private String executionId;

    /** 任务 ID，从 payload 解析；格式非法时为 null。 */
    private Long jobId;

    /** 任务名称快照，从 payload 解析。 */
    private String jobName;

    /** Worker 端 Handler 名称快照，从 payload 解析。 */
    private String handlerName;

    /** 该次投递已消耗的重试次数，从 payload 解析。 */
    private Integer retryCount;

    /** 是否为 Broker 重新投递的消息。 */
    private Boolean redelivered;

    /** 死信消息最初投递的交换机。 */
    private String exchange;

    /** 死信消息最初使用的路由键。 */
    private String routingKey;

    /**
     * 原始消息体 JSON 字符串，前端可展开查看。
     */
    private String payload;

    /** 原始消息头属性，重放时原样带回。 */
    private Map<String, Object> headers;
}
