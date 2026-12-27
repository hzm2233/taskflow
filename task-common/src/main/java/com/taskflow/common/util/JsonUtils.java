package com.taskflow.common.util;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

import java.util.Map;

/**
 * 统一 JSON 序列化工具。时间统一按 ISO-8601 输出，不使用时间戳。
 *
 * <p>全局共享一个不可变配置的 {@link ObjectMapper}，保证各模块序列化行为一致；
 * 反序列化时忽略未知字段，便于上下游字段增减时保持兼容。</p>
 */
public final class JsonUtils {

    /** 全局共享的 ObjectMapper；线程安全，可直接复用。 */
    public static final ObjectMapper MAPPER = JsonMapper.builder()
            // 注册 Java 8 时间模块，支持 LocalDateTime 等 java.time 类型
            .addModule(new JavaTimeModule())
            // 日期时间序列化为 ISO-8601 字符串，而不是数值时间戳
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
            // 遇到未知字段不报错，提升跨版本兼容性
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build();

    /** 私有构造：工具类禁止实例化。 */
    private JsonUtils() {
    }

    /**
     * 对象 -> JSON 字符串。序列化失败通常意味着程序错误，直接抛 IllegalStateException。
     *
     * @param value 待序列化对象
     * @return JSON 字符串
     * @throws IllegalStateException 序列化失败时抛出，并保留原始异常
     */
    public static String toJson(Object value) {
        try {
            return MAPPER.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            // 序列化失败多为对象定义问题（如循环引用），按程序错误处理
            throw new IllegalStateException("JSON 序列化失败", e);
        }
    }

    /**
     * JSON 字符串 -> 指定类型。
     *
     * @param json JSON 字符串
     * @param type 目标类型
     * @param <T>  目标类型
     * @return 反序列化后的对象
     * @throws IllegalArgumentException JSON 非法或与目标类型不匹配时抛出
     */
    public static <T> T fromJson(String json, Class<T> type) {
        try {
            return MAPPER.readValue(json, type);
        } catch (JsonProcessingException e) {
            // 反序列化失败通常源于外部输入，归类为参数异常
            throw new IllegalArgumentException("JSON 反序列化失败", e);
        }
    }

    /**
     * JSON 字符串 -> 泛型类型（如 List/Map 的嵌套结构）。
     *
     * @param json JSON 字符串
     * @param type 带泛型信息的类型引用
     * @param <T>  目标类型
     * @return 反序列化后的对象
     * @throws IllegalArgumentException JSON 非法或与目标类型不匹配时抛出
     */
    public static <T> T fromJson(String json, TypeReference<T> type) {
        try {
            return MAPPER.readValue(json, type);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("JSON 反序列化失败", e);
        }
    }

    /**
     * JSON 字符串 -> Map，用于任务参数。
     *
     * @param json JSON 对象字符串
     * @return 键值对 Map
     * @throws IllegalArgumentException JSON 非法时抛出
     */
    public static Map<String, Object> toMap(String json) {
        // 匿名 TypeReference 子类会在运行时保留 Map<String, Object> 的泛型信息
        return fromJson(json, new TypeReference<Map<String, Object>>() {
        });
    }

    /**
     * 解析为 JsonNode，适合处理结构不固定的数据（如 RabbitMQ 管理 API 响应）。
     *
     * @param json JSON 字符串
     * @return JSON 树根节点
     * @throws IllegalArgumentException JSON 非法时抛出
     */
    public static JsonNode readTree(String json) {
        try {
            return MAPPER.readTree(json);
        } catch (JsonProcessingException e) {
            throw new IllegalArgumentException("JSON 解析失败", e);
        }
    }
}
