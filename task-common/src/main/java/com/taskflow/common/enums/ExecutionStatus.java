package com.taskflow.common.enums;

/**
 * 任务执行状态。
 *
 * <p>WAITING_RETRY 为自动重试等待；TIMEOUT 仅在重试预算耗尽时是终态。</p>
 */
public enum ExecutionStatus {

    /** 已创建、等待 Worker 认领的初始状态。 */
    WAITING,
    /** 已投递/已分配，但尚未开始执行；仍可被认领。 */
    DISPATCHED,
    /** Worker 正在执行中。 */
    RUNNING,
    /** 本次执行失败但仍有重试预算，等待退避结束后再次调度；属于非终态。 */
    WAITING_RETRY,
    /** 执行成功，终态。 */
    SUCCESS,
    /** 执行失败且不再重试，终态。 */
    FAILED,
    /** 执行超时；isTerminal 将其视为终态，是否重试由调度逻辑结合重试预算另行判断。 */
    TIMEOUT;

    /**
     * 是否为终态。
     *
     * <p>终态表示不会再发生状态流转，可释放占用的执行槽位。</p>
     *
     * @return 成功、失败、超时返回 true，其余返回 false
     */
    public boolean isTerminal() {
        // 成功 / 失败 / 超时三种状态不再流转
        return this == SUCCESS || this == FAILED || this == TIMEOUT;
    }

    /**
     * 是否可被 Worker 认领。
     *
     * @return 等待中或已投递未执行时返回 true
     */
    public boolean isClaimable() {
        // WAITING 是新任务，DISPATCHED 是已投递但还没被执行的兜底状态
        return this == WAITING || this == DISPATCHED;
    }
}
