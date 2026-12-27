package com.taskflow.scheduler.scan;

import com.taskflow.dao.entity.JobInfoDO;
import com.taskflow.dao.mapper.JobInfoMapper;
import com.taskflow.common.metrics.TaskFlowMetrics;
import com.taskflow.scheduler.config.SchedulerProperties;
import com.taskflow.scheduler.trigger.JobTriggerService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 到期任务扫描。
 *
 * <p>扫描本身无锁；每条任务的抢占在 {@link JobTriggerService} 的事务内通过 version CAS 完成。
 * 多实例同时扫描不会重复生成执行实例。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class JobDueScanTask {

    private final JobInfoMapper jobInfoMapper;
    private final JobTriggerService jobTriggerService;
    private final SchedulerProperties schedulerProperties;
    private final TaskFlowMetrics metrics;

    /**
     * 每 1s 扫描一次到期任务；扫描本身无锁，真正的抢占在单任务事务的 CAS 中完成。
     * 单条任务异常不会中断本批其他任务。
     */
    @Scheduled(
            fixedDelayString = "${taskflow.scheduler.scan-interval-ms:1000}",
            initialDelayString = "${taskflow.scheduler.scan-initial-delay-ms:1500}"
    )
    public void scanDueJobs() {
        // 维护/测试开关：关闭后不扫描，任务仍保留在库中等待下次开启。
        if (!schedulerProperties.isScanEnabled()) {
            return;
        }

        // 使用数据库时间判断到期，避免多实例本地时钟不一致。
        LocalDateTime now;
        try {
            now = jobInfoMapper.selectDbNow();
        } catch (Exception e) {
            log.error("failed to read database time, skip this round", e);
            return;
        }

        // 查询 next_trigger_time <= now 且状态为 ENABLED 的任务。
        List<JobInfoDO> dueJobs;
        try {
            dueJobs = jobInfoMapper.selectDueJobs(now, schedulerProperties.getScanBatchSize());
        } catch (Exception e) {
            log.error("failed to query due jobs, skip this round", e);
            return;
        }

        // 本轮没有到期任务，直接结束。
        if (dueJobs.isEmpty()) {
            return;
        }
        // 记录本轮发现的到期任务数，与触发结果 Counter 配合计算调度成功率。
        metrics.recordDueJobsScanned(dueJobs.size());
        log.debug("found {} due jobs at {}", dueJobs.size(), now);

        // 逐条触发：真正的并发抢占由 JobTriggerService 的 version CAS 完成。
        for (JobInfoDO job : dueJobs) {
            try {
                jobTriggerService.trigger(job, now);
            } catch (Exception e) {
                // 单条任务失败不影响本批其他任务；事务已由 JobTriggerService 回滚
                metrics.recordTrigger("error");
                log.error("trigger job failed, jobId={}, jobName={}",
                        job.getId(), job.getJobName(), e);
            }
        }
    }
}
