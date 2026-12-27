package com.taskflow.worker.listener;

import com.rabbitmq.client.Channel;
import com.taskflow.api.message.JobDispatchMessage;
import com.taskflow.api.spi.DefaultJobContext;
import com.taskflow.api.spi.JobContext;
import com.taskflow.api.spi.JobHandler;
import com.taskflow.api.spi.JobLogger;
import com.taskflow.api.spi.NonRetryableJobException;
import com.taskflow.common.constant.TaskFlowConstants;
import com.taskflow.common.enums.ExecutionStatus;
import com.taskflow.common.util.JsonUtils;
import com.taskflow.dao.entity.JobExecutionDO;
import com.taskflow.dao.mapper.JobLogMapper;
import com.taskflow.worker.config.WorkerProperties;
import com.taskflow.worker.engine.ExecutionOutcome;
import com.taskflow.worker.engine.HandlerRegistry;
import com.taskflow.worker.engine.JobExecutionEngine;
import com.taskflow.worker.execution.ExecutionClaimService;
import com.taskflow.worker.execution.ExecutionResultService;
import com.taskflow.worker.log.JobLogAppender;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.support.AmqpHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.time.ZoneId;
import java.util.Map;
import java.util.function.Supplier;

/**
 * 任务消息消费者。
 *
 * <p>幂等依据：execution_id + retry_count 的状态 CAS。重复消息只 ACK，不重复执行。
 * 抢占成功后不再向容器抛异常，避免 Spring Retry 重新调用 listener 造成状态误判。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class JobDispatchListener {

    /** 执行权抢占与执行记录查询。 */
    private final ExecutionClaimService executionClaimService;
    /** 成功/失败/超时结果写回。 */
    private final ExecutionResultService executionResultService;
    /** handler 名称到实现的注册表。 */
    private final HandlerRegistry handlerRegistry;
    /** 线程池执行与超时控制。 */
    private final JobExecutionEngine jobExecutionEngine;
    /** 业务日志落库。 */
    private final JobLogMapper jobLogMapper;
    /** Worker 身份配置（workerId 等）。 */
    private final WorkerProperties workerProperties;
    /** Worker 时区，用于把 scheduledTime 转为 OffsetDateTime。 */
    private final ZoneId workerZoneId;

    /**
     * RabbitMQ 消费入口。
     *
     * <p>幂等策略：先读执行记录，再按状态和 attempt 分类；只有 WAITING/DISPATCHED 且
     * attempt 匹配时才 CAS 抢占。抢占成功后进入 handleClaimed，绝不再向容器抛异常。</p>
     *
     * @param message     派发消息
     * @param channel     AMQP 通道，用于手动 ACK/NACK
     * @param deliveryTag 当前消息的投递标识
     * @throws IOException ACK/NACK 失败时抛出
     */
    @RabbitListener(queues = "${taskflow.worker.dispatch-queue:taskflow.job.dispatch.queue}")
    public void onMessage(JobDispatchMessage message,
                          Channel channel,
                          @Header(AmqpHeaders.DELIVERY_TAG) long deliveryTag) throws IOException {
        // deliveryTag 与当前 channel 绑定，是手动 ACK/NACK 定位消息的唯一依据。
        // 1. 基础校验：缺 executionId 的毒消息直接进 DLQ，避免无限重投。
        if (message == null || !StringUtils.hasText(message.getExecutionId())) {
            log.warn("invalid job message, nack to DLQ");
            channel.basicNack(deliveryTag, false, false);
            return;
        }

        // 2. 读取执行记录；这里是抢占前，DB 瞬时异常可以交给 Spring Retry。
        JobExecutionDO execution;
        try {
            execution = executionClaimService.findByExecutionId(message.getExecutionId());
        } catch (Exception e) {
            // 抢占前的基础设施异常：交给 Spring Retry，3 次后进 DLQ
            log.error("failed to load execution, executionId={}", message.getExecutionId(), e);
            throw new IllegalStateException("load execution failed", e);
        }

        // 3. 执行记录不存在说明消息与数据库不一致，进 DLQ 人工排查。
        if (execution == null) {
            log.warn("execution not found, nack to DLQ, executionId={}", message.getExecutionId());
            channel.basicNack(deliveryTag, false, false);
            return;
        }

        // 4. 已终态/运行中/等待重试的消息都只 ACK，不重复执行。
        String status = execution.getExecuteStatus();
        if (ExecutionStatus.SUCCESS.name().equals(status)
                || ExecutionStatus.FAILED.name().equals(status)
                || ExecutionStatus.TIMEOUT.name().equals(status)) {
            log.info("execution already finished, ack duplicate, executionId={}, status={}",
                    message.getExecutionId(), status);
            channel.basicAck(deliveryTag, false);
            return;
        }
        if (ExecutionStatus.RUNNING.name().equals(status)) {
            log.info("execution already running, ack duplicate, executionId={}",
                    message.getExecutionId());
            channel.basicAck(deliveryTag, false);
            return;
        }
        if (ExecutionStatus.WAITING_RETRY.name().equals(status)) {
            log.info("execution waiting retry, ack stale message, executionId={}",
                    message.getExecutionId());
            channel.basicAck(deliveryTag, false);
            return;
        }
        // 只接受 WAITING/DISPATCHED 两种可执行状态，其余状态 ACK 丢弃。
        if (!ExecutionStatus.WAITING.name().equals(status)
                && !ExecutionStatus.DISPATCHED.name().equals(status)) {
            log.warn("unexpected execution status, ack, executionId={}, status={}",
                    message.getExecutionId(), status);
            channel.basicAck(deliveryTag, false);
            return;
        }
        // 5. attempt 不匹配说明是上一轮重试的迟到消息，不能执行当前 attempt。
        if (execution.getRetryCount() == null
                || execution.getRetryCount() != message.getRetryCount()) {
            log.info("stale attempt message, ack, executionId={}, execAttempt={}, msgAttempt={}",
                    message.getExecutionId(), execution.getRetryCount(), message.getRetryCount());
            channel.basicAck(deliveryTag, false);
            return;
        }

        // 6. CAS 抢占执行权；多个 Worker 同时消费时只有一个 affected=1。
        boolean claimed;
        try {
            claimed = executionClaimService.claim(execution, workerProperties.getId());
        } catch (Exception e) {
            // 抢占异常交给 Spring Retry 重试整条消息，这里不能 ACK。
            log.error("failed to claim execution, executionId={}",
                    message.getExecutionId(), e);
            throw new IllegalStateException("claim execution failed", e);
        }
        if (!claimed) {
            // 抢占失败：执行权已被其他 Worker 拿走，ACK 丢弃本消息。
            log.info("claim lost to another worker, ack, executionId={}",
                    message.getExecutionId());
            channel.basicAck(deliveryTag, false);
            return;
        }

        // 已获得执行权：从这里开始不再向容器抛异常，所有分支显式 ACK/NACK。
        handleClaimed(execution, message, channel, deliveryTag);
    }

    /**
     * 已获得执行权后的完整处理流程。
     *
     * <p>该阶段不允许向容器抛异常，否则 Spring Retry 再次进入 listener 时会看到 RUNNING
     * 并 ACK，导致真正的结果/重试机会被吞掉。</p>
     */
    private void handleClaimed(JobExecutionDO execution,
                               JobDispatchMessage message,
                               Channel channel,
                               long deliveryTag) {
        String workerId = workerProperties.getId();
        // attempt 贯穿日志、JobContext 与结果 CAS 条件，必须使用执行快照中的值。
        int attempt = execution.getRetryCount() == null ? 0 : execution.getRetryCount();

        try {
            // 1. 每个执行一个 JobLogger，Handler 写日志时带上 execution/job/worker/attempt。
            JobLogger jobLogger = new JobLogAppender(
                    jobLogMapper, execution.getExecutionId(), execution.getJobId(), workerId, attempt);

            // 2. 查找 Handler + 解析参数；这两类错误属于不可重试，直接 FAILED。
            JobHandler handler;
            Map<String, Object> params;
            try {
                // Handler 缺失说明任务配置错误，重试也不会成功，抛不可重试异常。
                handler = handlerRegistry.find(execution.getHandlerName())
                        .orElseThrow(() -> new NonRetryableJobException(
                                "handler not found: " + execution.getHandlerName()));
                // 参数 JSON 解析失败同样不可重试。
                params = parseParams(execution.getJobParams());
            } catch (Exception e) {
                // 执行前错误按不可重试失败写回，然后显式 ACK/NACK。
                log.error("pre-execution error, executionId={}", execution.getExecutionId(), e);
                PersistOutcome outcome = persistResult(() -> executionResultService.reportFailure(
                        execution, workerId, e, true));
                finish(outcome, channel, deliveryTag, execution.getExecutionId());
                return;
            }

            // 3. 用执行快照构建 JobContext，Handler 不直接依赖数据库实体。
            // 快照缺失超时配置时使用全局默认值。
            int timeoutSeconds = execution.getTimeoutSeconds() == null
                    ? TaskFlowConstants.DEFAULT_TIMEOUT_SECONDS : execution.getTimeoutSeconds();
            JobContext context = DefaultJobContext.builder()
                    .executionId(execution.getExecutionId())
                    .jobId(execution.getJobId())
                    .jobName(execution.getJobName())
                    .handlerName(execution.getHandlerName())
                    .params(params)
                    .retryCount(attempt)
                    .timeoutSeconds(timeoutSeconds)
                    .workerId(workerId)
                    // 计划时间按 Worker 时区转换；无计划时间则传 null。
                    .triggerTime(execution.getScheduledTime() == null ? null
                            : execution.getScheduledTime().atZone(workerZoneId).toOffsetDateTime())
                    .traceId(message.getTraceId())
                    .logger(jobLogger)
                    .build();

            // 4. 有界线程池执行 + Future 超时保护。
            ExecutionOutcome outcome = jobExecutionEngine.execute(handler, context);

            // 5. 按结果类型写回；非重试异常直接 FAILED，其余按预算决定 WAITING_RETRY/FAILED。
            PersistOutcome persistOutcome;
            if (outcome.type() == ExecutionOutcome.Type.SUCCESS) {
                persistOutcome = persistResult(() ->
                        executionResultService.reportSuccess(execution, workerId));
            } else if (outcome.type() == ExecutionOutcome.Type.TIMEOUT) {
                persistOutcome = persistResult(() ->
                        executionResultService.reportTimeout(execution, workerId));
            } else {
                // 只有 NonRetryableJobException 才跳过重试，其余异常按预算重试。
                boolean nonRetryable = outcome.error() instanceof NonRetryableJobException;
                persistOutcome = persistResult(() -> executionResultService.reportFailure(
                        execution, workerId, outcome.error(), nonRetryable));
            }
            finish(persistOutcome, channel, deliveryTag, execution.getExecutionId());
        } catch (Exception e) {
            // 兜底：任何未预期异常都不抛给容器，NACK 进 DLQ，执行留给恢复扫描。
            log.error("unexpected error after claim, executionId={}",
                    execution.getExecutionId(), e);
            nackQuietly(channel, deliveryTag, execution.getExecutionId());
        }
    }

    /**
     * 解析任务参数 JSON。
     *
     * @param json 参数 JSON，可能为空
     * @return 参数 Map；为空时返回空 Map
     * @throws NonRetryableJobException JSON 非法时抛出，按不可重试失败处理
     */
    private Map<String, Object> parseParams(String json) {
        if (!StringUtils.hasText(json)) {
            return Map.of();
        }
        try {
            return JsonUtils.toMap(json);
        } catch (RuntimeException e) {
            // 参数格式错误无法通过重试修复，转为不可重试异常。
            throw new NonRetryableJobException("invalid job params", e);
        }
    }

    /**
     * 结果写回最多尝试 3 次。
     *
     * <p>返回值区分三种情况：APPLIED=写入成功；IGNORED=迟到/重复结果（CAS=0，应 ACK）；
     * FAILED=DB 持续异常（NACK 进 DLQ，执行留给恢复扫描）。</p>
     *
     * @param action 实际写回动作，返回 true 表示 CAS 命中
     * @return 写回结果分类
     */
    private PersistOutcome persistResult(Supplier<Boolean> action) {
        for (int i = 1; i <= 3; i++) {
            try {
                // 每次尝试执行一次 CAS 写回；返回 false 表示迟到/重复结果。
                boolean applied = action.get();
                return applied ? PersistOutcome.APPLIED : PersistOutcome.IGNORED;
            } catch (Exception e) {
                log.warn("result persistence failed, attempt {}/3", i, e);
                // 非最后一次失败时短暂等待，缓解 DB 瞬时抖动。
                if (i < 3) {
                    sleepQuietly(200L);
                }
            }
        }
        // 连续 3 次异常，视为结果无法持久化。
        return PersistOutcome.FAILED;
    }

    /**
     * 按写回结果执行最终 ACK/NACK。
     *
     * @param outcome     写回结果分类
     * @param channel     AMQP 通道
     * @param deliveryTag 当前消息投递标识
     * @param executionId 执行记录 ID（仅用于日志）
     */
    private void finish(PersistOutcome outcome,
                        Channel channel,
                        long deliveryTag,
                        String executionId) {
        if (outcome == PersistOutcome.FAILED) {
            // 结果始终写不进去：NACK 进 DLQ，执行记录留给恢复扫描处理。
            log.error("result not persisted, nack to DLQ, executionId={}", executionId);
            nackQuietly(channel, deliveryTag, executionId);
            return;
        }
        if (outcome == PersistOutcome.IGNORED) {
            // CAS 未命中：结果迟到/重复，ACK 即可，不需要重试。
            log.info("late or duplicate result ignored, ack, executionId={}", executionId);
        }
        // APPLIED / IGNORED 都 ACK，表示消息已处理完毕。
        ackQuietly(channel, deliveryTag, executionId);
    }

    /** ACK 消息，通道异常时只记录日志。 */
    private void ackQuietly(Channel channel, long deliveryTag, String executionId) {
        try {
            channel.basicAck(deliveryTag, false);
        } catch (IOException e) {
            log.error("failed to ack message, executionId={}", executionId, e);
        }
    }

    /** NACK 消息且不重新入队，直接进入死信队列。 */
    private void nackQuietly(Channel channel, long deliveryTag, String executionId) {
        try {
            channel.basicNack(deliveryTag, false, false);
        } catch (IOException e) {
            log.error("failed to nack message, executionId={}", executionId, e);
        }
    }

    /** 可中断的短暂休眠，用于结果写回失败后的重试间隔。 */
    private void sleepQuietly(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            // 恢复中断标记，交由上层决定是否退出。
            Thread.currentThread().interrupt();
        }
    }

    /**
     * 结果写回结果分类。
     */
    private enum PersistOutcome {
        /** CAS 命中，结果已写入。 */
        APPLIED,
        /** CAS 未命中，迟到/重复结果，ACK 即可。 */
        IGNORED,
        /** 重试 3 次仍失败，需要 NACK 进 DLQ。 */
        FAILED
    }
}
