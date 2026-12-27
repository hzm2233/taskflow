package com.taskflow.common.metrics;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 业务指标注册与标签测试。
 */
class TaskFlowMetricsTest {

    @Test
    void shouldRecordMetricsWithExpectedNamesAndTags() {
        SimpleMeterRegistry registry = new SimpleMeterRegistry();
        TaskFlowMetrics metrics = new TaskFlowMetrics(registry);

        metrics.recordDueJobsScanned(3);
        metrics.recordTrigger("created");
        metrics.recordOutboxPublish("success");
        metrics.recordExecution("loadSuccessHandler", "success");
        metrics.updateOutboxBacklog(7, 12);

        assertThat(registry.get("taskflow.jobs.due.scanned").counter().count())
                .isEqualTo(3.0);
        assertThat(registry.get("taskflow.jobs.triggered")
                .tag("result", "created").counter().count()).isEqualTo(1.0);
        assertThat(registry.get("taskflow.execution.finished")
                .tag("handler", "loadSuccessHandler")
                .tag("outcome", "success").counter().count()).isEqualTo(1.0);
        assertThat(registry.get("taskflow.outbox.pending").gauge().value())
                .isEqualTo(7.0);
        assertThat(registry.get("taskflow.outbox.oldest.pending.seconds").gauge().value())
                .isEqualTo(12.0);
    }
}
