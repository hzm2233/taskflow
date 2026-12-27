package com.taskflow.admin.controller;

import com.taskflow.admin.dto.request.JobCreateRequest;
import com.taskflow.admin.dto.request.JobUpdateRequest;
import com.taskflow.admin.service.JobService;
import com.taskflow.admin.vo.JobVO;
import com.taskflow.admin.vo.TriggerResultVO;
import com.taskflow.common.api.PageResult;
import com.taskflow.common.api.R;
import com.taskflow.dao.query.JobPageQuery;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 任务管理 API。
 */
@Validated // 开启 @Positive 等参数校验
@RestController
@RequestMapping("/api/jobs") // 统一前缀
@RequiredArgsConstructor
public class JobController {

    /** 任务管理服务。 */
    private final JobService jobService;

    /** 创建任务。 */
    @PostMapping
    public R<JobVO> create(@Valid @RequestBody JobCreateRequest request) { // 请求体做 Bean Validation
        // 校验 Cron/重试策略后落库，并回查完整 VO
        return R.ok(jobService.create(request));
    }

    /** 全量更新任务配置（状态通过 enable/disable 修改）。 */
    @PutMapping("/{id}")
    public R<JobVO> update(@PathVariable @Positive Long id, // 任务 ID 必须为正数
                           @Valid @RequestBody JobUpdateRequest request) {
        // 使用 version CAS 更新配置与下一次触发时间
        return R.ok(jobService.update(id, request));
    }

    /** 逻辑删除任务，同时停用并清空下一次触发。 */
    @DeleteMapping("/{id}")
    public R<Void> delete(@PathVariable @Positive Long id) {
        // 历史执行记录保留，任务行仅打删除标记
        jobService.delete(id);
        return R.ok();
    }

    /** 任务详情。 */
    @GetMapping("/{id}")
    public R<JobVO> get(@PathVariable @Positive Long id) {
        // 不存在或已逻辑删除时返回 JOB_NOT_FOUND
        return R.ok(jobService.get(id));
    }

    /** 任务分页：keyword + jobStatus + page/size。 */
    @GetMapping
    public R<PageResult<JobVO>> page(@ModelAttribute JobPageQuery query) { // 查询条件从 URL 参数绑定
        // 返回任务分页结果
        return R.ok(jobService.page(query));
    }

    /** 启用任务并计算下一次触发。 */
    @PostMapping("/{id}/enable")
    public R<JobVO> enable(@PathVariable @Positive Long id) {
        // 已启用时幂等返回，不重复推进 next_trigger_time
        return R.ok(jobService.enable(id));
    }

    /** 停用任务并清空下一次触发。 */
    @PostMapping("/{id}/disable")
    public R<JobVO> disable(@PathVariable @Positive Long id) {
        // 置为 DISABLED 后 Cron 扫描不会再命中
        return R.ok(jobService.disable(id));
    }

    /** 立即执行：允许 DISABLED，写执行 + Outbox，不直接发 MQ。 */
    @PostMapping("/{id}/trigger")
    public R<TriggerResultVO> trigger(@PathVariable @Positive Long id) {
        // 委托 ManualTriggerService 创建执行实例并落 Outbox
        return R.ok(jobService.trigger(id));
    }
}
