package com.wms.config;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

@Data
@Validated
@ConfigurationProperties(prefix = "wms.redis")
public class WmsRedisProperties {

    @NotBlank
    private String address = "redis://127.0.0.1:6379";

    private String password;

    @Min(0)
    private int database = 0;

    @NotNull
    private Duration connectTimeout = Duration.ofSeconds(2);

    @NotNull
    private Duration commandTimeout = Duration.ofSeconds(3);

    @Min(1)
    private int connectionMinimumIdleSize = 2;

    @Min(1)
    private int connectionPoolSize = 16;

    @NotNull
    private Duration lockWaitTime = Duration.ofSeconds(2);

    @NotNull
    private Duration lockWatchdogTimeout = Duration.ofSeconds(30);
}
