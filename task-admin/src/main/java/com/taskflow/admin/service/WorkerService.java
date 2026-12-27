package com.taskflow.admin.service;

import com.taskflow.admin.vo.WorkerVO;

import java.util.List;

/**
 * Worker 节点查询。
 */
public interface WorkerService {

    /**
     * 查询全部 Worker 节点，状态以 Redis 心跳实时判断。
     */
    List<WorkerVO> list();
}
