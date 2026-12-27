package com.taskflow.admin.support;

import com.taskflow.admin.dto.request.JobCreateRequest;
import com.taskflow.admin.dto.request.JobUpdateRequest;
import com.taskflow.admin.vo.JobVO;
import com.taskflow.common.constant.TaskFlowConstants;
import com.taskflow.common.enums.JobStatus;
import com.taskflow.common.enums.JobType;
import com.taskflow.common.enums.ScheduleMode;
import com.taskflow.common.exception.BizException;
import com.taskflow.common.exception.ErrorCode;
import com.taskflow.common.util.JsonUtils;
import com.taskflow.dao.entity.JobInfoDO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.util.StringUtils;

import java.util.Collections;
import java.util.Map;

/**
 * 任务 DTO/Entity/VO 转换。集中处理默认值与 JSON 参数序列化，避免 Service 中重复。
 */
@Slf4j
public final class JobConverter {

    /** 工具类不允许实例化。 */
    private JobConverter() {
    }

    /**
     * 创建请求 -> Entity：补齐默认值、序列化参数、初始化 version/deleted。
     */
    public static void applyCreate(JobCreateRequest request, JobInfoDO job) {
        job.setJobName(trim(request.getJobName())); // 去首尾空格
        // 未传任务组时走默认队列；LOADTEST 任务由独立 Worker 消费。
        job.setJobGroup(request.getJobGroup() == null
                ? TaskFlowConstants.DEFAULT_JOB_GROUP : request.getJobGroup().trim());
        job.setHandlerName(trim(request.getHandlerName())); // Handler 名去空格
        // jobType 未传时默认 BEAN
        job.setJobType(request.getJobType() == null ? JobType.BEAN.name() : request.getJobType().name());
        // 管理端现有创建接口只创建 Cron 任务；一次性任务走独立的内部延迟任务接口。
        job.setScheduleMode(ScheduleMode.CRON.name());
        // Cron 管理任务不参与外部系统幂等，保持 NULL。
        job.setIdempotencyKey(null);
        job.setCronExpression(trim(request.getCronExpression())); // Cron 去空格
        job.setJobParams(normalizeParams(request.getJobParams())); // Map -> JSON，空参数为 "{}"
        // jobStatus 未传时默认 DISABLED，避免创建即触发
        job.setJobStatus(request.getJobStatus() == null ? JobStatus.DISABLED.name() : request.getJobStatus().name());
        // 超时/重试配置未传时回退全局默认值
        job.setTimeoutSeconds(valueOrDefault(request.getTimeoutSeconds(), TaskFlowConstants.DEFAULT_TIMEOUT_SECONDS));
        job.setMaxRetry(valueOrDefault(request.getMaxRetry(), TaskFlowConstants.DEFAULT_MAX_RETRY));
        job.setRetryIntervalSeconds(valueOrDefault(request.getRetryIntervalSeconds(),
                TaskFlowConstants.DEFAULT_RETRY_INTERVAL_SECONDS));
        job.setMaxRetryIntervalSeconds(valueOrDefault(request.getMaxRetryIntervalSeconds(),
                TaskFlowConstants.DEFAULT_MAX_RETRY_INTERVAL_SECONDS));
        job.setDescription(normalizeDescription(request.getDescription())); // 空描述存 null
        job.setVersion(0); // 新记录乐观锁版本从 0 开始
        job.setDeleted(0); // 逻辑删除标记：0 正常
    }

    /**
     * 更新请求 -> Entity：只覆盖可编辑字段，状态与 nextTriggerTime 由 Service 处理。
     */
    public static void applyUpdate(JobUpdateRequest request, JobInfoDO job) {
        job.setJobName(trim(request.getJobName()));
        job.setHandlerName(trim(request.getHandlerName()));
        job.setCronExpression(trim(request.getCronExpression()));
        job.setJobParams(normalizeParams(request.getJobParams())); // 参数整体覆盖
        job.setTimeoutSeconds(request.getTimeoutSeconds());
        job.setMaxRetry(request.getMaxRetry());
        job.setRetryIntervalSeconds(request.getRetryIntervalSeconds());
        job.setMaxRetryIntervalSeconds(request.getMaxRetryIntervalSeconds());
        job.setDescription(normalizeDescription(request.getDescription()));
    }

    /**
     * Entity -> VO：jobParams 从 JSON 字符串解析为 Map。
     */
    public static JobVO toVO(JobInfoDO job) {
        return JobVO.builder()
                .id(job.getId())
                .jobName(job.getJobName())
                .jobGroup(job.getJobGroup())
                .handlerName(job.getHandlerName())
                .jobType(job.getJobType())
                .scheduleMode(job.getScheduleMode())
                .cronExpression(job.getCronExpression())
                .jobParams(parseParams(job.getJobParams(), job.getId())) // JSON -> Map，解析失败为空 Map
                .jobStatus(job.getJobStatus())
                .timeoutSeconds(job.getTimeoutSeconds())
                .maxRetry(job.getMaxRetry())
                .retryIntervalSeconds(job.getRetryIntervalSeconds())
                .maxRetryIntervalSeconds(job.getMaxRetryIntervalSeconds())
                .nextTriggerTime(job.getNextTriggerTime())
                .description(job.getDescription())
                .version(job.getVersion())
                .createTime(job.getCreateTime())
                .updateTime(job.getUpdateTime())
                .build();
    }

    /**
     * Map 参数 -> JSON 字符串；空参数统一存 "{}"。
     */
    private static String normalizeParams(Map<String, Object> params) {
        if (params == null || params.isEmpty()) {
            return "{}";
        }
        String json = JsonUtils.toJson(params);
        // 长度超限直接拒绝，避免超大 JSON 写库
        if (json.length() > TaskFlowConstants.MAX_JOB_PARAMS_LENGTH) {
            throw new BizException(ErrorCode.BAD_REQUEST,
                    "任务参数超过最大长度 " + TaskFlowConstants.MAX_JOB_PARAMS_LENGTH + " 字符");
        }
        return json;
    }

    /**
     * JSON 字符串 -> Map；空值或非法 JSON 时返回空 Map，保证查询接口可用。
     */
    private static Map<String, Object> parseParams(String json, Long jobId) {
        if (!StringUtils.hasText(json)) {
            return Collections.emptyMap();
        }
        try {
            return JsonUtils.toMap(json);
        } catch (RuntimeException e) {
            // 历史脏数据不应导致任务详情接口整体失败
            log.warn("任务参数字段不是合法 JSON, jobId={}", jobId, e);
            return Collections.emptyMap();
        }
    }

    /**
     * null 时回退默认值。
     */
    private static Integer valueOrDefault(Integer value, int defaultValue) {
        return value == null ? defaultValue : value;
    }

    /**
     * 描述去空格；空白描述统一存 null。
     */
    private static String normalizeDescription(String description) {
        if (!StringUtils.hasText(description)) {
            return null;
        }
        return description.trim();
    }

    /**
     * 字符串去首尾空格，null 保持 null。
     */
    private static String trim(String value) {
        return value == null ? null : value.trim();
    }
}
