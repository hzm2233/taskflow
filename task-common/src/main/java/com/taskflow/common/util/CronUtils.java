package com.taskflow.common.util;

import org.springframework.scheduling.support.CronExpression;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Objects;

/**
 * Spring 6 段 Cron 工具。
 *
 * <p>6 段格式依次为：秒 分 时 日 月 周，区别于传统 Quartz 的 7 段格式。
 * 所有时间计算必须显式传入 ZoneId，禁止依赖 JVM 默认时区。</p>
 */
public final class CronUtils {

    /** 私有构造：工具类禁止实例化。 */
    private CronUtils() {
    }

    /**
     * 解析 Cron 表达式。
     *
     * @param expression 6 段 Cron 表达式
     * @return 解析后的 {@link CronExpression}
     * @throws IllegalArgumentException 表达式为空或语法非法时抛出
     */
    public static CronExpression parse(String expression) {
        // 空串或纯空白直接拒绝，避免解析器抛出信息不直观的异常
        if (!StringUtils.hasText(expression)) {
            throw new IllegalArgumentException("Cron 表达式不能为空");
        }
        // 去除首尾空白后再交给 Spring 解析器
        return CronExpression.parse(expression.trim());
    }

    /**
     * 计算下一次触发时间。返回值位于 {@code zoneId} 时区，并与入参使用同一种本地时间表示。
     *
     * @param expression Cron 表达式
     * @param after      基准时间，计算严格晚于该时间的下一次触发点
     * @param zoneId     计算所用时区
     * @return 下一次触发时间；表达式没有未来触发点时返回 null
     * @throws IllegalArgumentException 表达式非法
     */
    public static LocalDateTime next(String expression, LocalDateTime after, ZoneId zoneId) {
        // 基准时间与时区均为必需参数，缺失时立即失败
        Objects.requireNonNull(after, "after 不能为空");
        Objects.requireNonNull(zoneId, "zoneId 不能为空");
        // 把本地时间按指定时区解释为带时区时间，避免使用 JVM 默认时区
        ZonedDateTime base = after.atZone(zoneId);
        // Spring 的 next() 严格取基准时间之后的下一个触发点；无未来触发点时返回 null
        ZonedDateTime next = parse(expression).next(base);
        // 去掉时区信息，保持与入参一致的 LocalDateTime 表示
        return next == null ? null : next.toLocalDateTime();
    }

    /**
     * 与 {@link #next(String, LocalDateTime, ZoneId)} 相同，但没有未来触发点时抛异常。
     *
     * @param expression Cron 表达式
     * @param after      基准时间
     * @param zoneId     计算所用时区
     * @return 下一次触发时间，保证非 null
     * @throws IllegalArgumentException 表达式非法，或不存在未来触发点
     */
    public static LocalDateTime requireNext(String expression, LocalDateTime after, ZoneId zoneId) {
        LocalDateTime next = next(expression, after, zoneId);
        // 需要“必定有下次触发”的调用场景：null 视为配置错误
        if (next == null) {
            throw new IllegalArgumentException("Cron 表达式没有下一次触发时间");
        }
        return next;
    }
}
