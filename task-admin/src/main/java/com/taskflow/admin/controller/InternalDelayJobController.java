package com.taskflow.admin.controller;

import com.taskflow.admin.dto.request.DelayJobCreateRequest;
import com.taskflow.admin.service.DelayJobService;
import com.taskflow.admin.support.InternalTokenVerifier;
import com.taskflow.admin.vo.DelayJobCancelVO;
import com.taskflow.admin.vo.DelayJobVO;
import com.taskflow.common.api.R;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 供 Mall 等可信内部系统注册/取消一次性延迟任务。
 *
 * <p>该接口不依赖浏览器登录态，所有请求必须携带 X-Internal-Token。
 * 令牌未配置或不匹配时统一拒绝。</p>
 */
@Validated
@RestController
@RequestMapping("/api/internal/delay-jobs")
@RequiredArgsConstructor
public class InternalDelayJobController {

    private final DelayJobService delayJobService;
    private final InternalTokenVerifier tokenVerifier;

    /** 幂等注册延迟任务。 */
    @PostMapping
    public R<DelayJobVO> create(
            @RequestHeader(value = "X-Internal-Token", required = false) String token,
            @Valid @RequestBody DelayJobCreateRequest request) {
        // 所有业务校验之前先完成鉴权，避免未授权请求探测任务参数规则。
        tokenVerifier.verify(token);
        return R.ok(delayJobService.create(request));
    }

    /** 取消尚未触发的延迟任务；重复取消是幂等的。 */
    @DeleteMapping("/{jobId}")
    public R<DelayJobCancelVO> cancel(
            @RequestHeader(value = "X-Internal-Token", required = false) String token,
            @PathVariable @Positive Long jobId) {
        tokenVerifier.verify(token);
        return R.ok(delayJobService.cancel(jobId));
    }
}
