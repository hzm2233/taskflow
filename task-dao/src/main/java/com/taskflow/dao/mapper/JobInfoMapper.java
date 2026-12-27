package com.taskflow.dao.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.taskflow.dao.entity.JobInfoDO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

/**
 * job_info 任务定义表数据访问接口。
 *
 * <p>Scheduler 与管理面都会修改任务，所有写操作都带 version 乐观锁，
 * 冲突时返回 0，由调用方决定重新读取还是直接报错。</p>
 */
@Mapper
public interface JobInfoMapper extends BaseMapper<JobInfoDO> {

    /**
     * 使用数据库时间作为调度基准，避免多实例 JVM 时钟差异。
     */
    LocalDateTime selectDbNow();

    /**
     * 按外部幂等键查询任务。
     *
     * <p>延迟任务注册接口先查该键；即使并发插入，也由数据库唯一索引兜底。</p>
     */
    JobInfoDO selectByIdempotencyKey(@Param("idempotencyKey") String idempotencyKey);

    /**
     * 查询到期且启用的任务。只返回 ENABLED + 未删除 + next_trigger_time 已到期的记录。
     */
    List<JobInfoDO> selectDueJobs(@Param("now") LocalDateTime now, @Param("limit") int limit);

    /**
     * 乐观锁推进下一次触发时间。成功返回 1，竞争失败或任务被修改返回 0。
     */
    int casAdvanceTrigger(@Param("id") Long id,
                          @Param("expectedVersion") Integer expectedVersion,
                          @Param("nextTriggerTime") LocalDateTime nextTriggerTime,
                          @Param("now") LocalDateTime now);

    /**
     * 延迟任务到期抢占：清空触发时间并停用任务。
     *
     * <p>多个 Scheduler 同时扫描到同一延迟任务时，只有 version CAS 成功者会继续创建执行实例。</p>
     */
    int casFireDelay(@Param("id") Long id,
                     @Param("expectedVersion") Integer expectedVersion,
                     @Param("now") LocalDateTime now);

    /**
     * 取消尚未执行的延迟任务。
     *
     * <p>只有 ENABLED 且 next_trigger_time 非空的 DELAY 任务能取消。与 Scheduler 的到期抢占
     * 共用 version CAS，因此“取消”和“开始触发”只会有一个成功。</p>
     */
    int casCancelDelay(@Param("id") Long id,
                       @Param("expectedVersion") Integer expectedVersion);

    /**
     * 乐观锁更新任务状态。nextTriggerTime 允许为 null（停用时清空）。
     */
    int casUpdateStatus(@Param("id") Long id,
                        @Param("expectedVersion") Integer expectedVersion,
                        @Param("jobStatus") String jobStatus,
                        @Param("nextTriggerTime") LocalDateTime nextTriggerTime);

    /**
     * 乐观锁更新任务配置。nextTriggerTime 由调用方根据状态计算，允许为 null。
     */
    int updateConfig(@Param("job") JobInfoDO job,
                     @Param("expectedVersion") Integer expectedVersion,
                     @Param("nextTriggerTime") LocalDateTime nextTriggerTime);

    /**
     * 逻辑删除，同时停用任务并清空下一次触发时间。
     */
    int logicalDelete(@Param("id") Long id, @Param("expectedVersion") Integer expectedVersion);
}
