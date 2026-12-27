package com.taskflow.admin.service.impl;

import com.taskflow.admin.config.AdminProperties;
import com.taskflow.admin.service.ManualTriggerService;
import com.taskflow.admin.support.ManualExecutionLauncher;
import com.taskflow.admin.vo.TriggerResultVO;
import com.taskflow.common.enums.ExecutionStatus;
import com.taskflow.common.enums.JobType;
import com.taskflow.common.enums.TriggerType;
import com.taskflow.common.exception.BizException;
import com.taskflow.common.exception.ErrorCode;
import com.taskflow.common.util.UuidUtils;
import com.taskflow.dao.entity.JobExecutionDO;
import com.taskflow.dao.entity.JobInfoDO;
import com.taskflow.dao.mapper.JobInfoMapper;
import com.taskflow.dao.support.JobExecutionFactory;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * 手动立即执行实现。
 *
 * <p>与 Cron 触发的区别：trigger_type=MANUAL，允许 DISABLED 任务，不推进 job_info.next_trigger_time。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ManualTriggerServiceImpl implements ManualTriggerService {

    private final JobInfoMapper jobInfoMapper;
    private final AdminProperties adminProperties;
    private final ManualExecutionLauncher executionLauncher;

    /**
     * 创建一次 MANUAL 执行：校验任务 -> 生成执行快照 -> 同事务写执行/Outbox/日志。
     */
    @Override
    @Transactional(rollbackFor = Exception.class) // 执行与 Outbox 必须同时成功或同时回滚
    public TriggerResultVO trigger(Long jobId) {
        // 1. 读取任务；不存在或已逻辑删除直接 404
        JobInfoDO job = jobInfoMapper.selectById(jobId);
        if (job == null) {
            throw new BizException(ErrorCode.JOB_NOT_FOUND);
        }
        // 2. 当前仅支持 BEAN 类型，HTTP 任务尚未实现
        if (!JobType.BEAN.name().equals(job.getJobType())) {
            throw new BizException(ErrorCode.BAD_REQUEST, "当前仅支持 BEAN 类型任务");
        }

        // 3. 使用数据库时间作为计划触发时间，并生成新的执行 ID
        LocalDateTime now = jobInfoMapper.selectDbNow();
        String executionId = UuidUtils.newUuid();
        // 派发阶段截止时间 = 当前时间 + 配置的派发超时
        LocalDateTime deadline = now.plusSeconds(adminProperties.getDispatchTimeoutSeconds());

        // 4. 从任务定义创建执行快照；手动触发不推进 next_trigger_time
        JobExecutionDO execution = JobExecutionFactory.create(
                job, executionId, TriggerType.MANUAL, now, deadline, null);
        // 5. 同事务写 execution + Outbox + 状态日志
        executionLauncher.launch(execution, "MANUAL");

        log.info("manual trigger created, jobId={}, executionId={}", jobId, executionId);
        // 6. 返回新建执行的关键信息，初始状态为 WAITING
        return TriggerResultVO.builder()
                .executionId(executionId)
                .jobId(job.getId())
                .triggerType(TriggerType.MANUAL.name())
                .scheduledTime(now)
                .executeStatus(ExecutionStatus.WAITING.name())
                .build();
    }
}
