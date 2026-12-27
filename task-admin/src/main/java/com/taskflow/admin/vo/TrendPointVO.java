package com.taskflow.admin.vo;

import lombok.Builder;
import lombok.Data;

/**
 * 每日执行趋势点。
 */
@Data
@Builder
public class TrendPointVO {

    /** 日期，格式 yyyy-MM-dd（ISO_LOCAL_DATE）。 */
    private String date;

    /** 当日执行成功数。 */
    private long success;

    /** 当日执行失败数。 */
    private long failed;

    /** 当日执行超时数。 */
    private long timeout;
}
