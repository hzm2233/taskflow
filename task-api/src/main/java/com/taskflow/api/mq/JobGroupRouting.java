package com.taskflow.api.mq;

import com.taskflow.common.constant.TaskFlowConstants;

import java.util.Locale;

/**
 * 任务组到 RabbitMQ 路由的映射。
 *
 * <p>路由规则集中在一处，Scheduler 发送消息、Worker 选择消费队列和管理端校验参数时
 * 使用相同规则，避免三个模块各自硬编码。</p>
 */
public final class JobGroupRouting {

    /** 工具类禁止实例化。 */
    private JobGroupRouting() {
    }

    /**
     * 规范化任务组；历史空值统一回退到 DEFAULT。
     *
     * @param jobGroup 数据库或请求中的任务组
     * @return DEFAULT 或 LOADTEST
     */
    public static String normalize(String jobGroup) {
        if (jobGroup == null || jobGroup.isBlank()) {
            return TaskFlowConstants.DEFAULT_JOB_GROUP;
        }
        String normalized = jobGroup.trim().toUpperCase(Locale.ROOT);
        // 当前只允许两个稳定组；未知旧值回退默认队列，保证升级前的历史消息仍可投递。
        return TaskFlowConstants.LOADTEST_JOB_GROUP.equals(normalized)
                ? TaskFlowConstants.LOADTEST_JOB_GROUP
                : TaskFlowConstants.DEFAULT_JOB_GROUP;
    }

    /**
     * 根据任务组选择派发路由键。
     */
    public static String dispatchRoutingKey(String jobGroup) {
        return TaskFlowConstants.LOADTEST_JOB_GROUP.equals(normalize(jobGroup))
                ? MqConstants.JOB_LOADTEST_ROUTING_KEY
                : MqConstants.JOB_DISPATCH_ROUTING_KEY;
    }

    /**
     * 根据任务组选择消费队列。
     */
    public static String dispatchQueue(String jobGroup) {
        return TaskFlowConstants.LOADTEST_JOB_GROUP.equals(normalize(jobGroup))
                ? MqConstants.JOB_LOADTEST_QUEUE
                : MqConstants.JOB_DISPATCH_QUEUE;
    }

    /**
     * 根据任务组选择死信路由键。
     */
    public static String deadRoutingKey(String jobGroup) {
        return TaskFlowConstants.LOADTEST_JOB_GROUP.equals(normalize(jobGroup))
                ? MqConstants.JOB_LOADTEST_DEAD_ROUTING_KEY
                : MqConstants.JOB_DEAD_ROUTING_KEY;
    }
}
