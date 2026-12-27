package com.taskflow.admin.config;

import org.redisson.Redisson;
import org.redisson.api.RedissonClient;
import org.redisson.config.Config;
import org.redisson.config.SingleServerConfig;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;

/**
 * 管理端使用 Redisson 读取 Worker 心跳 Key；不引入 Spring Data Redis，避免版本耦合。
 */
@Configuration
public class RedissonConfig {

    /**
     * 创建单机模式 RedissonClient，只用于读取心跳 Key。
     */
    @Bean(destroyMethod = "shutdown") // 容器关闭时释放 Redisson 线程与连接
    public RedissonClient redissonClient(
            @Value("${spring.data.redis.host:localhost}") String host,
            @Value("${spring.data.redis.port:6379}") int port,
            @Value("${spring.data.redis.password:}") String password,
            @Value("${spring.data.redis.database:0}") int database) {

        Config config = new Config();
        // 单机模式：拼接 redis://host:port，并选择配置的 database
        SingleServerConfig serverConfig = config.useSingleServer()
                .setAddress("redis://" + host + ":" + port)
                .setDatabase(database);
        // 只有配置了密码才设置，空密码的 Redis 不发送 AUTH
        if (StringUtils.hasText(password)) {
            serverConfig.setPassword(password);
        }
        // 创建客户端；连接失败会在首次操作或启动时暴露
        return Redisson.create(config);
    }
}
