package com.taskflow.admin.support;

import com.taskflow.admin.config.TaskFlowInternalProperties;
import com.taskflow.common.exception.BizException;
import com.taskflow.common.exception.ErrorCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Objects;

/**
 * 新增内部接口的统一令牌校验器。
 *
 * <p>使用常量时间比较，避免普通字符串比较带来的时序侧信道。令牌未配置时直接拒绝，
 * 防止部署漏配环境变量导致内部接口裸奔。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class InternalTokenVerifier {

    private final TaskFlowInternalProperties properties;

    /**
     * 校验 X-Internal-Token。
     *
     * @param suppliedToken 调用方请求头中的令牌
     * @throws BizException 令牌未配置或不匹配时抛出 403 业务异常
     */
    public void verify(String suppliedToken) {
        String expected = Objects.toString(properties.getInternalToken(), "").trim();
        if (expected.isEmpty()) {
            log.warn("内部接口请求被拒绝：TASKFLOW_INTERNAL_TOKEN 尚未配置");
            throw new BizException(ErrorCode.FORBIDDEN, "内部接口未配置令牌，已拒绝调用");
        }
        boolean matched = suppliedToken != null && MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8),
                suppliedToken.getBytes(StandardCharsets.UTF_8));
        if (!matched) {
            log.warn("内部接口令牌校验失败");
            throw new BizException(ErrorCode.FORBIDDEN, "内部接口令牌不正确");
        }
    }
}
