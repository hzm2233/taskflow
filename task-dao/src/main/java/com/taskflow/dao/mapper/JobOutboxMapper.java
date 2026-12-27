package com.taskflow.dao.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.taskflow.dao.entity.JobOutboxDO;
import com.taskflow.dao.query.OutboxBacklogStats;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

/**
 * job_outbox 事务性 Outbox 消息表数据访问接口。
 *
 * <p>发布流程通过租约抢占避免多实例重复投递，状态迁移全部使用条件更新，
 * 返回值 0 表示租约已被其他实例改写。</p>
 */
@Mapper
public interface JobOutboxMapper extends BaseMapper<JobOutboxDO> {

    /**
     * 查询当前 Outbox 积压快照，供 Prometheus Gauge 定时更新。
     */
    OutboxBacklogStats selectBacklogStats();

    /**
     * 扫描可投递的 Outbox 消息：PENDING，或租约已过期的 SENDING。
     *
     * @param now   当前数据库时间
     * @param limit 单批最大条数
     * @return 按 next_retry_time、id 升序排列的候选消息
     */
    List<JobOutboxDO> selectPublishCandidates(@Param("now") LocalDateTime now,
                                              @Param("limit") int limit);

    /**
     * 抢占发布权。next_retry_time 在 SENDING 状态下作为租约到期时间。
     *
     * @return 1 表示抢占成功
     */
    int claimForPublish(@Param("id") Long id,
                        @Param("now") LocalDateTime now,
                        @Param("leaseExpiry") LocalDateTime leaseExpiry);

    /**
     * 标记消息已发布。
     *
     * <p>必须仍是 SENDING 且租约值未被改写，避免慢实例覆盖其他实例的新租约。</p>
     *
     * @return 1 表示更新成功，0 表示租约已失效
     */
    int markPublished(@Param("id") Long id,
                      @Param("now") LocalDateTime now,
                      @Param("leaseExpiry") LocalDateTime leaseExpiry);

    /**
     * 记录一次发布失败：retry_count+1，并按调用方传入的状态与下次重试时间更新。
     *
     * @param publishStatus 未达上限传 PENDING，达到上限传 FAILED
     * @param nextRetryTime 下次投递时间；FAILED 时可为 null
     * @param lastError     发布失败原因
     * @return 1 表示更新成功，0 表示租约已失效
     */
    int markPublishFailed(@Param("id") Long id,
                          @Param("publishStatus") String publishStatus,
                          @Param("nextRetryTime") LocalDateTime nextRetryTime,
                          @Param("lastError") String lastError,
                          @Param("now") LocalDateTime now,
                          @Param("leaseExpiry") LocalDateTime leaseExpiry);
}
