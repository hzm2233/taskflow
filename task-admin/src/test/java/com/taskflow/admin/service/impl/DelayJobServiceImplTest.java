package com.taskflow.admin.service.impl;

import com.taskflow.admin.dto.request.DelayJobCreateRequest;
import com.taskflow.admin.vo.DelayJobCancelVO;
import com.taskflow.admin.vo.DelayJobVO;
import com.taskflow.common.enums.JobStatus;
import com.taskflow.common.enums.ScheduleMode;
import com.taskflow.dao.entity.JobInfoDO;
import com.taskflow.dao.mapper.JobExecutionMapper;
import com.taskflow.dao.mapper.JobInfoMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 延迟任务注册与取消测试。
 */
@ExtendWith(MockitoExtension.class)
class DelayJobServiceImplTest {

    @Mock
    private JobInfoMapper jobInfoMapper;

    @Mock
    private JobExecutionMapper jobExecutionMapper;

    @InjectMocks
    private DelayJobServiceImpl service;

    /**
     * 同一幂等键重复请求必须返回原任务，不能新增第二行 job_info。
     */
    @Test
    void createShouldReturnExistingJobForSameIdempotencyKey() {
        LocalDateTime executeAt = LocalDateTime.now().plusMinutes(30);
        when(jobInfoMapper.selectDbNow()).thenReturn(LocalDateTime.now());
        when(jobInfoMapper.selectByIdempotencyKey("order:1"))
                .thenReturn(existingJob(executeAt));

        DelayJobVO result = service.create(request(executeAt));

        assertThat(result.getJobId()).isEqualTo(99L);
        assertThat(result.isIdempotentReplay()).isTrue();
        verify(jobInfoMapper, never()).insert(any(JobInfoDO.class));
    }

    /**
     * 已产生执行实例的延迟任务不能返回 cancelled=true。
     */
    @Test
    void cancelShouldReportAlreadyExecutedWhenExecutionExists() {
        JobInfoDO fired = existingJob(LocalDateTime.now().minusMinutes(1));
        fired.setJobStatus(JobStatus.DISABLED.name());
        fired.setNextTriggerTime(null);
        when(jobInfoMapper.selectById(99L)).thenReturn(fired);
        when(jobExecutionMapper.selectCount(any())).thenReturn(1L);

        DelayJobCancelVO result = service.cancel(99L);

        assertThat(result.isCancelled()).isFalse();
        assertThat(result.isAlreadyExecuted()).isTrue();
    }

    /**
     * TaskFlow 恢复后补偿已过期事件时，应创建为立即到期任务，而不是永久失败。
     */
    @Test
    void createShouldClampPastExecuteTimeToDatabaseNow() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 12, 23, 0);
        when(jobInfoMapper.selectDbNow()).thenReturn(now);
        when(jobInfoMapper.selectByIdempotencyKey(anyString())).thenReturn(null);

        DelayJobVO result = service.create(request(now.minusMinutes(30)));

        assertThat(result.getExecuteAt()).isEqualTo(now);
        verify(jobInfoMapper).insert(any(JobInfoDO.class));
    }

    private DelayJobCreateRequest request(LocalDateTime executeAt) {
        DelayJobCreateRequest request = new DelayJobCreateRequest();
        request.setIdempotencyKey("order:1");
        request.setJobName("订单超时");
        request.setHandlerName("mallOrderTimeout");
        request.setExecuteAt(executeAt);
        request.setJobParams(Map.of("orderId", 1));
        return request;
    }

    private JobInfoDO existingJob(LocalDateTime executeAt) {
        JobInfoDO job = new JobInfoDO();
        job.setId(99L);
        job.setJobName("订单超时");
        job.setHandlerName("mallOrderTimeout");
        job.setJobType("BEAN");
        job.setScheduleMode(ScheduleMode.DELAY.name());
        job.setIdempotencyKey("order:1");
        job.setJobGroup("DEFAULT");
        job.setJobStatus(JobStatus.ENABLED.name());
        job.setNextTriggerTime(executeAt);
        return job;
    }
}
