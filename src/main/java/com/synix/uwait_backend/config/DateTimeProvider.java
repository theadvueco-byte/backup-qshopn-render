package com.synix.uwait_backend.config;

import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;

/**
 * Centralizes application clock access using the configured {@link ZoneId} (default Asia/Kolkata).
 */
@Component
public class DateTimeProvider {

    private final ZoneId zoneId;

    public DateTimeProvider(ZoneId appZoneId) {
        this.zoneId = appZoneId != null ? appZoneId : ZoneId.of("Asia/Kolkata");
    }

    public LocalDateTime now() {
        return LocalDateTime.now(zoneId);
    }

    public LocalDate today() {
        return LocalDate.now(zoneId);
    }

    public ZoneId zoneId() {
        return zoneId;
    }
}

