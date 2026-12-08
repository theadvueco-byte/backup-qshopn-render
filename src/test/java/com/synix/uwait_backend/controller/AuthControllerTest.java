package com.synix.uwait_backend.controller;

import com.synix.uwait_backend.config.JwtUtil;
import com.synix.uwait_backend.dto.LoginRequest;
import com.synix.uwait_backend.dto.LoginResponse;
import com.synix.uwait_backend.service.AdminAuthService;
import com.synix.uwait_backend.service.AuthService;
import com.synix.uwait_backend.service.RefreshTokenService;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuthControllerTest {

    @Mock private AuthService authService;
    @Mock private AdminAuthService adminAuthService;
    @Mock private JwtUtil jwtUtil;
    @Mock private RefreshTokenService refreshTokenService;

    private AuthController controller;

    @BeforeEach
    void setUp() {
        controller = new AuthController(authService, adminAuthService, jwtUtil, refreshTokenService);
    }

    @Test
    void loginSetsHttpOnlyAccessAndRefreshCookies() {
        LoginRequest req = new LoginRequest();
        req.setEmail("owner@qshopn.com");
        req.setPassword("secret123");

        LoginResponse loginRes = new LoginResponse(
                "access-jwt",
                "CLIENT",
                "Owner",
                true
        );

        when(authService.login(req)).thenReturn(loginRes);
        when(refreshTokenService.issueRefreshToken("owner@qshopn.com", "CLIENT")).thenReturn("raw-refresh-1");

        MockHttpServletRequest httpReq = new MockHttpServletRequest();
        MockHttpServletResponse httpRes = new MockHttpServletResponse();

        ResponseEntity<LoginResponse> res = controller.login(req, httpReq, httpRes);

        assertEquals(200, res.getStatusCode().value());
        List<String> cookies = httpRes.getHeaders(HttpHeaders.SET_COOKIE);
        assertEquals(2, cookies.size());
        assertTrue(cookies.get(0).contains("token=access-jwt"));
        assertTrue(cookies.get(0).contains("HttpOnly"));
        assertTrue(cookies.get(1).contains("refreshToken=raw-refresh-1"));
        assertTrue(cookies.get(1).contains("HttpOnly"));
    }

    @Test
    void refreshRotatesTokenAndIssuesNewCookies() {
        MockHttpServletRequest httpReq = new MockHttpServletRequest();
        httpReq.setCookies(new Cookie("refreshToken", "old-refresh"));
        MockHttpServletResponse httpRes = new MockHttpServletResponse();

        when(refreshTokenService.rotateRefreshToken("old-refresh"))
                .thenReturn(new RefreshTokenService.RotatedToken("new-refresh", "owner@qshopn.com", "CLIENT"));
        when(jwtUtil.generateToken("owner@qshopn.com", "CLIENT")).thenReturn("new-access-jwt");

        ResponseEntity<?> res = controller.refresh(httpReq, httpRes);

        assertEquals(200, res.getStatusCode().value());
        @SuppressWarnings("unchecked")
        Map<String, Object> body = (Map<String, Object>) res.getBody();
        assertNotNull(body);
        assertEquals("Token refreshed", body.get("message"));
        List<String> cookies = httpRes.getHeaders(HttpHeaders.SET_COOKIE);
        assertEquals(2, cookies.size());
        assertTrue(cookies.get(0).contains("token=new-access-jwt"));
        assertTrue(cookies.get(1).contains("refreshToken=new-refresh"));
    }

    @Test
    void logoutRevokesRefreshTokenAndClearsCookies() {
        MockHttpServletRequest httpReq = new MockHttpServletRequest();
        httpReq.setCookies(new Cookie("refreshToken", "active-refresh"));
        MockHttpServletResponse httpRes = new MockHttpServletResponse();

        ResponseEntity<?> res = controller.logout(httpReq, httpRes);

        assertEquals(200, res.getStatusCode().value());
        verify(refreshTokenService).revokeByRawToken("active-refresh");
        List<String> cookies = httpRes.getHeaders(HttpHeaders.SET_COOKIE);
        assertEquals(2, cookies.size());
        assertTrue(cookies.get(0).contains("Max-Age=0"));
        assertTrue(cookies.get(1).contains("Max-Age=0"));
    }
}
