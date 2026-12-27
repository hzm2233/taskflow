package com.taskflow.worker.config;

import org.redisson.Redisson;
import org.redisson.api.RedissonClient;
import org.redisson.config.Config;
import org.redisson.config.SingleServerConfig;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;

/**
 * Worker 使用 Redisson 维护心跳 Key，不参与执行幂等。
 *
 * <p>执行幂等完全依赖数据库状态 CAS，Redis 只用于节点存活展示。</p>
 */
@Configuration
public class RedissonConfig {

    /**
     * 创建单机模式 Redisson 客户端。
     *
     * @param host     Redis 主机，默认 localhost
     * @param port     Redis 端口，默认 6379
     * @param password Redis 密码，空串表示无密码
     * @param database Redis 逻辑库编号，默认 0
     * @return Redisson 客户端，容器关闭时调用 shutdown
     */
    @Bean(destroyMethod = "shutdown")
    public RedissonClient redissonClient(
            @Value("${spring.data.redis.host:localhost}") String host,
            @Value("${spring.data.redis.port:6379}") int port,
            @Value("${spring.data.redis.password:}") String password,
            @Value("${spring.data.redis.database:0}") int database) {

        Config config = new Config();
        // 单机部署模式：地址格式 redis://host:port，并指定逻辑库。
        SingleServerConfig serverConfig = config.useSingleServer()
                .setAddress("redis://" + host + ":" + port)
                .setDatabase(database);
        // 仅在配置了非空密码时才设置，避免向无密码实例发送 AUTH。
        if (StringUtils.hasText(password)) {
            serverConfig.setPassword(password);
        }
        // 创建客户端并建立连接。
        return Redisson.create(config);
    }
}
