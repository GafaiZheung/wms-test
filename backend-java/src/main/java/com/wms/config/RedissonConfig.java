package com.wms.config;

import org.redisson.Redisson;
import org.redisson.api.RedissonClient;
import org.redisson.config.Config;
import org.redisson.config.SingleServerConfig;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;

@Configuration
@EnableConfigurationProperties(WmsRedisProperties.class)
public class RedissonConfig {

    @Bean(destroyMethod = "shutdown")
    public RedissonClient redissonClient(WmsRedisProperties properties) {
        Config config = new Config();
        // 仅在未显式指定锁租期时生效；持锁线程存活期间 Redisson 会周期性续期。
        config.setLockWatchdogTimeout(properties.getLockWatchdogTimeout().toMillis());

        SingleServerConfig singleServer = config.useSingleServer()
                .setAddress(properties.getAddress())
                .setDatabase(properties.getDatabase())
                .setConnectionMinimumIdleSize(properties.getConnectionMinimumIdleSize())
                .setConnectionPoolSize(properties.getConnectionPoolSize())
                .setConnectTimeout(Math.toIntExact(properties.getConnectTimeout().toMillis()))
                .setTimeout(Math.toIntExact(properties.getCommandTimeout().toMillis()));
        if (StringUtils.hasText(properties.getPassword())) {
            // Redisson 4.x 将认证信息提升到了顶层 Config，空密码时不设置认证。
            config.setPassword(properties.getPassword());
        }
        return Redisson.create(config);
    }
}
