package com.synix.uwait_backend.config;

import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.ZoneId;
import java.util.TimeZone;

/**
 * Configures the application default timezone from {@code app.timezone} (env {@code APP_TIMEZONE})
 * and exposes a reusable {@link ZoneId} bean for services.
 */
@Configuration
public class TimeZoneConfig {

    @Value("${app.timezone:Asia/Kolkata}")
    private String appTimezone;

    @PostConstruct
    public void init() {
        TimeZone.setDefault(TimeZone.getTimeZone(ZoneId.of(appTimezone)));
    }

    @Bean
    public ZoneId appZoneId() {
        return ZoneId.of(appTimezone);
    }
}

