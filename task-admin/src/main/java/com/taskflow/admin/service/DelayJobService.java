package com.taskflow.admin.service;

import com.taskflow.admin.dto.request.DelayJobCreateRequest;
import com.taskflow.admin.vo.DelayJobCancelVO;
import com.taskflow.admin.vo.DelayJobVO;

/**
 * 一次性延迟任务注册与取消。
 */
public interface DelayJobService {

    /**
     * 幂等注册延迟任务。
     *
     * @param request 延迟任务配置
     * @return 任务 ID 与计划时间；同一幂等键重复请求返回原任务
     */
    DelayJobVO create(DelayJobCreateRequest request);

    /**
     * 取消尚未触发的延迟任务。
     *
     * @param jobId 任务 ID
     * @return 取消结果；已触发时 alreadyExecuted=true
     */
    DelayJobCancelVO cancel(Long jobId);
}
