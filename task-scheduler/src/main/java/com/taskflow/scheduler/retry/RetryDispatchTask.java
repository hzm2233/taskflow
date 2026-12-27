package com.taskflow.scheduler.retry;

import com.taskflow.dao.entity.JobExecutionDO;
import com.taskflow.dao.mapper.JobExecutionMapper;
import com.taskflow.dao.mapper.JobInfoMapper;
import com.taskflow.scheduler.config.RetryProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;

/**
 * WAITING_RETRY 到期扫描。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RetryDispatchTask {

    private final JobInfoMapper jobInfoMapper;
    private final JobExecutionMapper jobExecutionMapper;
    private final RetryDispatchService retryDispatchService;
    private final RetryProperties retryProperties;

    /**
     * 扫描到期的 WAITING_RETRY 执行，交给 RetryDispatchService 做 CAS 派发。
     */
    @Scheduled(
            fixedDelayString = "${taskflow.retry.scan-interval-ms:1000}",
            initialDelayString = "${taskflow.retry.scan-initial-delay-ms:2000}"
    )
    public void scanRetries() {
        // 以数据库时间为准，保证 next_retry_time 的到期判断在集群内一致。
        LocalDateTime now;
        try {
            now = jobInfoMapper.selectDbNow();
        } catch (Exception e) {
            log.error("failed to read database time, skip retry round", e);
            return;
        }

        // 查询 next_retry_time 已到且仍为 WAITING_RETRY 的执行。
        List<JobExecutionDO> candidates;
        try {
            candidates = jobExecutionMapper.selectRetryCandidates(now, retryProperties.getBatchSize());
        } catch (Exception e) {
            log.error("failed to query retry candidates, skip this round", e);
            return;
        }
        if (candidates.isEmpty()) {
            return;
        }
        log.debug("found {} retry candidates at {}", candidates.size(), now);

        // 逐条派发：单条 CAS 失败或异常不影响其余候选。
        for (JobExecutionDO execution : candidates) {
            try {
                retryDispatchService.dispatch(execution, now);
            } catch (Exception e) {
                log.error("retry dispatch failed, executionId={}", execution.getExecutionId(), e);
            }
        }
    }
}
