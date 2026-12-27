package com.taskflow.common.util;

import java.util.UUID;

/**
 * ID 生成工具。
 *
 * <p>基于 JDK 的随机 UUID（版本 4）生成全局唯一标识，不依赖数据库自增，
 * 适合分布式环境下创建 executionId、eventId、traceId 等。</p>
 */
public final class UuidUtils {

    /** 私有构造：工具类禁止实例化。 */
    private UuidUtils() {
    }

    /**
     * 生成 36 位 UUID 字符串，用于 executionId / eventId / traceId。
     *
     * <p>格式为 8-4-4-4-12 共 36 个字符（含 4 个连字符），由安全随机数生成，
     * 碰撞概率可忽略；不保证按时间有序。</p>
     *
     * @return 36 位 UUID 字符串
     */
    public static String newUuid() {
        return UUID.randomUUID().toString();
    }
}
