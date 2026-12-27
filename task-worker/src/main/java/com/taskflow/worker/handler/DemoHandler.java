package com.taskflow.worker.handler;

import com.taskflow.api.spi.JobContext;
import com.taskflow.api.spi.JobHandler;
import com.taskflow.api.spi.TaskHandler;

/**
 * 兼容旧文档/旧任务的演示 Handler：注册名为 {@code demoHandler}。
 *
 * <p>早期阶段文档中的示例任务使用 {@code demoHandler}，后续实现改名为
 * {@code demoSuccessHandler}。这里保留一个别名，避免已经按旧文档创建的任务
 * 因 “handler not found” 直接失败。</p>
 *
 * <p>新任务建议直接使用 {@link DemoSuccessHandler} / {@link DemoFailHandler}。</p>
 */
@TaskHandler("demoHandler")
public class DemoHandler implements JobHandler {

    /** 复用成功示例的实现，保证别名与正式名称行为一致。 */
    private final DemoSuccessHandler delegate;

    /**
     * 构造器注入唯一的成功示例 Handler。
     *
     * @param delegate 被委托的成功示例
     */
    public DemoHandler(DemoSuccessHandler delegate) {
        this.delegate = delegate;
    }

    /**
     * 与 {@code demoSuccessHandler} 完全一致：记录日志，支持 sleepMs 模拟耗时。
     *
     * @param context 执行上下文
     * @throws Exception 线程被中断时向上抛出，配合执行引擎超时取消
     */
    @Override
    public void execute(JobContext context) throws Exception {
        // 直接委托，避免别名与正式 Handler 的行为出现分叉。
        delegate.execute(context);
    }
}
