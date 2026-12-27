package com.taskflow.admin.support;

import com.taskflow.api.message.JobDispatchMessage;
import com.taskflow.common.util.JsonUtils;
import com.taskflow.dao.entity.JobExecutionDO;
import com.taskflow.dao.entity.JobOutboxDO;
import com.taskflow.dao.mapper.JobExecutionMapper;
import com.taskflow.dao.mapper.JobLogMapper;
import com.taskflow.dao.mapper.JobOutboxMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.time.ZoneId;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;

/**
 * 手动触发消息装配测试。
 */
@ExtendWith(MockitoExtension.class)
class ManualExecutionLauncherTest {

    @Mock
    private JobExecutionMapper jobExecutionMapper;
    @Mock
    private JobOutboxMapper jobOutboxMapper;
    @Mock
    private JobLogMapper jobLogMapper;

    @Test
    void manualMessageShouldKeepLoadtestGroup() {
        ManualExecutionLauncher launcher = new ManualExecutionLauncher(
                jobExecutionMapper, jobOutboxMapper, jobLogMapper, ZoneId.of("Asia/Shanghai"));
        LocalDateTime now = LocalDateTime.of(2026, 12, 22, 21, 0);
        JobExecutionDO execution = new JobExecutionDO();
        execution.setExecutionId("manual-loadtest");
        execution.setJobId(10L);
        execution.setJobGroup("LOADTEST");
        execution.setJobName("manual-loadtest");
        execution.setHandlerName("loadSuccessHandler");
        execution.setJobParams("{}");
        execution.setRetryCount(0);
        execution.setMaxRetry(0);
        execution.setTimeoutSeconds(10);
        execution.setScheduledTime(now);

        launcher.launch(execution, "MANUAL");

        ArgumentCaptor<JobOutboxDO> captor = ArgumentCaptor.forClass(JobOutboxDO.class);
        verify(jobOutboxMapper).insert(captor.capture());
        JobDispatchMessage message = JsonUtils.fromJson(
                captor.getValue().getPayload(), JobDispatchMessage.class);
        // 任务组必须进入消息体，Scheduler 才能选择 LOADTEST 路由键。
        assertThat(message.getJobGroup()).isEqualTo("LOADTEST");
    }
}
