package com.taskflow.dao.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * job_info 任务定义表。
 *
 * <p>一行代表一个任务配置；调度器只扫描 ENABLED、未删除且 next_trigger_time 已到期的任务。
 * Cron 与延迟任务共用同一张定义表和后续执行链路。</p>
 */
@Data
@TableName("job_info")
public class JobInfoDO {

    /** 数据库自增主键。 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 任务名称，仅用于展示与检索，不要求数据库唯一。 */
    private String jobName;

    /** 任务分组，当前固定 DEFAULT，为后续按组路由预留。 */
    private String jobGroup;

    /** Worker 端 {@code @TaskHandler} 的名称，必须与执行器注册名一致。 */
    private String handlerName;

    /** 任务类型：BEAN / HTTP；当前只实现 BEAN。 */
    private String jobType;

    /**
     * 调度模式：CRON / DELAY。
     *
     * <p>历史任务迁移后统一为 CRON；延迟任务为 DELAY。</p>
     */
    private String scheduleMode;

    /**
     * 外部系统幂等键。
     *
     * <p>Mall 等调用方在网络重试时复用同一个键，TaskFlow 返回已创建的任务，
     * 避免“请求成功但响应丢失”造成重复延迟任务。Cron 任务该字段可为空。</p>
     */
    private String idempotencyKey;

    /** Spring 6 段 Cron（秒 分 时 日 月 周）；延迟任务该字段为 NULL。 */
    private String cronExpression;

    /** 任务参数 JSON 字符串，Worker 会解析为 Map 传给 Handler。 */
    private String jobParams;

    /** ENABLED / DISABLED；只有 ENABLED 会被 Cron 扫描。 */
    private String jobStatus;

    /** 单次执行超时（秒），创建执行时快照到 job_execution。 */
    private Integer timeoutSeconds;

    /** 最大重试次数（不含首次执行），创建执行时快照。 */
    private Integer maxRetry;

    /** 首次重试间隔 T0（秒）。 */
    private Integer retryIntervalSeconds;

    /** 重试间隔上限 Tmax（秒）。 */
    private Integer maxRetryIntervalSeconds;

    /** 下一次触发时间；Cron 周期点或延迟任务的一次性执行时间。 */
    private LocalDateTime nextTriggerTime;

    /** 任务描述。 */
    private String description;

    /** 乐观锁版本号：Admin 修改与 Scheduler 抢占共用，防止互相覆盖。 */
    @Version
    private Integer version;

    /** 逻辑删除标记：0 正常 / 1 删除，MyBatis-Plus 查询会自动追加 deleted=0。 */
    @TableLogic
    private Integer deleted;

    /** 创建时间，数据库默认值维护。 */
    private LocalDateTime createTime;

    /** 更新时间，数据库 ON UPDATE 维护。 */
    private LocalDateTime updateTime;
}
