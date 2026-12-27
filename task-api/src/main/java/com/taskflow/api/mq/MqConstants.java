package com.taskflow.api.mq;

/**
 * RabbitMQ 常量。生产者和消费者必须使用完全相同的声明参数。
 */
public final class MqConstants {

    /** 任务主题交换机名称，生产者发送消息时使用。 */
    public static final String JOB_EXCHANGE = "taskflow.job.exchange";
    /** 任务派发队列名称，Worker 从该队列消费任务消息。 */
    public static final String JOB_DISPATCH_QUEUE = "taskflow.job.dispatch.queue";
    /** 派发路由键，交换机据此把消息路由到派发队列。 */
    public static final String JOB_DISPATCH_ROUTING_KEY = "job.dispatch";
    /** 压测任务专用派发队列，避免压测流量挤占 Mall 等业务任务。 */
    public static final String JOB_LOADTEST_QUEUE = "taskflow.job.loadtest.queue";
    /** 压测任务路由键，由任务组 LOADTEST 使用。 */
    public static final String JOB_LOADTEST_ROUTING_KEY = "job.dispatch.loadtest";

    /** 死信交换机名称，接收被拒绝、过期或队列溢出的消息。 */
    public static final String JOB_DLX = "taskflow.job.dlx";
    /** 死信队列名称，存放无法正常消费的消息。 */
    public static final String JOB_DEAD_QUEUE = "taskflow.job.dead.queue";
    /** 死信路由键，用于把死信精确投递到死信队列。 */
    public static final String JOB_DEAD_ROUTING_KEY = "job.dead";
    /** 压测任务专用死信队列，隔离压测异常与业务死信。 */
    public static final String JOB_LOADTEST_DEAD_QUEUE = "taskflow.job.loadtest.dead.queue";
    /** 压测死信路由键。 */
    public static final String JOB_LOADTEST_DEAD_ROUTING_KEY = "job.dead.loadtest";

    /** Outbox 事件类型：任务派发，写入 outbox 表时标识事件种类。 */
    public static final String EVENT_TYPE_JOB_DISPATCH = "JOB_DISPATCH";

    /** 消息头：事件类型，消费者可据此区分不同业务消息。 */
    public static final String HEADER_EVENT_TYPE = "x-event-type";
    /** 消息头：当前重试次数，与消息体 retryCount 对应。 */
    public static final String HEADER_RETRY_COUNT = "x-retry-count";
    /**
     * Spring AMQP JSON 转换器类型头，消费者可据此反序列化为 JobDispatchMessage。
     */
    public static final String HEADER_MESSAGE_TYPE = "__TypeId__";

    // 纯常量类，禁止实例化
    private MqConstants() {
    }
}
