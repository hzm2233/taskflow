package com.taskflow.admin.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.taskflow.admin.dto.request.JobCreateRequest;
import com.taskflow.admin.dto.request.JobUpdateRequest;
import com.taskflow.admin.service.JobService;
import com.taskflow.admin.service.ManualTriggerService;
import com.taskflow.admin.support.JobConverter;
import com.taskflow.admin.vo.JobVO;
import com.taskflow.admin.vo.TriggerResultVO;
import com.taskflow.common.api.PageResult;
import com.taskflow.common.constant.TaskFlowConstants;
import com.taskflow.common.enums.JobStatus;
import com.taskflow.common.enums.JobType;
import com.taskflow.common.enums.ScheduleMode;
import com.taskflow.common.exception.BizException;
import com.taskflow.common.exception.ErrorCode;
import com.taskflow.common.util.CronUtils;
import com.taskflow.dao.entity.JobInfoDO;
import com.taskflow.dao.mapper.JobInfoMapper;
import com.taskflow.dao.query.JobPageQuery;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

/**
 * 任务管理实现。所有状态修改都通过 job_info.version CAS，避免与 Scheduler 抢占互相覆盖。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class JobServiceImpl implements JobService {

    private final JobInfoMapper jobInfoMapper;
    private final ManualTriggerService manualTriggerService;
    private final ZoneId zoneId;

    /**
     * 创建任务。
     *
     * <p>先校验 Cron/重试策略，再用数据库时间计算下一次触发；ENABLED 才写 next_trigger_time。</p>
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public JobVO create(JobCreateRequest request) {
        // 1. 当前只支持 BEAN，HTTP 任务会明确返回 400，避免产生无法执行的任务。
        validateJobType(request.getJobType());
        // 2. 校验重试间隔关系，非法配置不允许落库。
        validateRetryPolicy(
                valueOrDefault(request.getRetryIntervalSeconds(), TaskFlowConstants.DEFAULT_RETRY_INTERVAL_SECONDS),
                valueOrDefault(request.getMaxRetryIntervalSeconds(),
                        TaskFlowConstants.DEFAULT_MAX_RETRY_INTERVAL_SECONDS));

        // 3. Cron 计算必须使用数据库时间 + 显式 ZoneId。
        LocalDateTime now = jobInfoMapper.selectDbNow(); // 数据库当前时间，避免多实例时钟不一致
        LocalDateTime next = computeNextOrThrow(request.getCronExpression(), now); // 计算下一次触发；非法 Cron 抛 INVALID_CRON

        // 4. 转换为 Entity（默认值/JSON 参数在此统一处理），ENABLED 才设置下一次触发。
        JobInfoDO job = new JobInfoDO();
        JobConverter.applyCreate(request, job); // DTO -> Entity，并补齐默认值/参数 JSON
        job.setNextTriggerTime(JobStatus.ENABLED.name().equals(job.getJobStatus()) ? next : null); // DISABLED 不参与扫描
        jobInfoMapper.insert(job); // 落库，id 由数据库自增生成

        log.info("job created, id={}, name={}, status={}", job.getId(), job.getJobName(), job.getJobStatus());
        // 5. 重新查询并返回，包含数据库生成的创建/更新时间。
        return get(job.getId());
    }

    /**
     * 全量更新任务配置（状态通过 enable/disable 修改）。
     *
     * <p>version CAS 防止覆盖 Scheduler 刚推进的 next_trigger_time。</p>
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public JobVO update(Long id, JobUpdateRequest request) {
        // 1. 读取当前任务（逻辑删除的任务会返回 404）。
        JobInfoDO job = requireJob(id);
        // 延迟任务是一次性定义，不能通过 Cron 全量编辑接口改造成周期任务。
        if (ScheduleMode.DELAY.name().equals(job.getScheduleMode())) {
            throw new BizException(ErrorCode.BAD_REQUEST,
                    "一次性延迟任务不支持通过普通更新接口修改，请取消后重新注册");
        }
        // 重试间隔必须满足 Tmax >= T0
        validateRetryPolicy(request.getRetryIntervalSeconds(), request.getMaxRetryIntervalSeconds());

        // 2. 用新的 Cron 计算下一次触发；DISABLED 时该值后续会被置空。
        LocalDateTime now = jobInfoMapper.selectDbNow();
        LocalDateTime next = computeNextOrThrow(request.getCronExpression(), now);

        // 3. 记录读取时的 version，更新时作为 CAS 条件。
        int expectedVersion = job.getVersion();
        JobConverter.applyUpdate(request, job); // 覆盖可编辑字段
        LocalDateTime nextTriggerTime = JobStatus.ENABLED.name().equals(job.getJobStatus()) ? next : null; // 只有启用状态才保留下一次触发

        // 4. 自定义 SQL 更新，允许显式把 next_trigger_time 写成 NULL。
        int rows = jobInfoMapper.updateConfig(job, expectedVersion, nextTriggerTime);
        // CAS 失败说明期间被 Scheduler 或其他请求修改过，要求客户端刷新重试
        if (rows == 0) {
            throw conflict();
        }
        log.info("job updated, id={}, name={}", id, job.getJobName());
        return get(id);
    }

    /**
     * 逻辑删除：同时停用任务并清空下一次触发；历史执行保留。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        JobInfoDO job = requireJob(id);
        // 带 version 的逻辑删除，避免删除期间被并发修改
        int rows = jobInfoMapper.logicalDelete(id, job.getVersion());
        if (rows == 0) {
            throw conflict();
        }
        log.info("job logically deleted, id={}, name={}", id, job.getJobName());
    }

    /**
     * 查询任务详情。
     */
    @Override
    public JobVO get(Long id) {
        // Entity -> VO，jobParams 从 JSON 字符串解析为 Map
        return JobConverter.toVO(requireJob(id));
    }

    /**
     * 任务分页：名称模糊匹配 + 状态过滤 + id 倒序。
     */
    @Override
    public PageResult<JobVO> page(JobPageQuery query) {
        // 1. 页码/页大小兜底，防止恶意大分页。
        long pageNo = Math.max(TaskFlowConstants.DEFAULT_PAGE, query.getPage()); // 页码至少为 1
        long pageSize = Math.min(Math.max(1, query.getSize()), TaskFlowConstants.MAX_PAGE_SIZE); // 页大小限制在 1~200
        Page<JobInfoDO> page = new Page<>(pageNo, pageSize); // 构造分页参数

        // 关键词与状态先做 trim，空字符串按“未传”处理
        String keyword = StringUtils.hasText(query.getKeyword()) ? query.getKeyword().trim() : null;
        String status = StringUtils.hasText(query.getJobStatus()) ? query.getJobStatus().trim() : null;

        // 2. MyBatis-Plus 逻辑删除会自动追加 deleted=0。
        LambdaQueryWrapper<JobInfoDO> wrapper = Wrappers.lambdaQuery();
        wrapper.like(StringUtils.hasText(keyword), JobInfoDO::getJobName, keyword) // 任务名模糊匹配
                .eq(StringUtils.hasText(status), JobInfoDO::getJobStatus, status) // 状态精确过滤
                .orderByDesc(JobInfoDO::getId); // 新任务排在前面

        // 3. 查询并转换为 VO，Controller 不直接接触 Entity。
        Page<JobInfoDO> result = jobInfoMapper.selectPage(page, wrapper);
        // 逐条 Entity -> VO
        List<JobVO> records = result.getRecords().stream().map(JobConverter::toVO).toList();
        // 组装统一分页结果
        return new PageResult<>(result.getTotal(), result.getCurrent(), result.getSize(), records);
    }

    /**
     * 启用任务：重新计算下一次触发，version CAS 更新。
     * 已启用时幂等返回，不重复推进时间。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public JobVO enable(Long id) {
        JobInfoDO job = requireJob(id);
        // 延迟任务的 next_trigger_time 触发后即清空，没有可恢复的一次性执行时间。
        if (ScheduleMode.DELAY.name().equals(job.getScheduleMode())) {
            throw new BizException(ErrorCode.BAD_REQUEST,
                    "一次性延迟任务不能重新启用，请重新注册");
        }
        // 已经是启用状态则直接返回，避免重复推进 next_trigger_time
        if (JobStatus.ENABLED.name().equals(job.getJobStatus())) {
            return JobConverter.toVO(job);
        }

        // 以数据库时间计算下一次 Cron 触发
        LocalDateTime now = jobInfoMapper.selectDbNow();
        LocalDateTime next = computeNextOrThrow(job.getCronExpression(), now);
        // CAS 更新状态与下一次触发时间
        int rows = jobInfoMapper.casUpdateStatus(
                id, job.getVersion(), JobStatus.ENABLED.name(), next);
        if (rows == 0) {
            throw conflict();
        }
        log.info("job enabled, id={}, nextTriggerTime={}", id, next);
        return get(id);
    }

    /**
     * 停用任务：状态置 DISABLED 并清空 next_trigger_time，停止 Cron 扫描。
     * 已停用时幂等返回。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public JobVO disable(Long id) {
        JobInfoDO job = requireJob(id);
        // 已经是停用状态则直接返回，保证接口幂等
        if (JobStatus.DISABLED.name().equals(job.getJobStatus())) {
            return JobConverter.toVO(job);
        }

        // 停用时把 next_trigger_time 置 NULL，Cron 扫描不会再命中
        int rows = jobInfoMapper.casUpdateStatus(
                id, job.getVersion(), JobStatus.DISABLED.name(), null);
        if (rows == 0) {
            throw conflict();
        }
        log.info("job disabled, id={}", id);
        return get(id);
    }

    /**
     * 立即执行：允许 DISABLED 任务，委托 ManualTriggerService 写执行 + Outbox。
     */
    @Override
    public TriggerResultVO trigger(Long id) {
        // 手动触发与 Cron 触发解耦，不推进 next_trigger_time
        return manualTriggerService.trigger(id);
    }

    /**
     * 按 ID 读取任务；不存在或已逻辑删除时抛 JOB_NOT_FOUND。
     */
    private JobInfoDO requireJob(Long id) {
        JobInfoDO job = jobInfoMapper.selectById(id); // MyBatis-Plus 自动追加 deleted=0
        if (job == null) {
            throw new BizException(ErrorCode.JOB_NOT_FOUND);
        }
        return job;
    }

    /**
     * 当前只实现 BEAN 类型任务。
     */
    private void validateJobType(JobType jobType) {
        // jobType 允许为 null（由转换器补默认值），非 null 时必须是 BEAN
        if (jobType != null && jobType != JobType.BEAN) {
            throw new BizException(ErrorCode.BAD_REQUEST, "当前仅支持 BEAN 类型任务");
        }
    }

    /**
     * 校验重试退避配置：最大间隔不能小于初始间隔。
     */
    private void validateRetryPolicy(Integer retryIntervalSeconds, Integer maxRetryIntervalSeconds) {
        int base = valueOrDefault(retryIntervalSeconds, TaskFlowConstants.DEFAULT_RETRY_INTERVAL_SECONDS); // T0
        int max = valueOrDefault(maxRetryIntervalSeconds,
                TaskFlowConstants.DEFAULT_MAX_RETRY_INTERVAL_SECONDS); // Tmax
        // 指数退避要求 Tmax >= T0
        if (max < base) {
            throw new BizException(ErrorCode.BAD_REQUEST, "最大重试间隔不能小于初始重试间隔");
        }
    }

    /**
     * 计算下一次触发时间；Cron 非法时转换为业务异常。
     */
    private LocalDateTime computeNextOrThrow(String cronExpression, LocalDateTime now) {
        try {
            // 使用显式 ZoneId 计算，保证多实例/容器时区一致
            return CronUtils.requireNext(cronExpression, now, zoneId);
        } catch (IllegalArgumentException e) {
            throw new BizException(ErrorCode.INVALID_CRON, "Cron 表达式不合法: " + e.getMessage());
        }
    }

    /**
     * version CAS 失败时的统一异常。
     */
    private BizException conflict() {
        return new BizException(ErrorCode.CONFLICT, "任务已被其他操作修改，请刷新后重试");
    }

    /**
     * null 时回退默认值。
     */
    private int valueOrDefault(Integer value, int defaultValue) {
        return value == null ? defaultValue : value;
    }
}
