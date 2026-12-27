package com.taskflow.dao.query;

import lombok.Data;

/**
 * 任务列表查询条件。
 */
@Data
public class JobPageQuery {

    /** 页码，从 1 开始。 */
    private long page = 1L;

    /** 每页条数。 */
    private long size = 10L;

    /** 任务名称模糊搜索关键字。 */
    private String keyword;

    /** 按任务状态过滤：ENABLED / DISABLED。 */
    private String jobStatus;
}
