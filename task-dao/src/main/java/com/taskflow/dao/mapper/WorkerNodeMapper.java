package com.taskflow.dao.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.taskflow.dao.entity.WorkerNodeDO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * worker_node Worker 节点表数据访问接口。
 *
 * <p>Redis 心跳负责存活判断，本表保存注册信息以及 Admin 检查器修正后的节点状态。</p>
 */
@Mapper
public interface WorkerNodeMapper extends BaseMapper<WorkerNodeDO> {

    /**
     * 注册或刷新心跳。首次插入记录 register_time，后续不覆盖注册时间。
     */
    int upsertOnline(@Param("workerId") String workerId,
                     @Param("workerIp") String workerIp,
                     @Param("workerPort") int workerPort);

    /**
     * 优雅停机时把节点状态置为 OFFLINE。
     *
     * @param workerId Worker 唯一标识
     * @return 受影响行数
     */
    int markOffline(@Param("workerId") String workerId);

    /**
     * Admin 检查器根据 Redis 心跳修正节点状态；状态相同则不产生更新，减少写放大。
     *
     * @param workerStatus 目标状态 ONLINE / OFFLINE
     * @return 1 表示状态发生变化，0 表示无需更新
     */
    int updateStatus(@Param("workerId") String workerId,
                     @Param("workerStatus") String workerStatus);
}
