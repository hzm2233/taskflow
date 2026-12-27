package com.taskflow.common.api;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serial;
import java.io.Serializable;
import java.util.Collections;
import java.util.List;

/**
 * 分页结果。
 *
 * <p>统一封装分页查询的元信息与当前页数据，供 Controller 层直接返回给前端；
 * 实现 {@link Serializable} 以支持跨进程传输或缓存。</p>
 *
 * @param <T> 当前页记录的类型
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class PageResult<T> implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 满足查询条件的总记录数，用于计算总页数；不是当前页条数。 */
    private long total;

    /** 当前页码，从 1 开始。 */
    private long page;

    /** 每页大小。 */
    private long size;

    /** 当前页数据。 */
    private List<T> records;

    /**
     * 构造空分页结果。
     *
     * <p>查询无数据时仍保留分页元信息：总数固定为 0，页码与每页大小原样回传，
     * 记录列表使用不可变的空集合，避免调用方误修改。</p>
     *
     * @param page 当前页码，从 1 开始
     * @param size 每页大小
     * @param <T>  记录类型
     * @return 总数为 0 的空分页结果
     */
    public static <T> PageResult<T> empty(long page, long size) {
        // 总数恒为 0；页码与页大小沿用请求参数，records 使用不可变空集合占位
        return new PageResult<>(0L, page, size, Collections.emptyList());
    }
}
