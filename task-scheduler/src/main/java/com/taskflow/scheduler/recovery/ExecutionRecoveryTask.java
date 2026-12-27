package com.taskflow.scheduler.recovery;

import com.taskflow.dao.entity.JobExecutionDO;
import com.taskflow.dao.mapper.JobExecutionMapper;
import com.taskflow.dao.mapper.JobInfoMapper;
import com.taskflow.scheduler.config.RecoveryProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 超时/Worker 失联执行的恢复扫描。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ExecutionRecoveryTask {

    private final JobInfoMapper jobInfoMapper;
    private final JobExecutionMapper jobExecutionMapper;
    private final ExecutionRecoveryService executionRecoveryService;
    private final RecoveryProperties recoveryProperties;

    /**
     * 扫描 deadline + grace 之后仍未结束的 WAITING/DISPATCHED/RUNNING 执行。
     */
    @Scheduled(
            fixedDelayString = "${taskflow.recovery.scan-interval-ms:5000}",
            initialDelayString = "${taskflow.recovery.scan-initial-delay-ms:5000}"
    )
    public void scanTimeouts() {
        // 以数据库时间为准，避免多实例 JVM 时钟漂移导致误判超时。
        LocalDateTime now;
        try {
            now = jobInfoMapper.selectDbNow();
        } catch (Exception e) {
            log.error("failed to read database time, skip recovery round", e);
            return;
        }

        // 查询 deadline + grace 已过、仍处于 WAITING/DISPATCHED/RUNNING 的执行。
        List<JobExecutionDO> candidates;
        try {
            candidates = jobExecutionMapper.selectRecoveryCandidates(
                    recoveryProperties.getGraceSeconds(), recoveryProperties.getBatchSize());
        } catch (Exception e) {
            log.error("failed to query recovery candidates, skip this round", e);
            return;
        }
        if (candidates.isEmpty()) {
            return;
        }
        log.info("found {} timed out execution(s) for recovery", candidates.size());

        // 逐条恢复：单条失败只记录日志，不阻断本批其余执行。
        for (JobExecutionDO execution : candidates) {
            try {
                executionRecoveryService.recover(execution, now);
            } catch (Exception e) {
                log.error("recovery failed, executionId={}", execution.getExecutionId(), e);
            }
        }
    }
}
