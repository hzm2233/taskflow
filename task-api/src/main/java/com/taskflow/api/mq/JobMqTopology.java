package com.taskflow.api.mq;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;

/**
 * 任务 MQ 拓扑。scheduler 与 worker 各自声明同一个 Declarables，保证参数一致。
 */
public final class JobMqTopology {

    // 工具类只提供静态声明方法，禁止实例化
    private JobMqTopology() {
    }

    /**
     * 声明任务相关的 RabbitMQ 拓扑。
     *
     * <p>scheduler 与 worker 启动时都会调用本方法；RabbitMQ 对同名同参数的声明是幂等的，
     * 因此两端必须保持参数完全一致，否则会出现 PRECONDITION_FAILED。</p>
     *
     * @return 交换机、队列、绑定等声明集合，交给 Spring AMQP 在启动时创建
     */
    public static Declarables declarables() {
        // 业务主题交换机：durable=true 持久化，autoDelete=false 不自动删除
        TopicExchange jobExchange = new TopicExchange(MqConstants.JOB_EXCHANGE, true, false);

        // 派发队列：持久化，并指定死信交换机/路由键，被拒绝或过期的消息转投死信
        Queue dispatchQueue = QueueBuilder.durable(MqConstants.JOB_DISPATCH_QUEUE)
                .deadLetterExchange(MqConstants.JOB_DLX)
                .deadLetterRoutingKey(MqConstants.JOB_DEAD_ROUTING_KEY)
                .build();

        // 绑定：路由键为 job.dispatch 的消息进入派发队列
        Binding dispatchBinding = BindingBuilder.bind(dispatchQueue)
                .to(jobExchange)
                .with(MqConstants.JOB_DISPATCH_ROUTING_KEY);

        // 压测队列使用独立死信路由，压测失败不会进入 Mall 业务任务的死信队列。
        Queue loadtestQueue = QueueBuilder.durable(MqConstants.JOB_LOADTEST_QUEUE)
                .deadLetterExchange(MqConstants.JOB_DLX)
                .deadLetterRoutingKey(MqConstants.JOB_LOADTEST_DEAD_ROUTING_KEY)
                .build();
        Binding loadtestBinding = BindingBuilder.bind(loadtestQueue)
                .to(jobExchange)
                .with(MqConstants.JOB_LOADTEST_ROUTING_KEY);

        // 死信交换机：Direct 类型，按精确路由键把死信投递到死信队列
        DirectExchange deadLetterExchange = new DirectExchange(MqConstants.JOB_DLX, true, false);

        // 死信队列：持久化保存无法正常消费的消息，便于人工排查与补偿
        Queue deadQueue = QueueBuilder.durable(MqConstants.JOB_DEAD_QUEUE).build();

        // 绑定：死信路由键 job.dead 的消息进入死信队列
        Binding deadBinding = BindingBuilder.bind(deadQueue)
                .to(deadLetterExchange)
                .with(MqConstants.JOB_DEAD_ROUTING_KEY);

        // 压测死信队列与业务死信队列分开，便于压测后单独检查和清理。
        Queue loadtestDeadQueue = QueueBuilder.durable(MqConstants.JOB_LOADTEST_DEAD_QUEUE).build();
        Binding loadtestDeadBinding = BindingBuilder.bind(loadtestDeadQueue)
                .to(deadLetterExchange)
                .with(MqConstants.JOB_LOADTEST_DEAD_ROUTING_KEY);

        // 一次性声明全部组件，保证交换机先于队列和绑定被创建
        return new Declarables(jobExchange, dispatchQueue, dispatchBinding,
                loadtestQueue, loadtestBinding,
                deadLetterExchange, deadQueue, deadBinding,
                loadtestDeadQueue, loadtestDeadBinding);
    }
}
