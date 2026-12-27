package com.taskflow.common.util;

import java.util.concurrent.ThreadLocalRandom;

/**
 * 指数退避：delay(n) = min(Tmax, T0 * 2^(n-1))，并附加 ±20% 抖动。
 *
 * <p>抖动用于打散大量同时失败任务的重试时间，避免在同一时刻集中重试造成“惊群”。
 * 计算结果以秒为单位，且保证最小为 1 秒。</p>
 */
public final class BackoffUtils {

    /** 抖动比例：在基准值上下各浮动 20%，即最终系数落在 [0.8, 1.2) 区间。 */
    private static final double JITTER_RATIO = 0.2D;

    /** 私有构造：工具类禁止实例化。 */
    private BackoffUtils() {
    }

    /**
     * 计算第 n 次重试前应等待的秒数。
     *
     * @param attemptNo    第几次重试，从 1 开始；小于 1 时按第 1 次处理
     * @param baseSeconds  初始间隔 T0，必须为正
     * @param maxSeconds   最大间隔 Tmax，必须为正
     * @return 带抖动的退避秒数，至少为 1
     * @throws IllegalArgumentException baseSeconds 或 maxSeconds 非正时抛出
     */
    public static long computeDelaySeconds(int attemptNo, long baseSeconds, long maxSeconds) {
        // 基准值与上限必须为正，否则指数退避无意义
        if (baseSeconds <= 0 || maxSeconds <= 0) {
            throw new IllegalArgumentException("backoff base/max must be positive");
        }
        // 重试次数小于 1 时按第 1 次处理，避免出现 2 的负数次幂
        int effectiveAttempt = Math.max(attemptNo, 1);
        // 指数部分：2^(n-1)，即 1、2、4、8……
        double exponential = Math.pow(2D, effectiveAttempt - 1);
        // 指数增长后用 Tmax 截断，防止无限增长甚至溢出
        double raw = Math.min((double) maxSeconds, baseSeconds * exponential);
        // 抖动系数 = 0.8 + [0,1) * 0.4，落在 [0.8, 1.2) 区间
        double jitter = 1D - JITTER_RATIO + ThreadLocalRandom.current().nextDouble() * JITTER_RATIO * 2;
        // 四舍五入取整，并保证至少 1 秒，避免 0 延迟造成紧密重试
        return Math.max(1L, Math.round(raw * jitter));
    }
}
