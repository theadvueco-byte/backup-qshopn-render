package com.synix.uwait_backend.controller;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import software.amazon.awssdk.services.s3.S3Client;

import javax.sql.DataSource;
import java.sql.Connection;
import java.util.HashMap;
import java.util.Map;

@RestController
public class HealthController {

    @Autowired
    private DataSource dataSource;

    @Autowired(required = false)
    private S3Client s3Client;

    @Value("${cloudflare.r2.bucket:}")
    private String r2Bucket;

    // 🔥 Health Endpoint
    @GetMapping("/health")
    public Map<String, Object> checkHealth() {
        Map<String, Object> health = new HashMap<>();

        try (Connection conn = dataSource.getConnection()) {
            health.put("database", "UP");
        } catch (Exception e) {
            health.put("database", "DOWN");
        }

        health.put("backend", "UP");

        return health;
    }

    /** Verifies authenticated Cloudflare R2 bucket connectivity (HeadBucket). */
    @GetMapping("/health/r2")
    public Map<String, Object> checkR2Health() {
        Map<String, Object> result = new HashMap<>();
        result.put("bucket", r2Bucket);
        if (s3Client == null || r2Bucket == null || r2Bucket.isBlank()) {
            result.put("r2", "NOT_CONFIGURED");
            return result;
        }
        long start = System.currentTimeMillis();
        try {
            s3Client.headBucket(b -> b.bucket(r2Bucket));
            result.put("r2", "UP");
            result.put("latencyMs", System.currentTimeMillis() - start);
        } catch (Exception e) {
            result.put("r2", "DOWN");
            result.put("latencyMs", System.currentTimeMillis() - start);
            result.put("error", e.getMessage());
        }
        return result;
    }

    // Light keep-alive endpoint for uptime monitors: answers without touching the
    // database, so pinging it often does not keep the (free-tier) database awake.
    @GetMapping("/ping")
    public Map<String, String> ping() {
        return Map.of("status", "UP");
    }

    // 🔥 Home Endpoint
    @GetMapping("/")
    public String home() {
        return "Uwait Backend is running 🚀";
    }
}