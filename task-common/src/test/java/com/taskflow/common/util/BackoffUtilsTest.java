package com.taskflow.common.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link BackoffUtils} 单元测试：覆盖指数增长、上限截断、抖动范围与非法参数。
 */
class BackoffUtilsTest {

    /**
     * 第 1 次重试应使用基准间隔：30 * 2^0 = 30 秒，抖动后落在 [24, 36]。
     */
    @Test
    void firstRetryUsesBaseIntervalWithJitter() {
        long delay = BackoffUtils.computeDelaySeconds(1, 30, 600);
        // 30 秒上下浮动 20%，即 24～36 秒
        assertTrue(delay >= 24 && delay <= 36, "delay=" + delay);
    }

    /**
     * 重试次数较大时应被最大间隔截断：30 * 2^9 远超 600，结果以 600 为基准，
     * 抖动后落在 [480, 720]。
     */
    @Test
    void capsAtMaxIntervalWithJitter() {
        long delay = BackoffUtils.computeDelaySeconds(10, 30, 600);
        // 600 秒上下浮动 20%，即 480～720 秒
        assertTrue(delay >= 480 && delay <= 720, "delay=" + delay);
    }

    /**
     * attemptNo 小于 1 时应按第 1 次处理，结果与 firstRetry 一致。
     */
    @Test
    void nonPositiveAttemptIsTreatedAsFirst() {
        long delay = BackoffUtils.computeDelaySeconds(0, 30, 600);
        // 期望退化为第 1 次重试的 [24, 36] 区间
        assertTrue(delay >= 24 && delay <= 36, "delay=" + delay);
    }

    /**
     * 基准间隔为非正数时应拒绝计算并抛出 IllegalArgumentException。
     */
    @Test
    void rejectsInvalidBaseInterval() {
        assertThrows(IllegalArgumentException.class,
                () -> BackoffUtils.computeDelaySeconds(1, 0, 600));
    }
}
