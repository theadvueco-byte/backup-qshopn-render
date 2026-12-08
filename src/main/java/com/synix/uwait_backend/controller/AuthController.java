package com.synix.uwait_backend.controller;

import com.synix.uwait_backend.config.JwtUtil;
import com.synix.uwait_backend.dto.LoginRequest;
import com.synix.uwait_backend.dto.LoginResponse;
import com.synix.uwait_backend.dto.RegisterRequest;
import com.synix.uwait_backend.dto.UserMeResponse;
import com.synix.uwait_backend.model.Admin;
import com.synix.uwait_backend.service.AdminAuthService;
import com.synix.uwait_backend.service.AuthService;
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

    @PostMapping("/register")
    public ResponseEntity<?> register(@Valid @RequestBody RegisterRequest req) throws IOException {
        authService.register(req);
        return ResponseEntity.ok(Map.of("message","Registered. Verify email."));
    }

    @PostMapping("/login")
    public ResponseEntity<LoginResponse> login(
            @Valid @RequestBody LoginRequest request,
            HttpServletRequest httpRequest,
            HttpServletResponse httpResponse) {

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
        clearAuthCookies(httpRequest, httpResponse);
        return ResponseEntity.ok(Map.of("message", "Logged out successfully"));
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

