package com.synix.uwait_backend.controller;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class HealthControllerTest {

    @Mock
    private DataSource dataSource;

    @Mock
    private Connection connection;

    @InjectMocks
    private HealthController controller;

    @Test
    void checkHealthReturnsUpWhenDatabaseConnects() throws Exception {
        when(dataSource.getConnection()).thenReturn(connection);

        Map<String, Object> result = controller.checkHealth();

        assertEquals("UP", result.get("database"));
        assertEquals("UP", result.get("backend"));
    }

    @Test
    void checkHealthDegradesGracefullyWhenDatabaseDown() throws Exception {
        when(dataSource.getConnection()).thenThrow(new SQLException("Connection refused"));

        Map<String, Object> result = controller.checkHealth();

        assertEquals("DOWN", result.get("database"));
        assertEquals("UP", result.get("backend"));
    }

    @Test
    void homeReturnsRunningMessage() {
        assertTrue(controller.home().contains("Uwait Backend is running"));
    }
}

