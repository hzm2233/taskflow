package com.taskflow.scheduler.trigger;

import com.taskflow.common.enums.TriggerType;
import com.taskflow.common.enums.ScheduleMode;
import com.taskflow.common.metrics.TaskFlowMetrics;
import com.taskflow.common.util.CronUtils;
import com.taskflow.common.util.UuidUtils;
import com.taskflow.dao.entity.JobExecutionDO;
import com.taskflow.dao.entity.JobInfoDO;
import com.taskflow.dao.entity.JobOutboxDO;
import com.taskflow.dao.mapper.JobExecutionMapper;
import com.taskflow.dao.mapper.JobInfoMapper;
import com.taskflow.dao.mapper.JobLogMapper;
import com.taskflow.dao.mapper.JobOutboxMapper;
import com.taskflow.dao.support.JobExecutionFactory;
import com.taskflow.dao.support.JobLogFactory;
import com.taskflow.scheduler.config.SchedulerProperties;
import com.taskflow.scheduler.support.DispatchMessageFactory;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneId;

/**
 * 单个到期任务的触发事务。
 *
 * <p>Cron 与延迟任务共用同一套扫描、执行实例、Outbox、日志和后续 MQ 链路，
 * 唯一区别是到期抢占后下一次触发时间的处理方式。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class JobTriggerService {

    private final JobInfoMapper jobInfoMapper;
    private final JobExecutionMapper jobExecutionMapper;
    private final JobOutboxMapper jobOutboxMapper;
    private final JobLogMapper jobLogMapper;
    private final SchedulerProperties schedulerProperties;
    private final DispatchMessageFactory dispatchMessageFactory;
    private final ZoneId zoneId;
    private final TaskFlowMetrics metrics;

    /**
     * 触发一条到期任务。
     *
     * <p>整个方法运行在一个事务中：CAS 抢占、推进下次触发、写执行/Outbox/日志，
     * 任一失败都会整体回滚，下一轮扫描可以重新尝试。</p>
     *
     * @param job     到期任务快照（包含 version 与 next_trigger_time）
     * @param scanNow 本轮扫描使用的数据库当前时间
     */
    @Transactional(rollbackFor = Exception.class)
    public void trigger(JobInfoDO job, LocalDateTime scanNow) {
        // 1. 取出本轮的“计划触发点”。这个值来自上一次调度推进，而不是当前时间。
        LocalDateTime scheduledTime = job.getNextTriggerTime();
        if (scheduledTime == null) {
            metrics.recordTrigger("skipped");
            log.warn("job due time is null, jobId={}", job.getId());
            return;
        }

        // 2. 延迟任务只执行一次：先做 version CAS，成功后直接进入共用执行链路。
        //    casFireDelay 与取消接口使用同一个 version，因此“触发”和“取消”只有一个能成功。
        if (ScheduleMode.DELAY.name().equals(job.getScheduleMode())) {
            int delayAffected = jobInfoMapper.casFireDelay(
                    job.getId(), job.getVersion(), scanNow);
            if (delayAffected == 0) {
                metrics.recordTrigger("conflict");
                log.debug("delay job already claimed/cancelled/modified, jobId={}, version={}",
                        job.getId(), job.getVersion());
                return;
            }
            createExecutionAndOutbox(job, scheduledTime, scanNow, TriggerType.DELAY);
            metrics.recordTrigger("created");
            log.info("delay job fired, jobId={}, scheduledTime={}", job.getId(), scheduledTime);
            return;
        }

        // 3. Cron 任务计算下一次未来触发时间。以数据库当前时间为基准，不做多周期补发。
        LocalDateTime nextTriggerTime;
        try {
            nextTriggerTime = CronUtils.next(job.getCronExpression(), scanNow, zoneId);
        } catch (IllegalArgumentException e) {
            // 数据库中出现非法 Cron（例如绕过 Admin 直接改库）：清空 next_trigger_time，停止反复扫描
            log.error("invalid cron expression, jobId={}, cron={}", job.getId(), job.getCronExpression(), e);
            metrics.recordTrigger("error");
            jobInfoMapper.casAdvanceTrigger(job.getId(), job.getVersion(), null, scanNow);
            return;
        }
        if (nextTriggerTime == null) {
            log.warn("cron has no future trigger, jobId={}, cron={}",
                    job.getId(), job.getCronExpression());
        }

        // 4. 判断是否处于“严重过期”场景（仅 SKIP 策略生效）。
        boolean skipMisfire = shouldSkipMisfire(scheduledTime, scanNow);

        // 5. 多 Scheduler 并发抢占点：version + 到期时间 + ENABLED 同时匹配才成功。
        //    失败者说明任务已被其他实例推进或被 Admin 修改，当前轮直接放弃。
        int affected = jobInfoMapper.casAdvanceTrigger(
                job.getId(), job.getVersion(), nextTriggerTime, scanNow);
        if (affected == 0) {
            metrics.recordTrigger("conflict");
            log.debug("job already claimed or modified, jobId={}, version={}",
                    job.getId(), job.getVersion());
            return;
        }

        // 6. SKIP 策略下只推进时间，不生成执行实例。
        if (skipMisfire) {
            metrics.recordTrigger("skipped");
            log.info("skip misfire, jobId={}, scheduledTime={}, scanNow={}, policy=SKIP",
                    job.getId(), scheduledTime, scanNow);
            return;
        }

        // 7. 与 CAS 同一事务内生成执行记录、Outbox 和状态审计日志。
        createExecutionAndOutbox(job, scheduledTime, scanNow, TriggerType.CRON);
        metrics.recordTrigger("created");
    }

    /**
     * 在调度事务内落执行实例、派发 Outbox 与创建日志。
     *
     * @param job           已抢占成功的任务
     * @param scheduledTime 本轮计划触发时间，写入执行快照
     * @param scanNow       数据库当前时间，用于计算派发截止时间
     */
    private void createExecutionAndOutbox(JobInfoDO job,
                                          LocalDateTime scheduledTime,
                                          LocalDateTime scanNow,
                                          TriggerType triggerType) {
        // 每次 Cron/延迟触发生成新的 executionId；自动重试会复用该 ID。
        String executionId = UuidUtils.newUuid();
        // 派发阶段的 deadline：超过该时间仍无人消费，由恢复扫描接管。
        LocalDateTime deadline = scanNow.plusSeconds(schedulerProperties.getDispatchTimeoutSeconds());

        // 从 job_info 拷贝快照，后续任务配置变化不影响本次执行。
        JobExecutionDO execution = JobExecutionFactory.create(
                job, executionId, triggerType, scheduledTime, deadline, null);
        jobExecutionMapper.insert(execution);

        // Outbox 与执行同事务写入，保证“有执行必有可投递消息”。
        JobOutboxDO outbox = dispatchMessageFactory.build(execution, scanNow, scanNow);
        jobOutboxMapper.insert(outbox);

        // STATE 日志便于审计执行从创建到终态的完整路径。
        jobLogMapper.insert(JobLogFactory.state(
                executionId, job.getId(), null, 0,
                "CREATED -> WAITING (" + triggerType.name()
                        + "), scheduledTime=" + scheduledTime));

        log.debug("job triggered, jobId={}, executionId={}, scheduledTime={}",
                job.getId(), executionId, scheduledTime);
    }

    /**
     * 判断当前是否应按 SKIP 策略丢弃一次严重迟到的触发。
     *
     * @param scheduledTime 本轮计划触发时间
     * @param scanNow       扫描时的数据库时间
     * @return true 表示过期过久，仅推进 next_trigger_time 而不执行
     */
    private boolean shouldSkipMisfire(LocalDateTime scheduledTime, LocalDateTime scanNow) {
        // 只有显式配置 SKIP 时才启用，默认 FIRE_ONCE 会补执行一次。
        if (!"SKIP".equalsIgnoreCase(schedulerProperties.getMisfirePolicy())) {
            return false;
        }
        // 阈值至少为 1 秒，避免配置为 0/负数时把正常触发也判为过期。
        int threshold = Math.max(1, schedulerProperties.getMisfireThresholdSeconds());
        // 计划时间早于“当前时间 - 阈值”即为严重过期。
        return scheduledTime.isBefore(scanNow.minusSeconds(threshold));
    }
}
