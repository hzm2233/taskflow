package com.taskflow.admin.service.impl;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.taskflow.admin.dto.request.DelayJobCreateRequest;
import com.taskflow.admin.service.DelayJobService;
import com.taskflow.admin.vo.DelayJobCancelVO;
import com.taskflow.admin.vo.DelayJobVO;
import com.taskflow.common.constant.TaskFlowConstants;
import com.taskflow.common.enums.JobStatus;
import com.taskflow.common.enums.JobType;
import com.taskflow.common.enums.ScheduleMode;
import com.taskflow.common.exception.BizException;
import com.taskflow.common.exception.ErrorCode;
import com.taskflow.common.util.JsonUtils;
import com.taskflow.dao.entity.JobExecutionDO;
import com.taskflow.dao.entity.JobInfoDO;
import com.taskflow.dao.mapper.JobExecutionMapper;
import com.taskflow.dao.mapper.JobInfoMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.Objects;

/**
 * 延迟任务实现。
 *
 * <p>本类只创建 job_info 定义，不自行启动线程或复制 MQ 链路。任务到期后仍由
 * JobDueScanTask → JobTriggerService → job_execution/job_outbox → RabbitMQ → Worker 执行。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DelayJobServiceImpl implements DelayJobService {

    private final JobInfoMapper jobInfoMapper;
    private final JobExecutionMapper jobExecutionMapper;

    /**
     * 创建一次性延迟任务。
     *
     * <p>先按 idempotency_key 查已有任务；并发插入时数据库唯一索引仍能兜底，
     * 捕获 DuplicateKeyException 后再查询已有任务并返回。</p>
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public DelayJobVO create(DelayJobCreateRequest request) {
        // 1. 重试退避配置必须满足 Tmax >= T0，和普通 Cron 任务保持一致。
        validateRetryPolicy(request.getRetryIntervalSeconds(), request.getMaxRetryIntervalSeconds());

        // 2. 使用数据库时间判断计划时间，避免 Admin 与数据库服务器时钟不一致。
        LocalDateTime now = jobInfoMapper.selectDbNow();
        if (request.getExecuteAt() == null) {
            throw new BizException(ErrorCode.BAD_REQUEST, "executeAt 不能为空");
        }
        // TaskFlow 长时间不可用后，Mall 发件箱可能带来已经过期的执行时间。
        // 这种情况下立即到期执行；Mall 关单接口仍会检查订单最终状态和支付截止时间。
        LocalDateTime effectiveExecuteAt = request.getExecuteAt().isAfter(now)
                ? request.getExecuteAt()
                : now;

        String idempotencyKey = request.getIdempotencyKey().trim();
        // 3. 幂等快路径：常见网络重试会直接命中这里。
        JobInfoDO existing = jobInfoMapper.selectByIdempotencyKey(idempotencyKey);
        if (existing != null) {
            return toReplay(existing, request);
        }

        // 4. 构造统一任务定义。延迟任务与 Cron 任务共用 job_info 与执行快照字段。
        JobInfoDO job = new JobInfoDO();
        job.setJobName(request.getJobName().trim());
        // 延迟任务同样支持任务组隔离；空值保持原行为，进入 DEFAULT 业务队列。
        job.setJobGroup(normalizeJobGroup(request));
        job.setHandlerName(request.getHandlerName().trim());
        job.setJobType(JobType.BEAN.name());
        job.setScheduleMode(ScheduleMode.DELAY.name());
        job.setIdempotencyKey(idempotencyKey);
        // 延迟任务不使用 Cron；数据库列必须允许 NULL。
        job.setCronExpression(null);
        job.setJobParams(normalizeParams(request.getJobParams()));
        job.setJobStatus(JobStatus.ENABLED.name());
        job.setTimeoutSeconds(valueOrDefault(
                request.getTimeoutSeconds(), TaskFlowConstants.DEFAULT_TIMEOUT_SECONDS));
        job.setMaxRetry(valueOrDefault(
                request.getMaxRetry(), TaskFlowConstants.DEFAULT_MAX_RETRY));
        job.setRetryIntervalSeconds(valueOrDefault(
                request.getRetryIntervalSeconds(), TaskFlowConstants.DEFAULT_RETRY_INTERVAL_SECONDS));
        job.setMaxRetryIntervalSeconds(valueOrDefault(
                request.getMaxRetryIntervalSeconds(),
                TaskFlowConstants.DEFAULT_MAX_RETRY_INTERVAL_SECONDS));
        // 调度器只扫描 next_trigger_time <= NOW 的任务，这里写入未来一次性时间。
        job.setNextTriggerTime(effectiveExecuteAt);
        job.setDescription(trimToNull(request.getDescription()));
        job.setVersion(0);
        job.setDeleted(0);

        try {
            jobInfoMapper.insert(job);
        } catch (DuplicateKeyException duplicate) {
            // 5. 并发注册：另一请求已经写入同一幂等键，回查并返回已有任务。
            JobInfoDO winner = jobInfoMapper.selectByIdempotencyKey(idempotencyKey);
            if (winner == null) {
                throw duplicate;
            }
            return toReplay(winner, request);
        }

        log.info("delay job created, jobId={}, handler={}, executeAt={}, idempotencyKey={}",
                job.getId(), job.getHandlerName(), job.getNextTriggerTime(), idempotencyKey);
        return toVO(job, false);
    }

    /**
     * 取消尚未触发的任务。
     *
     * <p>如果任务已经被 Scheduler 抢占，则 job_status 已变为 DISABLED 且能查到执行实例；
     * 此时返回 alreadyExecuted=true，而不是把执行中的任务伪装成取消成功。</p>
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public DelayJobCancelVO cancel(Long jobId) {
        JobInfoDO job = jobInfoMapper.selectById(jobId);
        if (job == null) {
            throw new BizException(ErrorCode.JOB_NOT_FOUND);
        }
        if (!ScheduleMode.DELAY.name().equals(job.getScheduleMode())) {
            throw new BizException(ErrorCode.BAD_REQUEST, "只有 DELAY 任务可以调用取消接口");
        }

        long executionCount = jobExecutionMapper.selectCount(
                Wrappers.<JobExecutionDO>lambdaQuery().eq(JobExecutionDO::getJobId, jobId));
        // 任务已停用/触发：区分“之前已取消”和“已经产生执行实例”。
        if (!JobStatus.ENABLED.name().equals(job.getJobStatus())
                || job.getNextTriggerTime() == null) {
            return DelayJobCancelVO.builder()
                    .jobId(jobId)
                    .cancelled(executionCount == 0)
                    .alreadyExecuted(executionCount > 0)
                    .jobStatus(job.getJobStatus())
                    .executeAt(null)
                    .build();
        }

        // 与 Scheduler 的 casFireDelay 使用同一个 version；并发时只有一方成功。
        int affected = jobInfoMapper.casCancelDelay(jobId, job.getVersion());
        if (affected == 0) {
            throw new BizException(ErrorCode.CONFLICT, "任务状态已变化，请刷新后重试");
        }

        log.info("delay job cancelled, jobId={}, executeAt={}", jobId, job.getNextTriggerTime());
        return DelayJobCancelVO.builder()
                .jobId(jobId)
                .cancelled(true)
                .alreadyExecuted(false)
                .jobStatus(JobStatus.DISABLED.name())
                .executeAt(null)
                .build();
    }

    /**
     * 校验已存在任务确实属于同一业务请求。
     *
     * <p>幂等键不能静默指向另一执行时间或 Handler 的任务，否则调用方会误以为本次注册成功。</p>
     */
    private DelayJobVO toReplay(JobInfoDO existing, DelayJobCreateRequest request) {
        // 计划时间可能因“迟到补偿”被服务端收敛为当前时间，因此幂等校验只看调度模式和 Handler。
        // 真正的业务重复保护由 Mall 订单状态条件更新完成。
        if (!ScheduleMode.DELAY.name().equals(existing.getScheduleMode())
                || !Objects.equals(existing.getHandlerName(), request.getHandlerName().trim())
                || !Objects.equals(existing.getJobGroup(), normalizeJobGroup(request))) {
            throw new BizException(ErrorCode.CONFLICT,
                    "幂等键已被不同的延迟任务使用");
        }
        return toVO(existing, true);
    }

    private DelayJobVO toVO(JobInfoDO job, boolean replay) {
        return DelayJobVO.builder()
                .jobId(job.getId())
                .jobName(job.getJobName())
                .executeAt(job.getNextTriggerTime())
                .jobStatus(job.getJobStatus())
                .scheduleMode(job.getScheduleMode())
                .idempotentReplay(replay)
                .build();
    }

    private void validateRetryPolicy(Integer retryIntervalSeconds,
                                     Integer maxRetryIntervalSeconds) {
        int base = valueOrDefault(
                retryIntervalSeconds, TaskFlowConstants.DEFAULT_RETRY_INTERVAL_SECONDS);
        int max = valueOrDefault(
                maxRetryIntervalSeconds, TaskFlowConstants.DEFAULT_MAX_RETRY_INTERVAL_SECONDS);
        if (max < base) {
            throw new BizException(ErrorCode.BAD_REQUEST,
                    "最大重试间隔不能小于初始重试间隔");
        }
    }

    private String normalizeParams(Map<String, Object> params) {
        if (params == null || params.isEmpty()) {
            return "{}";
        }
        String json = JsonUtils.toJson(params);
        if (json.length() > TaskFlowConstants.MAX_JOB_PARAMS_LENGTH) {
            throw new BizException(ErrorCode.BAD_REQUEST,
                    "任务参数超过最大长度 " + TaskFlowConstants.MAX_JOB_PARAMS_LENGTH + " 字符");
        }
        return json;
    }

    private int valueOrDefault(Integer value, int defaultValue) {
        return value == null ? defaultValue : value;
    }

    private String trimToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }

    /** 显式 JSON null 与未传字段统一按 DEFAULT 处理。 */
    private String normalizeJobGroup(DelayJobCreateRequest request) {
        return request.getJobGroup() == null
                ? TaskFlowConstants.DEFAULT_JOB_GROUP : request.getJobGroup().trim();
    }
}
