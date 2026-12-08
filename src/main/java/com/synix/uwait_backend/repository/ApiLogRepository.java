package com.synix.uwait_backend.repository;

import com.synix.uwait_backend.model.ApiLog;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.List;

public interface ApiLogRepository extends JpaRepository<ApiLog, Long> {

    List<ApiLog> findByCorrelationIdOrderByCreatedAtAsc(String correlationId);

    List<ApiLog> findByCreatedAtBetweenOrderByCreatedAtDesc(LocalDateTime start, LocalDateTime end);

    List<ApiLog> findByLogLevelOrderByCreatedAtDesc(String logLevel);
}

