package com.taskflow.admin.service;

import com.taskflow.admin.dto.request.JobCreateRequest;
import com.taskflow.admin.dto.request.JobUpdateRequest;
import com.taskflow.admin.vo.JobVO;
import com.taskflow.admin.vo.TriggerResultVO;
import com.taskflow.common.api.PageResult;
import com.taskflow.dao.query.JobPageQuery;

/**
 * 任务管理。
 */
public interface JobService {

    /** 创建任务；ENABLED 时同步计算 next_trigger_time。 */
    JobVO create(JobCreateRequest request);

    /** 全量更新任务配置；用 version CAS 防止覆盖 Scheduler 的推进。 */
    JobVO update(Long id, JobUpdateRequest request);

    /** 逻辑删除任务，并停用、清空下一次触发。 */
    void delete(Long id);

    /** 查询任务详情。 */
    JobVO get(Long id);

    /** 任务分页：名称模糊匹配 + 状态过滤。 */
    PageResult<JobVO> page(JobPageQuery query);

    /** 启用任务并计算下一次触发；已启用时幂等返回。 */
    JobVO enable(Long id);

    /** 停用任务并清空下一次触发；已停用时幂等返回。 */
    JobVO disable(Long id);

    /** 立即执行；允许 DISABLED 任务，只落执行与 Outbox。 */
    TriggerResultVO trigger(Long id);
}
