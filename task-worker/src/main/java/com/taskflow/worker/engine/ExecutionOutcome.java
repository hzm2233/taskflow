package com.taskflow.worker.engine;

/**
 * Handler 执行结果。
 *
 * @param type  结果类型
 * @param error 失败时的异常；成功/超时为 null
 */
public record ExecutionOutcome(Type type, Throwable error) {

    /**
     * 执行结果类型。
     */
    public enum Type {
        /** 执行成功。 */
        SUCCESS,
        /** 执行抛出异常。 */
        FAILURE,
        /** 超过执行超时时间。 */
        TIMEOUT
    }

    /**
     * 构造成功结果。
     *
     * @return 成功结果，error 为 null
     */
    public static ExecutionOutcome success() {
        return new ExecutionOutcome(Type.SUCCESS, null);
    }

    /**
     * 构造失败结果。
     *
     * @param error 导致失败的异常
     * @return 失败结果，携带异常供调用方分类是否可重试
     */
    public static ExecutionOutcome failure(Throwable error) {
        return new ExecutionOutcome(Type.FAILURE, error);
    }

    /**
     * 构造超时结果。
     *
     * @return 超时结果，error 为 null
     */
    public static ExecutionOutcome timeout() {
        return new ExecutionOutcome(Type.TIMEOUT, null);
    }
}
