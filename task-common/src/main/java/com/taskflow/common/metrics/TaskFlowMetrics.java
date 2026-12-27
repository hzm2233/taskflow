package com.taskflow.common.metrics;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.atomic.AtomicLong;

/**
 * TaskFlow 业务指标统一入口。
 *
 * <p>指标名和标签只在本类维护，避免同一指标在不同模块出现不同拼写。
 * Prometheus 抓取后，点号会被转换为下划线，例如
 * {@code taskflow.jobs.triggered} 会显示为 {@code taskflow_jobs_triggered_total}。</p>
 */
@Component
public class TaskFlowMetrics {

    /** 调度器一次扫描发现的到期任务总数。 */
    private final Counter dueJobsScanned;
    /** Worker 线程池拒绝任务的次数。 */
    private final Counter workerRejected;
    /** 当前等待发送或租约中的 Outbox 数量。 */
    private final AtomicLong outboxPending = new AtomicLong();
    /** 当前最老未发布 Outbox 已等待秒数。 */
    private final AtomicLong outboxOldestPendingSeconds = new AtomicLong();
    /** 按 result 标签缓存触发器 Counter，避免每次创建相同 Meter。 */
    private final ConcurrentMap<String, Counter> triggerCounters = new ConcurrentHashMap<>();
    /** 按 result 标签缓存 Outbox 发布 Counter。 */
    private final ConcurrentMap<String, Counter> outboxCounters = new ConcurrentHashMap<>();
    /** 按 handler + outcome 标签缓存执行结果 Counter。 */
    private final ConcurrentMap<String, Counter> executionCounters = new ConcurrentHashMap<>();
    /** MeterRegistry 用于按标签动态获取 Counter。 */
    private final MeterRegistry registry;

    /**
     * 注册固定指标和可观测 Gauge。
     *
     * @param registry Spring Boot 自动配置的指标注册表
     */
    public TaskFlowMetrics(MeterRegistry registry) {
        this.registry = registry;
        this.dueJobsScanned = Counter.builder("taskflow.jobs.due.scanned")
                .description("Scheduler 扫描到的到期任务数量")
                .register(registry);
        this.workerRejected = Counter.builder("taskflow.worker.rejected")
                .description("Worker 执行线程池拒绝任务次数")
                .register(registry);
        // Gauge 每次抓取读取 AtomicLong，不在抓取请求中访问数据库。
        Gauge.builder("taskflow.outbox.pending", outboxPending, AtomicLong::get)
                .description("当前 PENDING 或 SENDING 的 Outbox 消息数")
                .register(registry);
        Gauge.builder("taskflow.outbox.oldest.pending.seconds",
                        outboxOldestPendingSeconds, AtomicLong::get)
                .description("最老未发布 Outbox 已等待的秒数")
                .register(registry);
    }

    /** 记录一次调度扫描发现的到期任务数。 */
    public void recordDueJobsScanned(int count) {
        if (count > 0) {
            dueJobsScanned.increment(count);
        }
    }

    /** 记录任务触发结果：created / skipped / conflict / error。 */
    public void recordTrigger(String result) {
        triggerCounters.computeIfAbsent(result, key ->
                Counter.builder("taskflow.jobs.triggered")
                        .description("任务触发处理结果")
                        .tag("result", key)
                        .register(registry)).increment();
    }

    /** 记录 Outbox 发布结果：success / failed / error。 */
    public void recordOutboxPublish(String result) {
        outboxCounters.computeIfAbsent(result, key ->
                Counter.builder("taskflow.outbox.publish")
                        .description("Outbox 发布处理结果")
                        .tag("result", key)
                        .register(registry)).increment();
    }

    /** 记录执行结果：success / retry_scheduled / failed / timeout / timeout_retry。 */
    public void recordExecution(String handlerName, String outcome) {
        String handler = handlerName == null ? "unknown" : handlerName;
        String cacheKey = handler + "|" + outcome;
        executionCounters.computeIfAbsent(cacheKey, key ->
                Counter.builder("taskflow.execution.finished")
                        .description("Worker 写回的执行结果数量")
                        .tag("handler", handler)
                        .tag("outcome", outcome)
                        .register(registry)).increment();
    }

    /** 记录 Worker 线程池拒绝次数。 */
    public void recordWorkerRejected() {
        workerRejected.increment();
    }

    /** 更新 Outbox 积压快照；由 Scheduler 定时查询数据库后调用。 */
    public void updateOutboxBacklog(long pendingCount, long oldestPendingSeconds) {
        outboxPending.set(Math.max(0L, pendingCount));
        outboxOldestPendingSeconds.set(Math.max(0L, oldestPendingSeconds));
    }

    /**
     * 绑定 Worker 线程池指标。
     *
     * <p>Gauge 直接读取线程池状态，成本低且无需业务代码手工加减。</p>
     */
    public void bindWorkerExecutor(ThreadPoolExecutor executor) {
        Gauge.builder("taskflow.worker.executor.active", executor, ThreadPoolExecutor::getActiveCount)
                .description("Worker 当前正在执行任务的线程数")
                .register(registry);
        Gauge.builder("taskflow.worker.executor.queue.depth",
                        executor, value -> value.getQueue().size())
                .description("Worker 执行线程池队列中的待执行任务数")
                .register(registry);
        Gauge.builder("taskflow.worker.executor.queue.remaining",
                        executor, value -> value.getQueue().remainingCapacity())
                .description("Worker 执行线程池队列剩余容量")
                .register(registry);
    }
}
