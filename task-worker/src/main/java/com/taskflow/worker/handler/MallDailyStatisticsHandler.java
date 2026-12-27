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
 * 每日订单统计 Handler。
 */
@TaskHandler("mallDailyStatistics")
@RequiredArgsConstructor
public class MallDailyStatisticsHandler implements JobHandler {

    private final MallInternalApiClient mallClient;

    @Override
    public void execute(JobContext context) {
        Map<String, Object> body = new HashMap<>();

        // 1. 允许直接传 date；未传时按 dateOffsetDays 相对 Mall 服务器当天计算。
        Object date = context.getParams().get("date");
        if (date instanceof String text && !text.isBlank()) {
            body.put("date", text.trim());
        } else {
            body.put("dateOffsetDays",
                    optionalInt(context.getParams().get("dateOffsetDays"), 0));
        }

        context.getLogger().info("调用 Mall 每日订单统计, params=" + body
                + ", executionId=" + context.getExecutionId());
        JsonNode data = mallClient.post("/api/internal/statistics/daily", body);
        context.getLogger().info("Mall 每日订单统计完成, date=" + data.path("statDate").asText()
                + ", orderCount=" + data.path("orderCount").asLong()
                + ", paidAmount=" + data.path("paidAmount").decimalValue());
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
