package com.taskflow.worker.execution;

import com.taskflow.dao.entity.JobExecutionDO;
import com.taskflow.dao.mapper.JobExecutionMapper;
import com.taskflow.dao.mapper.JobLogMapper;
import com.taskflow.dao.support.JobLogFactory;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 执行权抢占：数据库状态 CAS 是唯一幂等依据，Redis 不参与。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ExecutionClaimService {

    /** 执行记录 Mapper：按 executionId 点查与 CAS 抢占。 */
    private final JobExecutionMapper jobExecutionMapper;
    /** 日志 Mapper：写抢占状态变更的审计日志。 */
    private final JobLogMapper jobLogMapper;

    /**
     * 按 executionId 点查（唯一索引）。
     *
     * @param executionId 执行记录唯一标识
     * @return 执行记录；不存在时返回 null
     */
    public JobExecutionDO findByExecutionId(String executionId) {
        return jobExecutionMapper.selectByExecutionId(executionId);
    }

    /**
     * 抢占执行权：状态白名单 + attempt 条件更新。
     *
     * <p>抢占更新与“状态日志”在同一事务内，保证拿到执行权后一定能看到对应审计记录。</p>
     *
     * @param execution 抢占前的执行快照
     * @param workerId  当前 Worker 标识
     * @return true=抢占成功；false=其他 Worker 已抢占或状态不满足
     */
    @Transactional(rollbackFor = Exception.class)
    public boolean claim(JobExecutionDO execution, String workerId) {
        // attempt 作为 CAS 条件，null 视为首次执行 0。
        int attempt = execution.getRetryCount() == null ? 0 : execution.getRetryCount();
        // 记录抢占前的状态，用于审计日志（WAITING 或 DISPATCHED）。
        String fromStatus = execution.getExecuteStatus();

        // 数据库条件更新是唯一的互斥点：两个 Worker 同时执行时只有一个 affected=1。
        int rows = jobExecutionMapper.claimExecution(
                execution.getExecutionId(), workerId, attempt);
        // 未命中说明状态已变化或已被其他 Worker 抢占，放弃执行。
        if (rows == 0) {
            return false;
        }

        // 与抢占同事务写状态日志；日志失败会回滚抢占，消息随后重投。
        jobLogMapper.insert(JobLogFactory.state(
                execution.getExecutionId(),
                execution.getJobId(),
                workerId,
                attempt,
                fromStatus + " -> RUNNING by " + workerId + " (attempt=" + attempt + ")"));
        log.info("execution claimed, executionId={}, workerId={}, attempt={}",
                execution.getExecutionId(), workerId, attempt);
        return true;
    }
}
