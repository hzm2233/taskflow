package com.taskflow.scheduler.routing;

import com.taskflow.api.mq.JobGroupRouting;
import com.taskflow.api.mq.MqConstants;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 任务组路由规则测试。
 */
class JobGroupRoutingTest {

    @Test
    void loadtestGroupShouldUseIsolatedQueueAndRoutingKey() {
        assertThat(JobGroupRouting.dispatchQueue("LOADTEST"))
                .isEqualTo(MqConstants.JOB_LOADTEST_QUEUE);
        assertThat(JobGroupRouting.dispatchRoutingKey("loadtest"))
                .isEqualTo(MqConstants.JOB_LOADTEST_ROUTING_KEY);
        assertThat(JobGroupRouting.deadRoutingKey("LOADTEST"))
                .isEqualTo(MqConstants.JOB_LOADTEST_DEAD_ROUTING_KEY);
    }

    @Test
    void defaultAndLegacyGroupsShouldUseBusinessQueue() {
        assertThat(JobGroupRouting.dispatchQueue("DEFAULT"))
                .isEqualTo(MqConstants.JOB_DISPATCH_QUEUE);
        assertThat(JobGroupRouting.dispatchQueue(null))
                .isEqualTo(MqConstants.JOB_DISPATCH_QUEUE);
        assertThat(JobGroupRouting.normalize("legacy-group")).isEqualTo("DEFAULT");
    }
}
