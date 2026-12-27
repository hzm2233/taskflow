package com.taskflow.scheduler.trigger;

import com.taskflow.common.enums.ScheduleMode;
import com.taskflow.common.enums.TriggerType;
import com.taskflow.common.metrics.TaskFlowMetrics;
import com.taskflow.dao.entity.JobExecutionDO;
import com.taskflow.dao.entity.JobInfoDO;
import com.taskflow.dao.entity.JobLogDO;
import com.taskflow.dao.entity.JobOutboxDO;
import com.taskflow.dao.mapper.JobExecutionMapper;
import com.taskflow.dao.mapper.JobInfoMapper;
import com.taskflow.dao.mapper.JobLogMapper;
import com.taskflow.dao.mapper.JobOutboxMapper;
import com.taskflow.scheduler.config.SchedulerProperties;
import com.taskflow.scheduler.support.DispatchMessageFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 验证延迟任务与 Cron 共用执行实例、Outbox 和日志链路。
 */
@ExtendWith(MockitoExtension.class)
class JobTriggerServiceTest {

    @Mock
    private JobInfoMapper jobInfoMapper;
    @Mock
    private JobExecutionMapper jobExecutionMapper;
    @Mock
    private JobOutboxMapper jobOutboxMapper;
    @Mock
    private JobLogMapper jobLogMapper;
    @Mock
    private DispatchMessageFactory dispatchMessageFactory;
    @Mock
    private TaskFlowMetrics metrics;

    @InjectMocks
    private JobTriggerService service;

    /**
     * 延迟任务到期后应走 casFireDelay，并生成 trigger_type=DELAY 的执行与 Outbox。
     */
    @Test
    void delayJobShouldReuseExecutionAndOutboxChain() {
        LocalDateTime scheduledTime = LocalDateTime.now().minusSeconds(1);
        JobInfoDO job = new JobInfoDO();
        job.setId(10L);
        job.setVersion(3);
        job.setJobName("订单超时");
        job.setHandlerName("mallOrderTimeout");
        job.setJobType("BEAN");
        job.setScheduleMode(ScheduleMode.DELAY.name());
        job.setNextTriggerTime(scheduledTime);

        SchedulerProperties properties = new SchedulerProperties();
        properties.setDispatchTimeoutSeconds(300);
        when(dispatchMessageFactory.build(any(JobExecutionDO.class), any(), any()))
                .thenReturn(new JobOutboxDO());
        service = new JobTriggerService(
                jobInfoMapper,
                jobExecutionMapper,
                jobOutboxMapper,
                jobLogMapper,
                properties,
                dispatchMessageFactory,
                ZoneId.of("Asia/Shanghai"),
                metrics);
        when(jobInfoMapper.casFireDelay(
                eq(10L), eq(3), any(LocalDateTime.class))).thenReturn(1);

        service.trigger(job, LocalDateTime.now());

        ArgumentCaptor<JobExecutionDO> executionCaptor =
                ArgumentCaptor.forClass(JobExecutionDO.class);
        verify(jobExecutionMapper).insert(executionCaptor.capture());
        assertThat(executionCaptor.getValue().getTriggerType())
                .isEqualTo(TriggerType.DELAY.name());
        verify(jobOutboxMapper).insert(any(JobOutboxDO.class));
        verify(jobLogMapper).insert(any(JobLogDO.class));
        verify(jobInfoMapper, never()).casAdvanceTrigger(
                any(), any(), any(), any());
        verify(jobInfoMapper, never()).selectDbNow();
    }
}
