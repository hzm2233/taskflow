package com.taskflow.admin.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * TaskFlow 对外集成接口配置。
 */
@Data
@ConfigurationProperties(prefix = "taskflow.integration")
public class TaskFlowInternalProperties {

    /**
     * 内部集成令牌。
     *
     * <p>为空时所有新增内部接口默认拒绝（fail closed）。生产环境通过
     * TASKFLOW_INTERNAL_TOKEN 环境变量注入。</p>
     */
    private String internalToken = "";
}
