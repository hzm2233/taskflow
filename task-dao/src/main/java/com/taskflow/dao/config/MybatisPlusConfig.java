package com.taskflow.dao.config;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.OptimisticLockerInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 持久层公共配置。三个应用通过 scanBasePackages=com.taskflow 自动装配。
 */
@Configuration
@MapperScan("com.taskflow.dao.mapper")
public class MybatisPlusConfig {

    /**
     * MyBatis-Plus 插件：
     * 1. OptimisticLocker：Admin 修改 job_info 时使用 @Version；
     * 2. Pagination：执行/任务分页查询。
     *
     * <p>调度/重试/Outbox 的 CAS 使用自定义 XML SQL，显式带状态条件，
     * 不依赖这里的乐观锁插件。</p>
     */
    @Bean
    public MybatisPlusInterceptor mybatisPlusInterceptor() {
        MybatisPlusInterceptor interceptor = new MybatisPlusInterceptor();
        // 乐观锁插件：只对带 @Version 的实体更新生效，用于 Admin 修改 job_info 时防止并发覆盖
        interceptor.addInnerInterceptor(new OptimisticLockerInnerInterceptor());
        // 分页插件：显式指定 MySQL 方言，任务/执行列表分页查询由它改写为 LIMIT
        interceptor.addInnerInterceptor(new PaginationInnerInterceptor(DbType.MYSQL));
        return interceptor;
    }
}
