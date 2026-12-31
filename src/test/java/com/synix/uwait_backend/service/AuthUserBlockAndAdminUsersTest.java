package com.synix.uwait_backend.service;

import com.synix.uwait_backend.config.JwtUtil;
import com.synix.uwait_backend.controller.AdminController;
import com.synix.uwait_backend.dto.LoginRequest;
import com.synix.uwait_backend.dto.OtpVerifyRequest;
import com.synix.uwait_backend.model.EmailOtp;
import com.synix.uwait_backend.model.Role;
import com.synix.uwait_backend.model.User;
import com.synix.uwait_backend.repository.*;
import com.synix.uwait_backend.service.emailsend.EmailService;
import com.synix.uwait_backend.service.emailsend.OtpMailSender;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuthUserBlockAndAdminUsersTest {

    @Mock private UserRepository userRepo;
    @Mock private AdminRepository adminRepo;
    @Mock private EmailOtpRepository otpRepo;
    @Mock private ShopRepository shopRepo;
    @Mock private PasswordEncoder passwordEncoder;
    @Mock private JwtUtil jwtUtil;
    @Mock private EmailService emailService;
    @Mock private OtpMailSender mailSender;
    @Mock private AdminNotificationService adminNotificationService;
    @Mock private CaptchaService captchaService;
    @Mock private LoginAttemptService loginAttempts;

    @Mock private ShopOnboardingService onboardingService;
    @Mock private AdminService adminService;
    @Mock private SubscriptionService subscriptionService;
    @Mock private SubscriptionRequestRepository subscriptionRequestRepo;
    @Mock private SubscriptionRepository subscriptionRepo;
    @Mock private OrderRepository orderRepo;
    @Mock private ProductRepository productRepo;
    @Mock private CategoryRepository categoryRepo;
    @Mock private EmailNotificationService emailNotificationService;

    @InjectMocks private AuthServiceImpl authService;
    @InjectMocks private AdminController adminController;
    @InjectMocks private OtpServiceImpl otpService;

    private User user;

    @BeforeEach
    void setUp() {
        user = new User();
        user.setId(UUID.randomUUID());
        user.setFullName("Dharan Kumar");
        user.setEmail("dharan@example.com");
        user.setPassword("hashed");
        user.setRole(Role.CLIENT);
        user.setEnabled(true);
        user.setActive(true);
        user.setCreatedAt(LocalDateTime.now());
    }

    @Test
    void login_rejectsBlockedShopOwnerAccount() {
        user.setActive(false);
        LoginRequest req = new LoginRequest();
        req.setEmail("dharan@example.com");
        req.setPassword("Test@1234");

        when(userRepo.findByEmailIgnoreCase("dharan@example.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("Test@1234", "hashed")).thenReturn(true);

        RuntimeException ex = assertThrows(RuntimeException.class, () -> authService.login(req));
        assertTrue(ex.getMessage().contains("blocked"));
    }

    @Test
    void adminController_listsUsersWithoutShopAndTogglesBlock() {
        when(userRepo.findAllByOrderByCreatedAtDesc()).thenReturn(List.of(user));
        when(userRepo.findById(user.getId())).thenReturn(Optional.of(user));

        ResponseEntity<List<Map<String, Object>>> listRes = adminController.getAllRegisteredUsers();
        List<Map<String, Object>> users = listRes.getBody();
        assertNotNull(users);
        assertEquals(1, users.size());
        assertEquals("dharan@example.com", users.get(0).get("email"));
        assertEquals(false, users.get(0).get("hasShop"));
        assertEquals(true, users.get(0).get("active"));

        adminController.blockUser(user.getId());
        assertEquals(false, user.getActive());

        adminController.unblockUser(user.getId());
        assertEquals(true, user.getActive());
    }

    @Test
    void verifyOtp_sendsWelcomeEmailWithLoginLink() {
        EmailOtp otp = new EmailOtp();
        otp.setUser(user);
        otp.setOtp("123456");
        otp.setExpiryTime(LocalDateTime.now().plusMinutes(5));
        otp.setVerified(false);

        when(userRepo.findByEmailIgnoreCase("dharan@example.com")).thenReturn(Optional.of(user));
        when(otpRepo.findTopByUserOrderByExpiryTimeDesc(user)).thenReturn(Optional.of(otp));

        OtpVerifyRequest req = new OtpVerifyRequest();
        req.setEmail("dharan@example.com");
        req.setOtp("123456");

        otpService.verifyOtp(req);

        assertTrue(user.isEnabled());
        verify(emailNotificationService, timeout(2000)).sendMail(
                eq("dharan@example.com"),
                contains("Welcome"),
                contains("/login")
        );
    }

    @Test
    void changePassword_updatesPasswordWhenCurrentMatches() {
        var auth = new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                "dharan@example.com", null, List.of());
        org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(auth);
        try {
            user.setPassword("encodedOld");
            when(userRepo.findByEmailIgnoreCase("dharan@example.com")).thenReturn(Optional.of(user));
            when(passwordEncoder.matches("oldPass123", "encodedOld")).thenReturn(true);
            when(passwordEncoder.matches("newPass123", "encodedOld")).thenReturn(false);
            when(passwordEncoder.encode("newPass123")).thenReturn("encodedNew");

            com.synix.uwait_backend.dto.ChangePasswordRequest req = new com.synix.uwait_backend.dto.ChangePasswordRequest();
            req.setCurrentPassword("oldPass123");
            req.setNewPassword("newPass123");
            req.setConfirmPassword("newPass123");

            String email = authService.changePassword(req);
            assertEquals("dharan@example.com", email);
            assertEquals("encodedNew", user.getPassword());
            verify(userRepo).save(user);
        } finally {
            org.springframework.security.core.context.SecurityContextHolder.clearContext();
        }
    }
}
