package com.taskflow.api.spi;

import org.springframework.stereotype.Component;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 标记一个 JobHandler 实现，value 为数据库中 job_info.handler_name 的值。
 *
 * <p>被该注解标记的类同时是 Spring Bean；HandlerRegistry 启动时会校验名称唯一性。</p>
 */
// 只允许标注在类上
@Target(ElementType.TYPE)
// 运行期保留，HandlerRegistry 通过反射读取名称
@Retention(RetentionPolicy.RUNTIME)
// 生成 JavaDoc 时包含该注解
@Documented
// 被标注的 Handler 同时注册为 Spring Bean，便于扫描与注入
@Component
public @interface TaskHandler {

    /**
     * Handler 名称，必须与 job_info.handler_name 的值一致且全局唯一。
     *
     * @return handler 名称
     */
    String value();
}
