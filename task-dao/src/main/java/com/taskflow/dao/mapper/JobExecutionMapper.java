package com.taskflow.dao.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.taskflow.dao.entity.JobExecutionDO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

/**
 * job_execution 执行实例表数据访问接口。
 *
 * <p>状态流转全部通过带条件的 CAS SQL 完成，调用方必须根据返回值判断是否抢占/写回成功，
 * 不能假设更新一定生效。</p>
 */
@Mapper
public interface JobExecutionMapper extends BaseMapper<JobExecutionDO> {

    /**
     * 按全局执行 ID 查询执行记录。
     *
     * @param executionId 全局唯一执行 ID
     * @return 执行记录；不存在时返回 null
     */
    JobExecutionDO selectByExecutionId(@Param("executionId") String executionId);

    /**
     * 扫描到期的自动重试候选：WAITING_RETRY 且 next_retry_time 已到期。
     *
     * @param now   当前数据库时间
     * @param limit 单批最大条数
     * @return 按 next_retry_time、id 升序排列的候选执行
     */
    List<JobExecutionDO> selectRetryCandidates(@Param("now") LocalDateTime now,
                                               @Param("limit") int limit);

    /**
     * 重试派发抢占：WAITING_RETRY -> WAITING。
     */
    int casRetryDispatch(@Param("executionId") String executionId,
                         @Param("now") LocalDateTime now,
                         @Param("dispatchDeadline") LocalDateTime dispatchDeadline);

    /**
     * 扫描超时/失联候选：WAITING/DISPATCHED/RUNNING 且 deadline 已超过宽限期。
     *
     * @param graceSeconds 判定超时前额外等待的秒数，给正常结果落库留尾部时间
     * @param limit        单批最大条数
     * @return 按 deadline、id 升序排列的候选执行
     */
    List<JobExecutionDO> selectRecoveryCandidates(@Param("graceSeconds") int graceSeconds,
                                                  @Param("limit") int limit);

    /**
     * 恢复扫描把超时的 WAITING/DISPATCHED/RUNNING 置为 TIMEOUT。
     */
    int markTimeoutForRecovery(@Param("executionId") String executionId,
                               @Param("expectedStatus") String expectedStatus,
                               @Param("attempt") int attempt,
                               @Param("errorMessage") String errorMessage);

    /**
     * 恢复超时且仍有预算：TIMEOUT -> WAITING_RETRY。
     */
    int markRecoveryRetry(@Param("executionId") String executionId,
                          @Param("attempt") int attempt,
                          @Param("nextRetryTime") LocalDateTime nextRetryTime);

    /**
     * Outbox 发布成功后将 WAITING 推进为 DISPATCHED。
     *
     * <p>CAS 条件只接受 WAITING，避免把 Worker 已抢占的 RUNNING 覆盖回 DISPATCHED。</p>
     *
     * @return 1 表示推进成功，0 表示状态已被其他流程改变
     */
    int markDispatched(@Param("executionId") String executionId, @Param("now") LocalDateTime now);

    /**
     * Worker 抢占执行权。只有 WAITING/DISPATCHED 且 attempt 匹配时才成功。
     */
    int claimExecution(@Param("executionId") String executionId,
                       @Param("workerId") String workerId,
                       @Param("attempt") int attempt);

    /**
     * Worker 写回成功结果。
     *
     * <p>必须同时匹配 RUNNING、workerId 与 attempt，迟到结果或重复结果不会覆盖新 attempt。</p>
     *
     * @return 1 表示写回成功，0 表示执行已不是该 Worker 的当前 attempt
     */
    int markSuccess(@Param("executionId") String executionId,
                    @Param("workerId") String workerId,
                    @Param("attempt") int attempt);

    /**
     * 失败且仍有重试预算：进入 WAITING_RETRY，retry_count+1。
     */
    int markWaitingRetry(@Param("executionId") String executionId,
                         @Param("workerId") String workerId,
                         @Param("attempt") int attempt,
                         @Param("nextRetryTime") LocalDateTime nextRetryTime,
                         @Param("errorMessage") String errorMessage);

    /**
     * 写回终态失败：重试预算耗尽或抛出不可重试异常。
     *
     * @param errorMessage 失败原因，写入 error_message 供管理面展示
     * @return 1 表示写回成功，0 表示执行已不是该 Worker 的当前 attempt
     */
    int markFailed(@Param("executionId") String executionId,
                   @Param("workerId") String workerId,
                   @Param("attempt") int attempt,
                   @Param("errorMessage") String errorMessage);

    /**
     * Worker 本地超时：先把执行如实记为 TIMEOUT，再由后续 CAS 决定是否转入重试。
     *
     * @param errorMessage 超时原因
     * @return 1 表示写回成功，0 表示执行已不是该 Worker 的当前 attempt
     */
    int markTimeout(@Param("executionId") String executionId,
                    @Param("workerId") String workerId,
                    @Param("attempt") int attempt,
                    @Param("errorMessage") String errorMessage);

    /**
     * Worker 本地超时且仍有重试预算：TIMEOUT -> WAITING_RETRY。
     */
    int markTimeoutRetry(@Param("executionId") String executionId,
                         @Param("attempt") int attempt,
                         @Param("nextRetryTime") LocalDateTime nextRetryTime);
}
