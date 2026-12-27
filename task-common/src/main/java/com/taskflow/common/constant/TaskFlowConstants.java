package com.taskflow.common.constant;

/**
 * 全局常量。
 *
 * <p>集中存放跨模块共享的默认值、长度上限与上下文键名，避免魔法值散落各处。
 * 本类为纯常量容器，不允许实例化。</p>
 */
public final class TaskFlowConstants {

    /** 系统默认时区；Cron 计算与时间展示统一使用该时区，不依赖 JVM 默认时区。 */
    public static final String DEFAULT_ZONE_ID = "Asia/Shanghai";

    /** 日志/链路上下文中的追踪 ID 键名。 */
    public static final String TRACE_ID = "traceId";
    /** 日志/链路上下文中的执行记录 ID 键名。 */
    public static final String EXECUTION_ID = "executionId";
    /** 日志/链路上下文中的任务 ID 键名。 */
    public static final String JOB_ID = "jobId";
    /** 日志/链路上下文中的 Worker 节点 ID 键名。 */
    public static final String WORKER_ID = "workerId";

    /** 任务未指定分组时使用的默认分组名。 */
    public static final String DEFAULT_JOB_GROUP = "DEFAULT";
    /** 压测任务专用分组；与普通业务任务使用不同队列和 Worker。 */
    public static final String LOADTEST_JOB_GROUP = "LOADTEST";
    /** 统一 INFO 日志级别字面量，避免各处手写字符串不一致。 */
    public static final String LOG_LEVEL_INFO = "INFO";
    /** Redis 中 Worker 心跳键前缀，完整键为前缀 + workerId。 */
    public static final String WORKER_HEARTBEAT_KEY_PREFIX = "worker:heartbeat:";

    /** 任务默认超时时间：60 秒。 */
    public static final int DEFAULT_TIMEOUT_SECONDS = 60;
    /** 任务默认最大重试次数：3 次。 */
    public static final int DEFAULT_MAX_RETRY = 3;
    /** 默认初始重试间隔：30 秒，作为指数退避的 T0。 */
    public static final int DEFAULT_RETRY_INTERVAL_SECONDS = 30;
    /** 默认最大重试间隔：600 秒（10 分钟），作为指数退避的 Tmax。 */
    public static final int DEFAULT_MAX_RETRY_INTERVAL_SECONDS = 600;

    /** 错误信息的最大长度：4096 字符。 */
    public static final int MAX_ERROR_MESSAGE_LENGTH = 4096;
    /** Outbox 消息错误信息最大长度：1024 字符。 */
    public static final int MAX_OUTBOX_ERROR_LENGTH = 1024;
    /** 任务参数 JSON 最大长度：32 KB。 */
    public static final int MAX_JOB_PARAMS_LENGTH = 32 * 1024;
    /** 分页默认页码：第 1 页。 */
    public static final int DEFAULT_PAGE = 1;
    /** 分页默认每页条数：10。 */
    public static final int DEFAULT_PAGE_SIZE = 10;
    /** 分页每页条数上限：200，防止一次拉取过多数据。 */
    public static final int MAX_PAGE_SIZE = 200;

    /** 私有构造：常量类禁止实例化。 */
    private TaskFlowConstants() {
    }
}
