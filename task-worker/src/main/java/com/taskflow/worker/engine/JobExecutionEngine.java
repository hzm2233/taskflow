package com.taskflow.worker.engine;

import com.taskflow.api.spi.JobContext;
import com.taskflow.api.spi.JobHandler;
import com.taskflow.common.metrics.TaskFlowMetrics;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * 在独立线程池中执行 Handler，并在消费线程上等待超时。
 *
 * <p>超时后 cancel(true) 只是尽力中断，Handler 必须遵守中断约定。</p>
 */
@Slf4j
@Component
public class JobExecutionEngine {

    /** 注入的有界执行线程池，Bean 名 jobExecutor。 */
    private final ThreadPoolExecutor executor;
    /** 任务指标：记录线程池拒绝等 Worker 压力信号。 */
    private final TaskFlowMetrics metrics;

    /**
     * 构造执行引擎。
     *
     * @param executor 有界执行线程池（Bean 名 jobExecutor）
     */
    public JobExecutionEngine(@Qualifier("jobExecutor") ThreadPoolExecutor executor,
                              TaskFlowMetrics metrics) {
        this.executor = executor;
        this.metrics = metrics;
    }

    /**
     * 在独立执行线程池运行 Handler，并在消费线程上阻塞等待结果/超时。
     *
     * <p>超时通过 Future.cancel(true) 尽力中断；Handler 必须响应中断，否则线程可能滞留。</p>
     *
     * @param handler 业务 Handler
     * @param context 本次执行的上下文快照
     * @return 成功 / 失败 / 超时结果
     */
    public ExecutionOutcome execute(JobHandler handler, JobContext context) {
        Future<?> future;
        try {
            // 1. 提交到有界线程池；Rejected 说明 Worker 过载，按可重试失败处理。
            future = executor.submit(() -> {
                // Runnable 无返回值，结果通过 Future 的完成/异常状态传递。
                handler.execute(context);
                return null;
            });
        } catch (RejectedExecutionException e) {
            // 队列已满且线程达到上限：记录日志并返回失败，由结果服务按重试预算处理。
            metrics.recordWorkerRejected();
            log.warn("worker executor rejected task, executionId={}", context.getExecutionId());
            return ExecutionOutcome.failure(new IllegalStateException("worker executor rejected task", e));
        }

        try {
            // 2. 消费线程最多等待 timeoutSeconds，避免 Handler 卡死消费线程。
            future.get(context.getTimeoutSeconds(), TimeUnit.SECONDS);
            return ExecutionOutcome.success();
        } catch (TimeoutException e) {
            // 3. 超时：取消任务并返回 TIMEOUT，由 ResultService 决定是否重试。
            future.cancel(true);
            log.warn("job execution timeout, executionId={}, timeoutSeconds={}",
                    context.getExecutionId(), context.getTimeoutSeconds());
            return ExecutionOutcome.timeout();
        } catch (ExecutionException e) {
            // 4. Handler 抛出的真实异常被 Future 包装，解包后交给调用方分类。
            Throwable cause = e.getCause() == null ? e : e.getCause();
            return ExecutionOutcome.failure(cause);
        } catch (InterruptedException e) {
            // 5. 消费线程被中断（停机等）：恢复中断标记，按失败处理。
            future.cancel(true);
            Thread.currentThread().interrupt();
            return ExecutionOutcome.failure(e);
        }
    }
}
