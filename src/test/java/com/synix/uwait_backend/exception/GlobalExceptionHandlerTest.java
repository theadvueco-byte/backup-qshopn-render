package com.synix.uwait_backend.exception;

import com.synix.uwait_backend.config.LoggingFilter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @AfterEach
    void tearDown() {
        MDC.clear();
    }

    @Test
    void errorResponseIncludesCorrelationIdAndStructuredFields() {
        MDC.put(LoggingFilter.MDC_CORRELATION_KEY, "corr-12345");
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/public/shop1");

        ResponseEntity<?> response = handler.handleNotFound(
                new ResourceNotFoundException("Shop not found"),
                request
        );

        assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode());
        @SuppressWarnings("unchecked")
        Map<String, Object> body = (Map<String, Object>) response.getBody();
        assertNotNull(body);
        assertEquals("corr-12345", body.get("correlationId"));
        assertEquals("Not Found", body.get("error"));
        assertEquals("Shop not found", body.get("message"));
        assertEquals(404, body.get("status"));
        assertEquals("/api/public/shop1", body.get("path"));
        assertNotNull(body.get("timestamp"));
    }

    @Test
    void infrastructureExceptionDoesNotLeakSensitiveSqlOrStackDetails() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/owner/products");

        ResponseEntity<?> response = handler.handleRuntime(
                new RuntimeException("org.springframework.jdbc.CannotGetJdbcConnectionException: Connection refused to jdbc:postgresql://secret-host:5432/db"),
                request
        );

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, response.getStatusCode());
        @SuppressWarnings("unchecked")
        Map<String, Object> body = (Map<String, Object>) response.getBody();
        assertNotNull(body);
        String msg = String.valueOf(body.get("message"));
        assertFalse(msg.contains("jdbc"));
        assertFalse(msg.contains("secret-host"));
        assertFalse(msg.contains("org.springframework"));
        assertNotNull(body.get("correlationId"));
    }
}

