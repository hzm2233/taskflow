package com.taskflow.scheduler.outbox;

import com.taskflow.dao.entity.JobOutboxDO;
import com.taskflow.common.metrics.TaskFlowMetrics;
import com.taskflow.dao.mapper.JobInfoMapper;
import com.taskflow.dao.mapper.JobOutboxMapper;
import com.taskflow.scheduler.config.OutboxProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Transactional Outbox Publisher。
 *
 * <p>所有 Scheduler 实例都可运行本任务，通过 job_outbox 的 SENDING 租约 CAS 保证同一事件
 * 同一时刻只被一个实例发送。发送成功后更新 Outbox 与执行状态，失败按指数退避重试。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OutboxPublisher {

    private final JobInfoMapper jobInfoMapper;
    private final JobOutboxMapper jobOutboxMapper;
    private final RabbitMessageSender rabbitMessageSender;
    private final OutboxPublishStateService stateService;
    private final OutboxProperties properties;
    private final TaskFlowMetrics metrics;

    /**
     * 扫描并投递 Outbox。
     *
     * <p>所有 Scheduler 实例都可以执行本方法，租约 CAS 保证同一条消息同一时刻只被一个实例发送。
     * 发送与状态更新都不在数据库长事务中，避免网络阻塞导致行锁长期占用。</p>
     */
    @Scheduled(
            fixedDelayString = "${taskflow.outbox.poll-interval-ms:1000}",
            initialDelayString = "${taskflow.outbox.initial-delay-ms:2000}"
    )
    public void publishPending() {
        // 维护开关：关闭后不投递，但 PENDING 记录保留，重新开启即可继续。
        if (!properties.isEnabled()) {
            return;
        }

        // 统一使用数据库时间，避免多实例 JVM 时钟漂移影响租约/退避判断。
        LocalDateTime now;
        try {
            now = jobInfoMapper.selectDbNow();
        } catch (Exception e) {
            log.error("failed to read database time, skip outbox round", e);
            return;
        }

        // 查询 PENDING 或租约已过期的 SENDING 候选。
        List<JobOutboxDO> candidates;
        try {
            candidates = jobOutboxMapper.selectPublishCandidates(now, properties.getBatchSize());
        } catch (Exception e) {
            log.error("failed to query outbox candidates, skip this round", e);
            return;
        }
        // 没有待投递记录时直接结束本轮，省去后续无意义的处理。
        if (candidates.isEmpty()) {
            return;
        }
        log.debug("outbox publisher found {} candidates at {}", candidates.size(), now);

        // 本轮统一使用同一个租约到期时间；归属更新时用它做 CAS。
        LocalDateTime leaseExpiry = now.plusSeconds(properties.getLeaseSeconds());
        // 逐条处理：单条发送/落库失败只影响自身，不中断本批其余记录。
        for (JobOutboxDO outbox : candidates) {
            try {
                // 1. CAS 抢占：PENDING/过期 SENDING -> SENDING，失败说明其他实例已抢到。
                //    独占发送权，避免多实例对同一事件重复投递。
                int claimed = jobOutboxMapper.claimForPublish(outbox.getId(), now, leaseExpiry);
                if (claimed == 0) {
                    continue;
                }

                // 2. 发送并等待 Publisher Confirm + Returned 检查。
                SendResult result = rabbitMessageSender.send(outbox);
                if (result.success()) {
                    // 3. 成功：Outbox=PUBLISHED、执行 WAITING->DISPATCHED、写状态日志。
                    stateService.markPublished(outbox, now, leaseExpiry);
                    metrics.recordOutboxPublish("success");
                } else {
                    // 4. 失败：按退避回到 PENDING，达到上限置 FAILED。
                    stateService.markPublishFailed(outbox, now, leaseExpiry, result.error());
                    metrics.recordOutboxPublish("failed");
                }
            } catch (Exception e) {
                // 发送/状态更新异常时保留 SENDING，租约过期后由任意实例重新抢占
                metrics.recordOutboxPublish("error");
                log.error("outbox publish error, eventId={}, executionId={}",
                        outbox.getEventId(), outbox.getExecutionId(), e);
            }
        }
    }
}
