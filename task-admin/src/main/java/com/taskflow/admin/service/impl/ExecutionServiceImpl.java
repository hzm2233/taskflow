package com.taskflow.admin.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.taskflow.admin.config.AdminProperties;
import com.taskflow.admin.service.ExecutionService;
import com.taskflow.admin.support.ExecutionConverter;
import com.taskflow.admin.support.ManualExecutionLauncher;
import com.taskflow.admin.vo.ExecutionLogVO;
import com.taskflow.admin.vo.ExecutionVO;
import com.taskflow.admin.vo.TriggerResultVO;
import com.taskflow.common.api.PageResult;
import com.taskflow.common.constant.TaskFlowConstants;
import com.taskflow.common.enums.ExecutionStatus;
import com.taskflow.common.enums.TriggerType;
import com.taskflow.common.exception.BizException;
import com.taskflow.common.exception.ErrorCode;
import com.taskflow.common.util.UuidUtils;
import com.taskflow.dao.entity.JobExecutionDO;
import com.taskflow.dao.mapper.JobExecutionMapper;
import com.taskflow.dao.mapper.JobInfoMapper;
import com.taskflow.dao.mapper.JobLogMapper;
import com.taskflow.dao.query.ExecutionPageQuery;
import com.taskflow.dao.support.JobExecutionFactory;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 执行记录查询与手动重试实现。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ExecutionServiceImpl implements ExecutionService {

    /** 单次日志查询上限，防止一次拉取过多日志。 */
    private static final int MAX_LOG_LIMIT = 5000;

    private final JobExecutionMapper jobExecutionMapper;
    private final JobLogMapper jobLogMapper;
    private final JobInfoMapper jobInfoMapper;
    private final AdminProperties adminProperties;
    private final ManualExecutionLauncher executionLauncher;

    /**
     * 执行分页查询。
     *
     * <p>默认只查最近 N 天，避免全表扫描；时间范围利用 idx_create_time。</p>
     */
    @Override
    public PageResult<ExecutionVO> page(ExecutionPageQuery query) {
        // 1. 页码/页大小兜底。
        long pageNo = Math.max(TaskFlowConstants.DEFAULT_PAGE, query.getPage()); // 页码至少为 1
        long pageSize = Math.min(Math.max(1, query.getSize()), TaskFlowConstants.MAX_PAGE_SIZE); // 页大小限制在 1~200

        // 2. 默认时间范围：数据库当前时间往前 N 天。
        LocalDateTime now = jobInfoMapper.selectDbNow(); // 使用数据库时间，避免应用服务器时钟漂移
        LocalDateTime endTime = query.getEndTime() == null ? now : query.getEndTime(); // 未传结束时间则截止到当前
        int defaultDays = Math.max(1, adminProperties.getExecutionQueryDefaultDays()); // 默认天数至少为 1
        LocalDateTime startTime = query.getStartTime() == null ? endTime.minusDays(defaultDays) : query.getStartTime(); // 未传开始时间则取最近 N 天
        // 时间范围颠倒直接拒绝，避免无意义的空查询
        if (startTime.isAfter(endTime)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "开始时间不能晚于结束时间");
        }

        // 3. 动态过滤：任务/执行 ID/状态/时间范围，按创建时间倒序。
        LambdaQueryWrapper<JobExecutionDO> wrapper = Wrappers.lambdaQuery();
        // 任务 ID 过滤：仅当传入 jobId 时拼接条件
        wrapper.eq(query.getJobId() != null, JobExecutionDO::getJobId,
                        query.getJobId())
                .eq(StringUtils.hasText(query.getJobGroup()), JobExecutionDO::getJobGroup,
                        query.getJobGroup())
                .eq(StringUtils.hasText(query.getExecutionId()),
                        JobExecutionDO::getExecutionId, query.getExecutionId()) // 执行 ID 精确匹配
                .eq(StringUtils.hasText(query.getExecuteStatus()), JobExecutionDO::getExecuteStatus, query.getExecuteStatus()) // 状态过滤
                .ge(JobExecutionDO::getCreateTime, startTime) // 创建时间 >= 起始时间
                .le(JobExecutionDO::getCreateTime, endTime) // 创建时间 <= 结束时间
                .orderByDesc(JobExecutionDO::getCreateTime) // 先按创建时间倒序
                .orderByDesc(JobExecutionDO::getId); // 同一时间戳再按 id 倒序，保证排序稳定

        // 4. 分页查询并转换 VO。
        Page<JobExecutionDO> page = new Page<>(pageNo, pageSize); // 构造 MyBatis-Plus 分页参数
        Page<JobExecutionDO> result = jobExecutionMapper.selectPage(page, wrapper); // 执行分页 SQL
        // 每条 DO 转成对外的 VO，避免 Controller 直接接触 Entity
        List<ExecutionVO> records = result.getRecords().stream().map(ExecutionConverter::toVO).toList();
        // 组装统一分页结果：总数、当前页、页大小、记录
        return new PageResult<>(result.getTotal(), result.getCurrent(), result.getSize(), records);
    }

    /**
     * 执行详情。
     */
    @Override
    public ExecutionVO get(String executionId) {
        // 按全局唯一执行 ID 查单条记录
        JobExecutionDO execution = jobExecutionMapper.selectByExecutionId(executionId);
        // 不存在直接抛业务异常，由全局异常处理器转换为错误响应
        if (execution == null) {
            throw new BizException(ErrorCode.EXECUTION_NOT_FOUND);
        }
        return ExecutionConverter.toVO(execution);
    }

    /**
     * 执行日志：STATE + EXECUTION，limit 最大 5000。
     */
    @Override
    public List<ExecutionLogVO> logs(String executionId, int limit) {
        // 先确认执行存在，避免为不存在的执行返回空列表造成误解
        JobExecutionDO execution = jobExecutionMapper.selectByExecutionId(executionId);
        if (execution == null) {
            throw new BizException(ErrorCode.EXECUTION_NOT_FOUND);
        }
        // 日志条数限制在 1~5000，防止一次拉取过多
        int effectiveLimit = Math.min(Math.max(1, limit), MAX_LOG_LIMIT);
        // 按 executionId 查询日志，并逐条转换为 VO
        return jobLogMapper.selectByExecutionId(executionId, effectiveLimit).stream().map(ExecutionConverter::toLogVO).toList();
    }

    /**
     * 手动重试：
     * 1. 只允许 FAILED/TIMEOUT；
     * 2. 基于原执行快照创建新 executionId；
     * 3. parent_execution_id 指向原执行，retry_count 重置为 0；
     * 4. 复用 ManualExecutionLauncher 写执行 + Outbox + 状态日志。
     */
    @Override
    @Transactional(rollbackFor = Exception.class) // 执行、Outbox、日志必须同事务
    public TriggerResultVO retry(String executionId) {
        // 1. 读取原执行并校验终态。
        JobExecutionDO source = jobExecutionMapper.selectByExecutionId(executionId);
        if (source == null) {
            throw new BizException(ErrorCode.EXECUTION_NOT_FOUND);
        }
        // 1.1定义手动重试的约束  避免发生冲突
        // 只有失败或超时的执行允许手动重试；运行中/成功的执行不满足重试语义
        if (!ExecutionStatus.FAILED.name().equals(source.getExecuteStatus()) && !ExecutionStatus.TIMEOUT.name().equals(source.getExecuteStatus())) {
            throw new BizException(ErrorCode.CONFLICT, "只有失败或超时的执行可以手动重试，当前状态=" + source.getExecuteStatus());
        }

        // 2. 新执行使用新的 executionId，调度时间=当前时间。
        LocalDateTime now = jobInfoMapper.selectDbNow(); // 以数据库时间为准
        String newExecutionId = UuidUtils.newUuid(); // 生成新的全局唯一执行 ID
        LocalDateTime deadline = now.plusSeconds(adminProperties.getDispatchTimeoutSeconds()); // 派发阶段截止时间

        // 3. 从原执行复制 handler/params/超时/重试配置快照，retry_count 重置。
        JobExecutionDO newExecution = JobExecutionFactory.createFromExecution(source, newExecutionId, TriggerType.MANUAL_RETRY, now, deadline, source.getExecutionId());

        // 4. 同事务写执行、Outbox、状态日志；父执行 ID 保留审计链。
        executionLauncher.launch(newExecution, "MANUAL_RETRY, parentExecutionId=" + source.getExecutionId());

        log.info("manual retry created, sourceExecutionId={}, newExecutionId={}", executionId, newExecutionId);
        // 返回新建执行的关键信息，状态为 WAITING，等待 Outbox 派发
        return TriggerResultVO.builder().executionId(newExecutionId).jobId(source.getJobId()).triggerType(TriggerType.MANUAL_RETRY.name()).scheduledTime(now).executeStatus(ExecutionStatus.WAITING.name()).build();
    }
}
