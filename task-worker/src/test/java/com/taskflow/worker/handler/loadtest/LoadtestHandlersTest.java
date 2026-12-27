package com.taskflow.worker.handler.loadtest;

import com.taskflow.api.spi.JobContext;
import com.taskflow.api.spi.JobLogger;
import com.taskflow.api.spi.NonRetryableJobException;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 专用压测 Handler 行为测试。
 */
class LoadtestHandlersTest {

    @Test
    void flakyHandlerShouldFailUntilConfiguredAttempt() {
        LoadFlakyHandler handler = new LoadFlakyHandler();
        JobContext first = context(0, Map.of("failAttempts", 1));
        JobContext second = context(1, Map.of("failAttempts", 1));

        assertThatThrownBy(() -> handler.execute(first))
                .isInstanceOf(IllegalStateException.class);
        handler.execute(second);
    }

    @Test
    void nonRetryableHandlerShouldUseDedicatedExceptionType() {
        LoadNonRetryableHandler handler = new LoadNonRetryableHandler();
        assertThatThrownBy(() -> handler.execute(context(0, Map.of())))
                .isInstanceOf(NonRetryableJobException.class);
    }

    @Test
    void sleepHandlerShouldValidateParameterRange() {
        LoadSleepHandler handler = new LoadSleepHandler();
        assertThatThrownBy(() -> handler.execute(context(0, Map.of("sleepMs", -1))))
                .isInstanceOf(NonRetryableJobException.class);
    }

    private JobContext context(int attempt, Map<String, Object> params) {
        JobContext context = mock(JobContext.class);
        JobLogger logger = mock(JobLogger.class);
        when(context.getParams()).thenReturn(params);
        when(context.getRetryCount()).thenReturn(attempt);
        when(context.getLogger()).thenReturn(logger);
        when(context.getExecutionId()).thenReturn("loadtest-execution");
        return context;
    }
}
