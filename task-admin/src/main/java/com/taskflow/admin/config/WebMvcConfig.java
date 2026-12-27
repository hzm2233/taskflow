package com.taskflow.admin.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 开发阶段允许本机前端直连；生产由 Nginx 同源代理。
 */
@Configuration
public class WebMvcConfig implements WebMvcConfigurer {

    /**
     * 只对 /api/** 开启跨域，避免把整个应用暴露给任意来源。
     */
    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/api/**") // 仅 API 路径
                .allowedOriginPatterns("http://localhost:*", "http://127.0.0.1:*") // 开发机前端来源
                .allowedMethods("GET", "POST", "PUT", "DELETE", "PATCH", "OPTIONS") // 允许的请求方法
                .allowedHeaders("*") // 允许携带任意请求头
                .allowCredentials(true) // 允许携带 Cookie 等凭据
                .maxAge(3600); // 预检结果缓存 1 小时，减少 OPTIONS 请求
    }
}
