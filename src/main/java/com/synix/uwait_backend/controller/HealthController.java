package com.synix.uwait_backend.controller;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.sql.DataSource;
import java.sql.Connection;
import java.util.HashMap;
import java.util.Map;

@RestController
public class HealthController {

    @Autowired
    private DataSource dataSource;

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