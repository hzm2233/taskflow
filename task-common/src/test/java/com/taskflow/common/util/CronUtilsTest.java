package com.taskflow.common.util;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.time.ZoneId;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * {@link CronUtils} 单元测试：覆盖秒级触发、跨日触发、无未来触发点与非法表达式。
 */
class CronUtilsTest {

    /** 测试固定使用上海时区，验证时区显式传入的行为。 */
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    /**
     * 秒级表达式：每 10 秒触发一次；10:00:05 之后的下一个触发点是 10:00:10。
     */
    @Test
    void computesNextSecondLevelTrigger() {
        LocalDateTime base = LocalDateTime.of(2026, 1, 1, 10, 0, 5);

        LocalDateTime next = CronUtils.next("*/10 * * * * *", base, ZONE);

        // 基准 05 秒之后的下一个 10 秒整数倍是 10 秒
        assertEquals(LocalDateTime.of(2026, 1, 1, 10, 0, 10), next);
    }

    /**
     * 每日零点表达式：23:30 之后的下一次触发应跨到次日 00:00。
     */
    @Test
    void computesNextDailyTriggerInGivenZone() {
        LocalDateTime base = LocalDateTime.of(2026, 1, 1, 23, 30, 0);

        LocalDateTime next = CronUtils.next("0 0 0 * * *", base, ZONE);

        // 跨日：2026-01-02 00:00:00
        assertEquals(LocalDateTime.of(2026, 1, 2, 0, 0, 0), next);
    }

    /**
     * 2 月 30 日永远不存在，表达式没有未来触发点，应返回 null。
     */
    @Test
    void returnsNullWhenNoFutureTriggerExists() {
        LocalDateTime next = CronUtils.next("0 0 0 30 2 *", LocalDateTime.of(2026, 1, 1, 0, 0), ZONE);

        assertNull(next);
    }

    /**
     * 非法表达式应抛出 IllegalArgumentException。
     */
    @Test
    void rejectsInvalidExpression() {
        assertThrows(IllegalArgumentException.class,
                () -> CronUtils.next("not-a-cron", LocalDateTime.of(2026, 1, 1, 0, 0), ZONE));
    }

    /**
     * requireNext 在无未来触发点时应抛异常，而不是返回 null。
     */
    @Test
    void requireNextRejectsExpressionWithoutFutureTrigger() {
        assertThrows(IllegalArgumentException.class,
                () -> CronUtils.requireNext("0 0 0 30 2 *", LocalDateTime.of(2026, 1, 1, 0, 0), ZONE));
    }
}
