package com.taskflow.worker.handler;

import com.taskflow.api.spi.JobContext;
import com.taskflow.api.spi.JobHandler;
import com.taskflow.api.spi.TaskHandler;

/**
 * 演示成功任务。参数支持 sleepMs，用于验证执行超时。
 *
 * <p>handler 名称 demoSuccessHandler，用于联调成功链路与超时链路。</p>
 */
@TaskHandler("demoSuccessHandler")
public class DemoSuccessHandler implements JobHandler {

    /**
     * 模拟一次成功执行；参数 sleepMs 大于 0 时睡眠指定毫秒。
     *
     * @param context 执行上下文
     * @throws Exception 线程被中断时向上抛出，配合执行引擎的超时取消
     */
    @Override
    public void execute(JobContext context) throws Exception {
        // 通过 JobLogger 写业务日志，最终落到 job_log。
        context.getLogger().info("demo success handler start, executionId="
                + context.getExecutionId() + ", attempt=" + context.getRetryCount());

        // 读取可选参数 sleepMs，用于模拟耗时任务。
        Object sleepValue = context.getParams().get("sleepMs");
        if (sleepValue instanceof Number number && number.longValue() > 0) {
            try {
                Thread.sleep(number.longValue());
            } catch (InterruptedException e) {
                // 恢复中断标记，遵守线程池超时 cancel(true) 的中断约定。
                Thread.currentThread().interrupt();
                throw e;
            }
        }

        context.getLogger().info("demo success handler finish, executionId="
                + context.getExecutionId());
    }
}
