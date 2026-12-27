package com.taskflow.worker.handler.loadtest;

import com.taskflow.api.spi.JobContext;
import com.taskflow.api.spi.NonRetryableJobException;

/**
 * 压测 Handler 共用的参数解析工具。
 */
final class LoadtestSupport {

    /** 工具类禁止实例化。 */
    private LoadtestSupport() {
    }

    /**
     * 读取受限范围内的 long 参数。
     *
     * @param context     执行上下文
     * @param key         参数名
     * @param defaultValue 未传时默认值
     * @param min         最小值
     * @param max         最大值
     * @return 校验后的参数值
     */
    static long boundedLong(JobContext context, String key, long defaultValue, long min, long max) {
        Object raw = context.getParams().get(key);
        long value;
        if (raw == null) {
            value = defaultValue;
        } else if (raw instanceof Number number) {
            value = number.longValue();
        } else {
            try {
                value = Long.parseLong(String.valueOf(raw).trim());
            } catch (NumberFormatException e) {
                // 参数不合法无法通过重试修复，直接标记不可重试。
                throw new NonRetryableJobException(key + " 必须是整数", e);
            }
        }
        if (value < min || value > max) {
            throw new NonRetryableJobException(
                    key + " 必须在 " + min + " 到 " + max + " 之间");
        }
        return value;
    }
}
