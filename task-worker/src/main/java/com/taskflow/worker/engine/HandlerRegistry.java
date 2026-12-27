package com.taskflow.worker.engine;

import com.taskflow.api.spi.JobHandler;
import com.taskflow.api.spi.TaskHandler;
import lombok.extern.slf4j.Slf4j;
import org.springframework.aop.support.AopUtils;
import org.springframework.context.ApplicationContext;
import org.springframework.core.annotation.AnnotationUtils;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * 启动时扫描所有 JobHandler Bean 与 @TaskHandler 名称。
 *
 * <p>名称重复或实现类缺少注解时直接启动失败，避免运行时才发现配置错误。</p>
 */
@Slf4j
@Component
public class HandlerRegistry {

    /** 不可变的 “handler 名称 -> 实现” 映射，容器启动后不再变化。 */
    private final Map<String, JobHandler> handlers;

    /**
     * 扫描容器内所有 JobHandler Bean，构建“handler 名称 -> 实现”的不可变映射。
     * 名称重复或缺少 @TaskHandler 时直接启动失败（fail-fast）。
     */
    public HandlerRegistry(ApplicationContext applicationContext) {
        // 一次性取出容器内全部 JobHandler 实现。
        Map<String, JobHandler> beans = applicationContext.getBeansOfType(JobHandler.class);
        Map<String, JobHandler> registered = new HashMap<>();

        for (Map.Entry<String, JobHandler> entry : beans.entrySet()) {
            JobHandler handler = entry.getValue();
            // Handler 可能被 AOP 代理，必须取目标类上的注解。
            TaskHandler annotation = AnnotationUtils.findAnnotation(
                    AopUtils.getTargetClass(handler), TaskHandler.class);
            // 缺少 @TaskHandler 就无法确定路由名称，直接启动失败。
            if (annotation == null) {
                throw new IllegalStateException(
                        "JobHandler bean without @TaskHandler: " + entry.getKey());
            }
            String name = annotation.value();
            // 名称为空同样无法路由，直接启动失败。
            if (!StringUtils.hasText(name)) {
                throw new IllegalStateException(
                        "@TaskHandler name must not be blank: " + handler.getClass().getName());
            }
            // 同一名称注册两次会导致消息路由不确定，启动阶段直接拒绝。
            JobHandler previous = registered.putIfAbsent(name, handler);
            if (previous != null) {
                throw new IllegalStateException("duplicate @TaskHandler name '" + name + "': "
                        + previous.getClass().getName() + " and " + handler.getClass().getName());
            }
        }

        // 一个 Handler 都没有时仅告警：消息仍会消费，但会以不可重试失败落库。
        if (registered.isEmpty()) {
            log.warn("no JobHandler registered, job messages will fail as NON_RETRYABLE");
        }
        // 包装为不可变 Map，防止运行期被意外修改。
        this.handlers = Collections.unmodifiableMap(registered);
        log.info("registered {} job handler(s): {}", registered.size(), registered.keySet());
    }

    /**
     * 按 job_info.handler_name 查找 Handler。
     *
     * @param name 注解中声明的 handler 名称
     * @return 找到的实现；不存在时返回空 Optional
     */
    public Optional<JobHandler> find(String name) {
        return Optional.ofNullable(handlers.get(name));
    }
}
