package com.synix.uwait_backend.service;

import com.synix.uwait_backend.config.JwtUtil;
import com.synix.uwait_backend.dto.LoginRequest;
import com.synix.uwait_backend.dto.LoginResponse;
import com.synix.uwait_backend.exception.TooManyRequestsException;
import com.synix.uwait_backend.model.Admin;
import com.synix.uwait_backend.model.Role;
import com.synix.uwait_backend.model.User;
import com.synix.uwait_backend.repository.AdminRepository;
import com.synix.uwait_backend.repository.EmailOtpRepository;
import com.synix.uwait_backend.repository.ShopRepository;
import com.synix.uwait_backend.repository.UserRepository;
import com.synix.uwait_backend.service.emailsend.EmailService;
import com.synix.uwait_backend.service.emailsend.OtpMailSender;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class LoginRulesTest {

    @Mock private AdminNotificationService adminNotificationService;
    @Mock private AdminRepository adminRepo;
    @Mock private UserRepository userRepo;
    @Mock private EmailOtpRepository otpRepo;
    @Mock private ShopRepository shopRepository;
    @Mock private EmailService emailService;
    @Mock private OtpMailSender otpMailSender;
    @Mock private EmailNotificationService emailNotificationService;

    private final PasswordEncoder encoder = new BCryptPasswordEncoder(4);
    private final JwtUtil jwtUtil = new JwtUtil();
    private final LoginAttemptService attempts = new LoginAttemptService();
    private AuthServiceImpl service;
    private User owner;

    private static LoginRequest request(String email, String password) {
        LoginRequest r = new LoginRequest();
        r.setEmail(email);
        r.setPassword(password);
        return r;
    }

    @BeforeEach
    void setUp() {
        service = new AuthServiceImpl(adminNotificationService, adminRepo, userRepo, otpRepo, shopRepository, encoder,
                jwtUtil, emailService, otpMailSender, emailNotificationService, new CaptchaService(), attempts);
        owner = new User();
        owner.setEmail("asha@example.com");
        owner.setFullName("Asha");
        owner.setRole(Role.CLIENT);
        owner.setEnabled(true);
        owner.setOnboarded(true);
        owner.setPassword(encoder.encode("Test@1234"));
        when(userRepo.findByEmailIgnoreCase("asha@example.com")).thenReturn(Optional.of(owner));
    }

    private String messageOf(LoginRequest r) {
        return assertThrows(RuntimeException.class, () -> service.login(r)).getMessage();
    }

    @Test
    void rightEmailAndPasswordLogsIn() {
        LoginResponse res = service.login(request("asha@example.com", "Test@1234"));
        assertEquals("CLIENT", res.getRole());
        assertNotNull(res.getToken());
    }

    @Test
    void emailInCapitalsAndWithSpacesWorks() {
        assertEquals("CLIENT", service.login(request("  ASHA@Example.com ", "Test@1234")).getRole());
    }

    @Test
    void wrongPasswordAndUnknownEmailGiveTheSameMessage() {
        String wrongPassword = messageOf(request("asha@example.com", "Wrong@1234"));
        String unknownEmail = messageOf(request("notregistered.qa@example.com", "Test@1234"));
        assertEquals("Invalid email or password", wrongPassword);
        assertEquals(wrongPassword, unknownEmail);
    }

    @Test
    void anotherUsersPasswordAndALetterCaseChangeAreRefused() {
        assertEquals("Invalid email or password", messageOf(request("asha@example.com", "test@1234")));
    }

    @Test
    void sqlTextAndScriptTextAreJustWrongCredentials() {
        assertEquals("Invalid email or password", messageOf(request("' OR '1'='1", "' OR '1'='1")));
        assertEquals("Invalid email or password", messageOf(request("<script>alert(1)</script>", "x")));
    }

    @Test
    void anUnverifiedAccountWithTheRightPasswordIsToldToVerify() {
        owner.setEnabled(false);
        assertEquals("Email not verified", messageOf(request("asha@example.com", "Test@1234")));
    }

    @Test
    void anUnverifiedAccountWithAWrongPasswordIsNotRevealed() {
        owner.setEnabled(false);
        assertEquals("Invalid email or password", messageOf(request("asha@example.com", "Wrong@1234")));
    }

    @Test
    void fiveWrongPasswordsLockTheAddressEvenForTheRightPassword() {
        for (int i = 0; i < 5; i++) {
            assertEquals("Invalid email or password", messageOf(request("asha@example.com", "Wrong@1234")));
        }
        TooManyRequestsException e = assertThrows(TooManyRequestsException.class, () -> service.login(request("asha@example.com", "Test@1234")));
        assertTrue(e.getMessage().startsWith("Too many failed attempts. Please try again after"));
    }

    @Test
    void theLockAlsoAppliesToAddressesThatDoNotExist() {
        for (int i = 0; i < 5; i++) {
            messageOf(request("ghost@example.com", "x"));
        }
        assertThrows(TooManyRequestsException.class, () -> service.login(request("ghost@example.com", "x")));
    }

    @Test
    void aSuccessfulLoginClearsTheFailures() {
        for (int i = 0; i < 4; i++) {
            messageOf(request("asha@example.com", "Wrong@1234"));
        }
        service.login(request("asha@example.com", "Test@1234"));
        for (int i = 0; i < 4; i++) {
            messageOf(request("asha@example.com", "Wrong@1234"));
        }
        assertDoesNotThrow(() -> service.login(request("asha@example.com", "Test@1234")));
    }

    // ----- an administrator on the same page -----

    private Admin admin(boolean active) {
        Admin a = Admin.builder().email("boss@example.com").fullName("Boss").password(encoder.encode("Admin@1234")).active(active).build();
        when(adminRepo.findByEmailIgnoreCase("boss@example.com")).thenReturn(Optional.of(a));
        when(userRepo.findByEmailIgnoreCase("boss@example.com")).thenReturn(Optional.empty());
        return a;
    }

    @Test
    void anAdministratorCanLogInOnTheSamePage() {
        admin(true);
        LoginResponse res = service.login(request("Boss@Example.com", "Admin@1234"));
        assertEquals("ADMIN", res.getRole());
        assertEquals("Boss", res.getFullName());
    }

    @Test
    void aSwitchedOffAdministratorIsRefusedWithTheSameMessage() {
        admin(false);
        assertEquals("Invalid email or password", messageOf(request("boss@example.com", "Admin@1234")));
    }

    @Test
    void aWrongAdministratorPasswordIsRefusedWithTheSameMessage() {
        admin(true);
        assertEquals("Invalid email or password", messageOf(request("boss@example.com", "nope")));
    }
}
