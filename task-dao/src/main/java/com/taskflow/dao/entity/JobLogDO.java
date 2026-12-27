package com.taskflow.dao.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * job_log 执行日志表。
 *
 * <p>log_type=STATE 保存状态流转审计；log_type=EXECUTION 保存 Handler 业务日志。</p>
 */
@Data
@TableName("job_log")
public class JobLogDO {

    /** 自增主键。 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属执行 ID。 */
    private String executionId;

    /** 所属任务 ID，便于按任务查询日志。 */
    private Long jobId;

    /** 产生日志的 Worker；调度器写入的日志为 NULL。 */
    private String workerId;

    /** 写日志时的 attempt 序号。 */
    private Integer attemptNo;

    /** EXECUTION / STATE。 */
    private String logType;

    /** DEBUG / INFO / WARN / ERROR。 */
    private String logLevel;

    /** 日志内容。 */
    private String logContent;

    /** 创建时间，数据库默认值维护。 */
    private LocalDateTime createTime;
}
