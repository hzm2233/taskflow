package com.taskflow.admin.schedule;

import com.taskflow.admin.config.AdminProperties;
import com.taskflow.admin.config.MallJobProperties;
import com.taskflow.common.constant.TaskFlowConstants;
import com.taskflow.common.enums.JobStatus;
import com.taskflow.common.enums.JobType;
import com.taskflow.common.enums.ScheduleMode;
import com.taskflow.common.util.CronUtils;
import com.taskflow.common.util.JsonUtils;
import com.taskflow.dao.entity.JobInfoDO;
import com.taskflow.dao.mapper.JobInfoMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Map;

/**
 * 幂等创建 Mall 所需的两类周期任务。
 *
 * <p>初始器只负责“确保任务定义存在”，不执行任务。真正的调度仍由 Scheduler 扫描 job_info 完成。
 * idempotency_key 唯一索引保证多 Admin 实例同时启动时不会重复建任务。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(
        prefix = "taskflow.integration.mall-jobs",
        name = "enabled",
        havingValue = "true",
        matchIfMissing = true)
public class MallRecurringJobInitializer implements ApplicationRunner {

    private static final String PAYMENT_RECONCILE_KEY = "system:mall:payment-reconcile:v1";
    private static final String DAILY_STATISTICS_KEY = "system:mall:daily-statistics:v1";

    private final JobInfoMapper jobInfoMapper;
    private final MallJobProperties mallJobProperties;
    private final AdminProperties adminProperties;

    /**
     * Admin 启动完成后确保两个任务存在；单个任务失败只记录错误，不阻断 Admin 启动。
     */
    @Override
    public void run(ApplicationArguments args) {
        createIfAbsent(
                PAYMENT_RECONCILE_KEY,
                "Mall 支付状态核对",
                "mallPaymentReconcile",
                mallJobProperties.getPaymentReconcileCron(),
                Map.of("limit", mallJobProperties.getPaymentReconcileLimit()),
                "每 5 分钟主动查询支付宝交易状态，补偿丢失的支付回调");
        createIfAbsent(
                DAILY_STATISTICS_KEY,
                "Mall 每日订单统计",
                "mallDailyStatistics",
                mallJobProperties.getDailyStatisticsCron(),
                Map.of("dateOffsetDays", -1),
                "每天 00:05 统计前一天的订单量、已支付订单量和金额");
    }

    private void createIfAbsent(String idempotencyKey,
                                String jobName,
                                String handlerName,
                                String cronExpression,
                                Map<String, Object> params,
                                String description) {
        try {
            // 1. 幂等键存在时什么都不做，允许运维后续手工调整任务参数。
            if (jobInfoMapper.selectByIdempotencyKey(idempotencyKey) != null) {
                return;
            }

            // 2. 与前两台服务一样使用数据库时间和显式时区计算下一次触发。
            LocalDateTime now = jobInfoMapper.selectDbNow();
            LocalDateTime next = CronUtils.requireNext(
                    cronExpression, now, ZoneId.of(adminProperties.getZoneId()));

            JobInfoDO job = new JobInfoDO();
            job.setJobName(jobName);
            job.setJobGroup(TaskFlowConstants.DEFAULT_JOB_GROUP);
            job.setHandlerName(handlerName);
            job.setJobType(JobType.BEAN.name());
            job.setScheduleMode(ScheduleMode.CRON.name());
            job.setIdempotencyKey(idempotencyKey);
            job.setCronExpression(cronExpression);
            job.setJobParams(toJson(params));
            job.setJobStatus(JobStatus.ENABLED.name());
            job.setTimeoutSeconds(mallJobProperties.getTimeoutSeconds());
            job.setMaxRetry(mallJobProperties.getMaxRetry());
            job.setRetryIntervalSeconds(mallJobProperties.getRetryIntervalSeconds());
            job.setMaxRetryIntervalSeconds(mallJobProperties.getMaxRetryIntervalSeconds());
            job.setNextTriggerTime(next);
            job.setDescription(description);
            job.setVersion(0);
            job.setDeleted(0);
            jobInfoMapper.insert(job);
            log.info("Mall recurring job created, handler={}, nextTriggerTime={}",
                    handlerName, next);
        } catch (DuplicateKeyException duplicate) {
            // 3. 多 Admin 同时启动时另一个实例已经创建成功，属于预期并发结果。
            log.info("Mall recurring job already created by another instance, key={}", idempotencyKey);
        } catch (Exception e) {
            // 初始化失败不影响管理面启动；修复配置并重启即可重试。
            log.error("failed to initialize Mall recurring job, handler={}", handlerName, e);
        }
    }

    private String toJson(Map<String, Object> params) {
        // JsonUtils 在序列化失败时抛出 IllegalStateException，外层统一捕获并记录。
        return JsonUtils.toJson(params);
    }
}
