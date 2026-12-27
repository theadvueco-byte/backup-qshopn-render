package com.synix.uwait_backend.config;

import com.synix.uwait_backend.controller.AuthController;
import com.synix.uwait_backend.service.AdminAuthService;
import com.synix.uwait_backend.service.AuthService;
import com.synix.uwait_backend.service.CaptchaService;
import com.synix.uwait_backend.service.RefreshTokenService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

/** After Logout the old login token must get a 401 from the server (Login sheet LOG-REG-016). */
class LogoutTokenTest {

    private final JwtUtil jwtUtil = new JwtUtil();

    @BeforeEach
    void clear() {
        TokenDenylist.reset();
        SecurityContextHolder.clearContext();
    }

    private MockHttpServletResponse callWithCookie(String jwt) throws Exception {
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/owner/orders");
        req.setRequestURI("/api/owner/orders");
        req.setCookies(new Cookie("token", jwt));
        MockHttpServletResponse res = new MockHttpServletResponse();
        FilterChain chain = new MockFilterChain();
        new JwtTokenValidator().doFilter(req, res, chain);
        return res;
    }

    @Test
    void theTokenWorksBeforeLogoutAndGets401AfterIt() throws Exception {
        String jwt = jwtUtil.generateToken("asha@example.com", "CLIENT");
        assertEquals(200, callWithCookie(jwt).getStatus());

        AuthController controller = new AuthController(mock(AuthService.class), mock(AdminAuthService.class), jwtUtil,
                mock(RefreshTokenService.class), new CaptchaService());
        MockHttpServletRequest logoutReq = new MockHttpServletRequest("POST", "/auth/logout");
        logoutReq.setCookies(new Cookie("token", jwt));
        controller.logout(logoutReq, new MockHttpServletResponse());

        MockHttpServletResponse after = callWithCookie(jwt);
        assertEquals(401, after.getStatus());
        assertTrue(after.getContentAsString().contains("Unauthorized"));
    }

    @Test
    void aNewLoginAfterLogoutGetsANewWorkingToken() throws Exception {
        String old = jwtUtil.generateToken("asha@example.com", "CLIENT");
        TokenDenylist.revoke(old, System.currentTimeMillis() + 60_000);
        Thread.sleep(1100); // a token made later differs from the old one
        String fresh = jwtUtil.generateToken("asha@example.com", "CLIENT");
        assertEquals(200, callWithCookie(fresh).getStatus());
    }
}
