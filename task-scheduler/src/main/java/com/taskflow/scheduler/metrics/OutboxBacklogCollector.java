package com.taskflow.scheduler.metrics;

import com.taskflow.common.metrics.TaskFlowMetrics;
import com.taskflow.dao.mapper.JobInfoMapper;
import com.taskflow.dao.mapper.JobOutboxMapper;
import com.taskflow.dao.query.OutboxBacklogStats;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDateTime;

/**
 * 定时采集 Outbox 积压快照。
 *
 * <p>Prometheus 抓取指标时只读取内存中的 Gauge，不触发数据库查询；
 * 本采集器默认每 5 秒查询一次，满足压测观察精度且不会给数据库造成明显压力。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OutboxBacklogCollector {

    private final JobInfoMapper jobInfoMapper;
    private final JobOutboxMapper jobOutboxMapper;
    private final TaskFlowMetrics metrics;

    /**
     * 查询 Outbox 积压并更新 Gauge；采集失败只记日志，不影响调度主流程。
     */
    @Scheduled(
            fixedDelayString = "${taskflow.metrics.outbox-collect-interval-ms:5000}",
            initialDelayString = "${taskflow.metrics.outbox-collect-initial-delay-ms:3000}"
    )
    public void collect() {
        try {
            // 1. 统一使用数据库时间，避免应用服务器时钟漂移造成等待时间失真。
            LocalDateTime now = jobInfoMapper.selectDbNow();
            OutboxBacklogStats stats = jobOutboxMapper.selectBacklogStats();
            long pendingCount = stats == null || stats.getPendingCount() == null
                    ? 0L : stats.getPendingCount();
            // 2. 没有积压时最老等待时间置 0；有积压时用数据库当前时间减最老待投递时间。
            long oldestSeconds = 0L;
            if (stats != null && stats.getOldestPendingTime() != null) {
                oldestSeconds = Math.max(0L,
                        Duration.between(stats.getOldestPendingTime(), now).getSeconds());
            }
            metrics.updateOutboxBacklog(pendingCount, oldestSeconds);
        } catch (Exception e) {
            // 指标采集属于旁路能力，异常不能中断 Scheduler 的扫描和发布任务。
            log.warn("failed to collect outbox backlog metrics", e);
        }
    }
}
