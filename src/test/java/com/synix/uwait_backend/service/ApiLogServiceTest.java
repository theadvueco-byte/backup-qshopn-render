package com.synix.uwait_backend.service;

import com.synix.uwait_backend.model.ApiLog;
import com.synix.uwait_backend.repository.ApiLogRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ApiLogServiceTest {

    @Mock
    private ApiLogRepository apiLogRepository;

    private ApiLogService service;

    @AfterEach
    void tearDown() {
        if (service != null) service.shutdown();
    }

    @Test
    void skipsActuatorEndpoints() throws InterruptedException {
        service = new ApiLogService(apiLogRepository);
        service.logAsync("corr-1", "anon", "GET", "/actuator/health", 200, 5L, "INFO", null, "127.0.0.1");
        Thread.sleep(50);
        verifyNoInteractions(apiLogRepository);
    }

    @Test
    void persistsApiLogWithTruncatedFields() throws InterruptedException {
        service = new ApiLogService(apiLogRepository);
        String longUri = "/api/public/" + "a".repeat(600);

        service.logAsync("corr-2", "owner@qshopn.com", "GET", longUri, 200, 12L, "INFO", null, "127.0.0.1");
        Thread.sleep(100);

        ArgumentCaptor<ApiLog> captor = ArgumentCaptor.forClass(ApiLog.class);
        verify(apiLogRepository, times(1)).save(captor.capture());

        ApiLog saved = captor.getValue();
        assertEquals("corr-2", saved.getCorrelationId());
        assertEquals("owner@qshopn.com", saved.getUserEmail());
        assertEquals(500, saved.getRequestUri().length());
        assertEquals(200, saved.getStatusCode());
        assertEquals("INFO", saved.getLogLevel());
    }
}

