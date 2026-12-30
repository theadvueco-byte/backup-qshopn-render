package com.synix.uwait_backend.controller;

import com.synix.uwait_backend.config.JwtUtil;
import com.synix.uwait_backend.dto.LoginRequest;
import com.synix.uwait_backend.dto.LoginResponse;
import com.synix.uwait_backend.service.AdminAuthService;
import com.synix.uwait_backend.service.AuthService;
import com.synix.uwait_backend.service.CaptchaService;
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
    private final CaptchaService captchaService = new CaptchaService();

    private AuthController controller;

    @BeforeEach
    void setUp() {
        controller = new AuthController(authService, adminAuthService, jwtUtil, refreshTokenService, captchaService);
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

    @Test
    void captchaEndpointGivesAPictureAndAnId() {
        MockHttpServletRequest httpReq = new MockHttpServletRequest();
        httpReq.setRemoteAddr("10.0.0.1");
        ResponseEntity<?> res = controller.captcha(httpReq);
        assertEquals(200, res.getStatusCode().value());
        assertEquals("no-store", res.getHeaders().getCacheControl());
        Map<?, ?> body = (Map<?, ?>) res.getBody();
        assertNotNull(body.get("captchaId"));
        assertTrue(String.valueOf(body.get("image")).startsWith("data:image/png;base64,"));
    }

    @Test
    void tooManyRegisterRequestsFromOneAddressAreStopped() throws Exception {
        com.synix.uwait_backend.util.RateLimiter.reset();
        MockHttpServletRequest httpReq = new MockHttpServletRequest();
        httpReq.addHeader("X-Forwarded-For", "9.9.9.9, 10.0.0.1");
        com.synix.uwait_backend.dto.RegisterRequest req = new com.synix.uwait_backend.dto.RegisterRequest();
        for (int i = 0; i < 20; i++) {
            controller.register(req, httpReq);
        }
        assertThrows(com.synix.uwait_backend.exception.TooManyRequestsException.class, () -> controller.register(req, httpReq));
        // another visitor is not affected
        MockHttpServletRequest other = new MockHttpServletRequest();
        other.setRemoteAddr("5.5.5.5");
        assertEquals(200, controller.register(req, other).getStatusCode().value());
    }
}
