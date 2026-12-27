package com.taskflow.worker.handler;

import com.fasterxml.jackson.databind.JsonNode;
import com.taskflow.api.spi.JobContext;
import com.taskflow.api.spi.JobHandler;
import com.taskflow.api.spi.NonRetryableJobException;
import com.taskflow.api.spi.TaskHandler;
import com.taskflow.worker.client.MallInternalApiClient;
import lombok.RequiredArgsConstructor;

import java.util.Map;

/**
 * 单笔订单超时关单 Handler。
 *
 * <p>参数 {@code orderId} 必填。Mall 接口会再次检查订单状态；
 * 已支付或已取消时返回成功但不执行任何写操作，因此重复消息是安全的。</p>
 */
@TaskHandler("mallOrderTimeout")
@RequiredArgsConstructor
public class MallOrderTimeoutHandler implements JobHandler {

    private final MallInternalApiClient mallClient;

    @Override
    public void execute(JobContext context) {
        // 1. orderId 来自 Mall 写入延迟任务时的 jobParams。
        long orderId = requiredLong(context, "orderId");
        context.getLogger().info("调用 Mall 单笔超时关单, orderId=" + orderId
                + ", executionId=" + context.getExecutionId()
                + ", attempt=" + context.getRetryCount());

        // 2. 关闭动作由 Mall 的条件 UPDATE 完成；这里只负责可靠调用。
        JsonNode data = mallClient.post(
                "/api/internal/order/" + orderId + "/cancel-timeout",
                Map.of());

        // 3. closed=false 表示订单已支付/已取消/尚未到期，是正常幂等结果，不触发重试。
        boolean closed = data.path("closed").asBoolean(false);
        context.getLogger().info("Mall 超时关单调用完成, orderId=" + orderId
                + ", closed=" + closed);
    }

    private long requiredLong(JobContext context, String key) {
        Object value = context.getParams().get(key);
        if (value instanceof Number number) {
            return number.longValue();
        }
        if (value instanceof String text && !text.isBlank()) {
            try {
                return Long.parseLong(text.trim());
            } catch (NumberFormatException ignored) {
                // 统一在下一行抛出不可重试异常，避免两处错误提示不一致。
            }
        }
        throw new NonRetryableJobException("jobParams." + key + " 必须是有效数字");
    }
}
