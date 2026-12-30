package com.synix.uwait_backend.config;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import static org.junit.jupiter.api.Assertions.*;

/** A browser on another address (the shop page) must be allowed to send the order token after the OTP check. */
class CorsOrderTokenTest {

    @Test
    void thePreflightForTheOrderTokenHeaderIsAccepted() {
        SecurityConfig config = new SecurityConfig();
        ReflectionTestUtils.setField(config, "corsAllowedOrigins", "http://localhost:5173,https://*.qshopn.com");
        UrlBasedCorsConfigurationSource source = (UrlBasedCorsConfigurationSource) config.corsConfigurationSource();

        MockHttpServletRequest preflight = new MockHttpServletRequest("OPTIONS", "/api/public/ABC123/42/cancel-request");
        CorsConfiguration cors = source.getCorsConfiguration(preflight);
        assertNotNull(cors);

        assertEquals("http://localhost:5173", cors.checkOrigin("http://localhost:5173"));
        assertEquals("https://abc123.qshopn.com", cors.checkOrigin("https://abc123.qshopn.com"));
        assertNull(cors.checkOrigin("https://evil.example.com"));
        assertNotNull(cors.checkHeaders(java.util.List.of("x-order-token", "content-type")));
        assertNotNull(cors.checkHttpMethod(org.springframework.http.HttpMethod.PATCH));
    }
}
