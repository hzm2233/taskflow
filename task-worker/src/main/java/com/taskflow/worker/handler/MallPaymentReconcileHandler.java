package com.taskflow.worker.handler;

import com.fasterxml.jackson.databind.JsonNode;
import com.taskflow.api.spi.JobContext;
import com.taskflow.api.spi.JobHandler;
import com.taskflow.api.spi.TaskHandler;
import com.taskflow.worker.client.MallInternalApiClient;
import lombok.RequiredArgsConstructor;

import java.util.HashMap;
import java.util.Map;

/**
 * 定时支付核对 Handler。
 */
@TaskHandler("mallPaymentReconcile")
@RequiredArgsConstructor
public class MallPaymentReconcileHandler implements JobHandler {

    private final MallInternalApiClient mallClient;

    @Override
    public void execute(JobContext context) {
        // 1. limit 控制单次主动查单数量，避免一次 Cron 执行过久。
        int limit = optionalInt(context.getParams().get("limit"), 100);
        Map<String, Object> body = new HashMap<>();
        body.put("limit", limit);

        context.getLogger().info("调用 Mall 支付核对, limit=" + limit
                + ", executionId=" + context.getExecutionId());
        JsonNode data = mallClient.post("/api/internal/payment/reconcile", body);

        // 2. 结果写入 TaskFlow 执行日志，便于从任务日志直接看到补偿数量。
        context.getLogger().info("Mall 支付核对完成, checked=" + data.path("checked").asInt()
                + ", paid=" + data.path("paid").asInt()
                + ", unconfirmed=" + data.path("unconfirmed").asInt()
                + ", failed=" + data.path("failed").asInt());
    }

    private int optionalInt(Object value, int defaultValue) {
        if (value instanceof Number number) {
            return number.intValue();
        }
        if (value instanceof String text && !text.isBlank()) {
            try {
                return Integer.parseInt(text.trim());
            } catch (NumberFormatException ignored) {
                return defaultValue;
            }
        }
        return defaultValue;
    }
}
