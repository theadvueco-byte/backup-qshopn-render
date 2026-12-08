package com.synix.uwait_backend.service;

import com.synix.uwait_backend.model.ApiLog;
import com.synix.uwait_backend.repository.ApiLogRepository;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Persists structured API request/error logs to the api_logs table asynchronously
 * so database logging never blocks or fails HTTP responses.
 */
@Service
@RequiredArgsConstructor
public class ApiLogService {

    private static final Logger log = LoggerFactory.getLogger(ApiLogService.class);

    private final ApiLogRepository apiLogRepository;
    private final ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "api-db-logger");
        t.setDaemon(true);
        return t;
    });

    public void logAsync(
            String correlationId,
            String userEmail,
            String httpMethod,
            String requestUri,
            int statusCode,
            long durationMs,
            String logLevel,
            String errorMessage,
            String clientIp
    ) {
        if (requestUri != null && (requestUri.startsWith("/actuator") || requestUri.startsWith("/swagger-ui"))) {
            return;
        }

        ApiLog entry = ApiLog.builder()
                .correlationId(correlationId)
                .userEmail(truncate(userEmail, 150))
                .httpMethod(truncate(httpMethod, 10))
                .requestUri(truncate(requestUri, 500))
                .statusCode(statusCode)
                .durationMs(durationMs)
                .logLevel(logLevel)
                .errorMessage(errorMessage)
                .clientIp(truncate(clientIp, 64))
                .createdAt(LocalDateTime.now())
                .build();

        executor.submit(() -> {
            try {
                apiLogRepository.save(entry);
            } catch (Exception ex) {
                // Never fail or recurse on DB logging error
                log.warn("Failed to persist ApiLog [corrId={}]: {}", correlationId, ex.getMessage());
            }
        });
    }

    private String truncate(String value, int maxLen) {
        if (value == null) return null;
        return value.length() <= maxLen ? value : value.substring(0, maxLen);
    }

    @PreDestroy
    public void shutdown() {
        executor.shutdown();
    }
}

