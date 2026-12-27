package com.taskflow.worker.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import com.taskflow.common.metrics.TaskFlowMetrics;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 有界执行线程池。Handler 超时依赖 Future.cancel(true)，线程必须有明确名称便于排查。
 *
 * <p>采用有界队列 + AbortPolicy：队列满时直接拒绝，避免任务无限堆积拖垮 Worker；
 * 拒绝异常由 JobExecutionEngine 捕获并按可重试失败处理。</p>
 */
@Configuration
public class ExecutorConfig {

    /**
     * 构建任务执行线程池。
     *
     * @param properties 线程池参数（core/max/queue/keepAlive）
     * @return 由 Spring 托管生命周期的有界线程池，容器关闭时调用 shutdown
     */
    @Bean(name = "jobExecutor", destroyMethod = "shutdown")
    public ThreadPoolExecutor jobExecutor(ExecutorProperties properties,
                                          TaskFlowMetrics metrics) {
        // 单调递增序号，保证线程名唯一，便于 jstack / 日志定位。
        AtomicInteger sequence = new AtomicInteger();
        ThreadFactory threadFactory = runnable -> {
            Thread thread = new Thread(runnable);
            // 线程名格式 job-exec-N，与业务线程区分。
            thread.setName("job-exec-" + sequence.incrementAndGet());
            // 非守护线程：停机时等待在途任务收尾，避免结果未写回 JVM 就退出。
            thread.setDaemon(false);
            return thread;
        };
        ThreadPoolExecutor executor = new ThreadPoolExecutor(
                // 核心线程数：长期保活的执行线程。
                properties.getCoreSize(),
                // 最大线程数：突发流量时的线程上限。
                properties.getMaxSize(),
                // 非核心线程空闲存活时间，单位为秒。
                properties.getKeepAliveSeconds(),
                TimeUnit.SECONDS,
                // 有界队列：容量满后触发拒绝策略，防止内存无限增长。
                new ArrayBlockingQueue<>(properties.getQueueCapacity()),
                threadFactory,
                // 拒绝策略：直接抛 RejectedExecutionException，由调用方转为可重试失败。
                new ThreadPoolExecutor.AbortPolicy()
        );
        // 绑定 active/queue gauge，压测时可直接观察线程池是否饱和。
        metrics.bindWorkerExecutor(executor);
        return executor;
    }
}
