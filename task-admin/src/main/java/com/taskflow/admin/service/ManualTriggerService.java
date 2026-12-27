package com.taskflow.admin.service;

import com.taskflow.admin.vo.TriggerResultVO;

/**
 * 手动立即执行。允许对 DISABLED 任务触发，但只落执行记录与 Outbox，不直接发 MQ。
 */
public interface ManualTriggerService {

    /**
     * 对指定任务创建一次 MANUAL 执行。
     *
     * @param jobId 任务 ID
     * @return 新执行的关键信息
     */
    TriggerResultVO trigger(Long jobId);
}
