package com.taskflow.admin.service;

import com.taskflow.admin.vo.ExecutionLogVO;
import com.taskflow.admin.vo.ExecutionVO;
import com.taskflow.admin.vo.TriggerResultVO;
import com.taskflow.common.api.PageResult;
import com.taskflow.dao.query.ExecutionPageQuery;

import java.util.List;

/**
 * 执行记录查询与手动重试。
 */
public interface ExecutionService {

    //分页查询执行记录（必须带时间范围，走 idx_create_time）
    PageResult<ExecutionVO> page(ExecutionPageQuery query);

    //按执行 ID 查单条执行详情
    ExecutionVO get(String executionId);

    //按执行 ID 查执行日志，最多返回 limit 条
    List<ExecutionLogVO> logs(String executionId, int limit);

    //手动重试失败/超时执行，返回新建的触发结果
    TriggerResultVO retry(String executionId);
}
