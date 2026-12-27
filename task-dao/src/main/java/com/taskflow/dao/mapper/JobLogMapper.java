package com.taskflow.dao.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.taskflow.dao.entity.JobLogDO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * job_log 执行日志表数据访问接口。
 *
 * <p>日志只追加不更新；状态流转审计（STATE）与 Handler 业务日志（EXECUTION）共用本表。</p>
 */
@Mapper
public interface JobLogMapper extends BaseMapper<JobLogDO> {

    /**
     * 按执行 ID 升序查询日志，limit 由调用方限制。
     */
    List<JobLogDO> selectByExecutionId(@Param("executionId") String executionId,
                                       @Param("limit") int limit);
}
