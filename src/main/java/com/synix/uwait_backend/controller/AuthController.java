package com.synix.uwait_backend.controller;

import com.synix.uwait_backend.config.JwtUtil;
import com.synix.uwait_backend.dto.ChangePasswordRequest;
import com.synix.uwait_backend.dto.LoginRequest;
import com.synix.uwait_backend.dto.LoginResponse;
import com.synix.uwait_backend.dto.RegisterRequest;
import com.synix.uwait_backend.dto.UserMeResponse;
import com.synix.uwait_backend.model.Admin;
import com.synix.uwait_backend.service.AdminAuthService;
import com.synix.uwait_backend.exception.TooManyRequestsException;
import com.synix.uwait_backend.service.AuthService;
import com.synix.uwait_backend.service.CaptchaService;
import com.synix.uwait_backend.util.RateLimiter;
import com.synix.uwait_backend.service.RefreshTokenService;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.util.Map;

@RestController
@RequestMapping("/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;
    private final AdminAuthService adminAuthService;
    private final JwtUtil jwtUtil;
    private final RefreshTokenService refreshTokenService;
    private final CaptchaService captchaService;

    /** The visitor's address (behind a proxy the first X-Forwarded-For entry). */
    static String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }

    /** At most 20 calls a minute from one address (sign-up, code picture, OTP, resend). */
    static void limit(HttpServletRequest request, String name) {
        if (!RateLimiter.tryAcquire(name + ":" + clientIp(request), 20, 60_000L)) {
            throw new TooManyRequestsException("Too many requests. Please wait a minute and try again");
        }
    }

    /** A new picture with a code to type; the answer stays on the server. */
    @GetMapping("/captcha")
    public ResponseEntity<?> captcha(HttpServletRequest request) {
        limit(request, "captcha");
        return ResponseEntity.ok()
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(captchaService.create());
    }

    @PostMapping("/register")
    public ResponseEntity<?> register(@Valid @RequestBody RegisterRequest req, HttpServletRequest request) throws IOException {
        limit(request, "register");
        authService.register(req);
        return ResponseEntity.ok(Map.of("message","Registered. Verify email."));
    }

    @PostMapping("/login")
    public ResponseEntity<LoginResponse> login(
            @Valid @RequestBody LoginRequest request,
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse) {

        limit(httpRequest, "login");
        LoginResponse response = authService.login(request);
        String refreshToken = refreshTokenService.issueRefreshToken(
                request.getEmail().trim().toLowerCase(),
                response.getRole()
        );
        setAuthCookies(httpRequest, httpResponse, response.getToken(), refreshToken);

        return ResponseEntity.ok(response);
    }

    @GetMapping("/me")
    public ResponseEntity<UserMeResponse> me() {
        UserMeResponse response = authService.getCurrentUser();
        return ResponseEntity.ok(response);
    }


    @PostMapping("admin/register")
    public ResponseEntity<?> register(@RequestBody Map<String, String> body) {
        String fullName = body.get("fullName");
        String email = body.get("email");
        String password = body.get("password");

        Admin admin = adminAuthService.registerAdmin(fullName, email, password);
        return ResponseEntity.ok(Map.of(
                "message", "Admin registered successfully",
                "adminId", admin.getId()
        ));
    }

    @PostMapping("admin/login")
    public ResponseEntity<?> login(
            @RequestBody Map<String, String> body,
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse) {
        limit(httpRequest, "admin-login");
        String email = body.get("email");
        String password = body.get("password");

        Admin admin = adminAuthService.loginAdmin(email, password);
        String token = jwtUtil.generateToken(admin.getEmail(), "ADMIN");
        String refreshToken = refreshTokenService.issueRefreshToken(admin.getEmail(), "ADMIN");

        setAuthCookies(httpRequest, httpResponse, token, refreshToken);

        return ResponseEntity.ok(Map.of(
                "token", token,
                "role", admin.getRole(),
                "adminId", admin.getId(),
                "email", admin.getEmail()
        ));
    }

    @PostMapping("/refresh")
    public ResponseEntity<?> refresh(
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse) {
        String rawRefreshToken = extractCookie(httpRequest, "refreshToken");
        RefreshTokenService.RotatedToken rotated = refreshTokenService.rotateRefreshToken(rawRefreshToken);

        String newAccessToken = jwtUtil.generateToken(rotated.userEmail(), rotated.userRole());
        setAuthCookies(httpRequest, httpResponse, newAccessToken, rotated.rawRefreshToken());

        return ResponseEntity.ok(Map.of(
                "message", "Token refreshed",
                "role", rotated.userRole(),
                "email", rotated.userEmail()
        ));
    }

    @PostMapping("/logout")
    public ResponseEntity<?> logout(
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse) {
        String rawRefreshToken = extractCookie(httpRequest, "refreshToken");
        refreshTokenService.revokeByRawToken(rawRefreshToken);
        // the login token itself stops working at once (it would otherwise live until it expires)
        denyAccessToken(httpRequest);
        clearAuthCookies(httpRequest, httpResponse);
        return ResponseEntity.ok(Map.of("message", "Logged out successfully"));
    }

    @PostMapping("/change-password")
    public ResponseEntity<?> changePassword(
            @Valid @RequestBody ChangePasswordRequest req,
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse) {
        limit(httpRequest, "change-password");
        String email = authService.changePassword(req);
        refreshTokenService.revokeAllForUser(email);

        org.springframework.security.core.Authentication auth =
                org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        String role = auth != null && !auth.getAuthorities().isEmpty()
                ? auth.getAuthorities().iterator().next().getAuthority().replaceFirst("^ROLE_", "")
                : "CLIENT";
        String freshAccess = jwtUtil.generateToken(email, role);
        String freshRefresh = refreshTokenService.issueRefreshToken(email, role);
        setAuthCookies(httpRequest, httpResponse, freshAccess, freshRefresh);

        return ResponseEntity.ok(Map.of("message", "Password updated successfully"));
    }

    @PostMapping("/logout-all")
    public ResponseEntity<?> logoutAll(
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse) {
        org.springframework.security.core.Authentication auth =
                org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || auth.getName() == null || "anonymousUser".equals(auth.getName())) {
            return ResponseEntity.status(401).body(Map.of("message", "Unauthorized"));
        }
        refreshTokenService.revokeAllForUser(auth.getName().trim().toLowerCase());
        denyAccessToken(httpRequest);
        clearAuthCookies(httpRequest, httpResponse);
        return ResponseEntity.ok(Map.of("message", "Logged out of all devices"));
    }

    private void setAuthCookies(
            HttpServletRequest request,
            HttpServletResponse response,
            String accessToken,
            String refreshToken
    ) {
        boolean isSecure = request.isSecure();
        String sameSite = isSecure ? "None" : "Lax";

        ResponseCookie accessCookie = ResponseCookie.from("token", accessToken)
                .httpOnly(true)
                .secure(isSecure)
                .path("/")
                .maxAge(15 * 60)
                .sameSite(sameSite)
                .build();

        ResponseCookie refreshCookie = ResponseCookie.from("refreshToken", refreshToken)
                .httpOnly(true)
                .secure(isSecure)
                .path("/auth")
                .maxAge(7 * 24 * 60 * 60)
                .sameSite(sameSite)
                .build();

        response.addHeader(HttpHeaders.SET_COOKIE, accessCookie.toString());
        response.addHeader(HttpHeaders.SET_COOKIE, refreshCookie.toString());
    }

    /** Puts the token of this request (cookie or Authorization header) on the signed-out list. */
    private void denyAccessToken(HttpServletRequest request) {
        String jwt = extractCookie(request, "token");
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if ((jwt == null || jwt.isBlank()) && header != null && header.startsWith("Bearer ")) {
            jwt = header.substring(7).trim();
        }
        if (jwt == null || jwt.isBlank()) {
            return;
        }
        long expiresAt = System.currentTimeMillis() + 15 * 60 * 1000L;
        try {
            java.util.Date exp = io.jsonwebtoken.Jwts.parserBuilder()
                    .setSigningKey(io.jsonwebtoken.security.Keys.hmacShaKeyFor(com.synix.uwait_backend.config.JwtConstant.SECRET_KEY.getBytes()))
                    .build().parseClaimsJws(jwt).getBody().getExpiration();
            if (exp != null) {
                expiresAt = exp.getTime();
            }
        } catch (Exception ignored) {
            // an invalid or expired token cannot be used anyway
            return;
        }
        com.synix.uwait_backend.config.TokenDenylist.revoke(jwt, expiresAt);
    }

    private void clearAuthCookies(HttpServletRequest request, HttpServletResponse response) {
        boolean isSecure = request.isSecure();
        String sameSite = isSecure ? "None" : "Lax";

        ResponseCookie clearAccess = ResponseCookie.from("token", "")
                .httpOnly(true)
                .secure(isSecure)
                .path("/")
                .maxAge(0)
                .sameSite(sameSite)
                .build();

        ResponseCookie clearRefresh = ResponseCookie.from("refreshToken", "")
                .httpOnly(true)
                .secure(isSecure)
                .path("/auth")
                .maxAge(0)
                .sameSite(sameSite)
                .build();

        response.addHeader(HttpHeaders.SET_COOKIE, clearAccess.toString());
        response.addHeader(HttpHeaders.SET_COOKIE, clearRefresh.toString());
    }

    private String extractCookie(HttpServletRequest request, String name) {
        if (request.getCookies() == null) return null;
        for (Cookie cookie : request.getCookies()) {
            if (name.equals(cookie.getName())) {
                return cookie.getValue();
            }
        }
        return null;
    }
}

