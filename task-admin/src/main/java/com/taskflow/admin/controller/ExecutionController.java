package com.taskflow.admin.controller;

import com.taskflow.admin.service.ExecutionService;
import com.taskflow.admin.vo.ExecutionLogVO;
import com.taskflow.admin.vo.ExecutionVO;
import com.taskflow.admin.vo.TriggerResultVO;
import com.taskflow.common.api.PageResult;
import com.taskflow.common.api.R;
import com.taskflow.dao.query.ExecutionPageQuery;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 执行记录查询与手动重试 API。
 */
@Validated // 开启路径参数与请求参数校验
@RestController
@RequestMapping("/api/executions") // 统一前缀
@RequiredArgsConstructor
public class ExecutionController {

    /** 执行记录服务。 */
    private final ExecutionService executionService;

    /** 执行分页：任务/执行 ID/状态/时间范围；默认最近 7 天。 */
    @GetMapping
    public R<PageResult<ExecutionVO>> page(@ModelAttribute ExecutionPageQuery query) { // 查询条件从 URL 参数绑定
        // 返回分页结果，时间范围由 Service 兜底
        return R.ok(executionService.page(query));
    }

    /** 执行详情。 */
    @GetMapping("/{executionId}")
    public R<ExecutionVO> get(@PathVariable @NotBlank String executionId) { // 执行 ID 不能为空
        // 查不到时 Service 抛 EXECUTION_NOT_FOUND
        return R.ok(executionService.get(executionId));
    }

    /** 执行日志：STATE + EXECUTION，按 id 升序，limit 最大 5000。 */
    @GetMapping("/{executionId}/logs")
    public R<List<ExecutionLogVO>> logs(
            @PathVariable @NotBlank String executionId,
            @RequestParam(defaultValue = "1000") @Min(1) @Max(5000) int limit) { // 单次最多 5000 条
        // 返回状态审计日志与业务日志
        return R.ok(executionService.logs(executionId, limit));
    }

    /** 手动重试：只允许 FAILED/TIMEOUT，创建新执行并重新拥有重试预算。 */
    @PostMapping("/{executionId}/retry")
    public R<TriggerResultVO> retry(@PathVariable @NotBlank String executionId) {
        // 新建执行 + Outbox，父执行 ID 指向原执行
        return R.ok(executionService.retry(executionId));
    }
}
