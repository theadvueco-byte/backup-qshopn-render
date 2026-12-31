package com.synix.uwait_backend.service;

import com.synix.uwait_backend.util.AsyncRunner;
import com.synix.uwait_backend.config.JwtUtil;
import com.synix.uwait_backend.dto.*;
import com.synix.uwait_backend.model.*;
import com.synix.uwait_backend.repository.AdminRepository;
import com.synix.uwait_backend.repository.EmailOtpRepository;
import com.synix.uwait_backend.repository.ShopRepository;
import com.synix.uwait_backend.repository.UserRepository;
import com.synix.uwait_backend.service.emailsend.EmailService;
import com.synix.uwait_backend.service.emailsend.OtpMailSender;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class AuthServiceImpl implements AuthService{

    private final AdminNotificationService adminNotificationService;
    private final AdminRepository adminRepo;
    private final UserRepository userRepo;
    private final EmailOtpRepository otpRepo;
    private final ShopRepository shopRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtUtil jwtUtil;
    private final EmailService emailService;
    private final OtpMailSender otpMailSender;
    private final EmailNotificationService emailNotificationService;
    private final CaptchaService captchaService;
    private final LoginAttemptService loginAttempts;

    /** Same text for a wrong email and a wrong password, so the page never says which one is wrong. */
    private static final String BAD_LOGIN = "Invalid email or password";
    private static final String OTP_CHARS = "0123456789";
    private static final long OTP_VALID_MINUTES = 5;
    private static final long OTP_RESEND_WAIT_SECONDS = 30;

    @Override
    public void register(RegisterRequest req) throws IOException {

        // The code in the picture is checked here too, so a request sent without the page is refused.
        // A challenge works once: a wrong, missing or already used code needs a new picture.
        if (!captchaService.verify(req.getCaptchaId(), req.getCaptchaAnswer())) {
            throw new RuntimeException("The code you entered is wrong. Please try again with the new code");
        }
        if (!req.getPassword().equals(req.getConfirmPassword())) {
            throw new RuntimeException("Passwords do not match");
        }

        String email = req.getEmail().trim().toLowerCase();

        // An account whose email was never verified can register again (the user may have lost the OTP).
        // A verified account cannot be registered twice. (Capital letters in the email make no difference.)
        User user = userRepo.findByEmailIgnoreCase(email).orElse(null);
        if (user != null && user.isEnabled()) {
            throw new RuntimeException("Email already registered");
        }
        if (user != null) {
            assertNewCodeAllowed(user);
        }
        if (user == null) {
            user = new User();
            user.setEmail(email);
            user.setOnboarded(false);
            user.setRole(Role.CLIENT);
        }

        user.setFullName(req.getFullName());
        user.setPhone(req.getPhone() == null || req.getPhone().isBlank() ? user.getPhone() : req.getPhone().trim());
        user.setPassword(passwordEncoder.encode(req.getPassword()));
        // The account stays disabled until the OTP sent to the email is verified
        user.setEnabled(false);

        userRepo.save(user);

        createAndSendOtp(user);

        adminNotificationService.notifyAllAdmins(
                "New User Registration",
                "New user registered: " + user.getFullName() + " (" + user.getEmail() + ")",
                NotificationSourceType.SHOP_OWNER
        );

    }

    /** Saves a new 6 digit OTP (valid 5 minutes) and emails it in the background. */
    private void createAndSendOtp(User user) {
        String otp = generateOtp(6);

        EmailOtp emailOtp = new EmailOtp();
        emailOtp.setUser(user);
        emailOtp.setOtp(otp);
        emailOtp.setExpiryTime(LocalDateTime.now().plusMinutes(OTP_VALID_MINUTES));
        emailOtp.setVerified(false);
        otpRepo.save(emailOtp);

        // Send in the background: the user gets the answer at once instead of waiting for the email service
        final String otpEmailTo = user.getEmail();
        AsyncRunner.run("otp-email", () -> sendOtpEmail(otpEmailTo, otp));
    }

    @Override
    public void resendOtp(String rawEmail) {
        String email = rawEmail == null ? "" : rawEmail.trim().toLowerCase();

        User user = userRepo.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new RuntimeException("User not found"));

        if (user.isEnabled()) {
            throw new RuntimeException("Email already verified. Please log in.");
        }

        assertNewCodeAllowed(user);

        createAndSendOtp(user);
    }

    /**
     * A new code can be asked for only every 30 seconds, and not while the account is locked
     * after too many wrong guesses. (Used by "Resend" and by registering again with the same email.)
     */
    private void assertNewCodeAllowed(User user) {
        otpRepo.findTopByUserOrderByExpiryTimeDesc(user).ifPresent(last -> {
            LocalDateTime now = LocalDateTime.now();
            if (last.getLockedUntil() != null && last.getLockedUntil().isAfter(now)) {
                throw new RuntimeException(OtpServiceImpl.lockedMessage(last.getLockedUntil(), now));
            }
            // the newest code was created 5 minutes before it expires
            LocalDateTime createdAt = last.getExpiryTime().minusMinutes(OTP_VALID_MINUTES);
            if (createdAt.plusSeconds(OTP_RESEND_WAIT_SECONDS).isAfter(now)) {
                throw new RuntimeException("Please wait a few seconds before asking for a new code");
            }
        });
    }

    @Override
    public String generateOtp(int length) {
        SecureRandom random = new SecureRandom();
        StringBuilder sb = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            int idx = random.nextInt(OTP_CHARS.length());
            sb.append(OTP_CHARS.charAt(idx));
        }
        return sb.toString();
    }

    // The OTP goes out through our own mailbox (SMTP)
    private void sendOtpEmail(String toEmail, String otp) {
            otpMailSender.send(
                    toEmail,
                    "OTP Verification Code – Qshopn",
                    "Dear User,\n\n" +
                            "Thank you for registering with Qshopn.\n\n" +
                            "Your One-Time Password (OTP) for verification is:\n\n" +
                            "OTP: " + otp + "\n\n" +
                            "This OTP is valid for 5 minutes only.\n" +
                            "Please do not share this code with anyone for security reasons.\n\n" +
                            "If you did not request this verification, please ignore this email.\n\n" +
                            "Warm regards,\n" +
                            "TheAdvue Qshopn Team\n" +
                            "Secure. Reliable. Simple."
            );
    }

    @Override
    public UserMeResponse getCurrentUser() {

        Authentication authentication =
                SecurityContextHolder.getContext().getAuthentication();

        if (authentication == null || !authentication.isAuthenticated()) {
            throw new RuntimeException("Unauthorized");
        }

        String email = authentication.getName();

        Optional<User> userOpt = userRepo.findByEmail(email);
        if (userOpt.isPresent()) {
            User user = userOpt.get();
            UserMeResponse res = new UserMeResponse();
            res.setId(user.getId());
            res.setFullName(user.getFullName());
            res.setEmail(user.getEmail().trim().toLowerCase());
            res.setRole(user.getRole().name());
            res.setEmailVerified(user.isEnabled());
            res.setOnboarded(user.isOnboarded());

            // 🔥 Fetch shops
            List<Shop> shops = shopRepository.findAllByOwner(user);

            List<ShopSummaryResponse> shopResponses = shops.stream()
                    .map(shop -> {
                        ShopSummaryResponse s = new ShopSummaryResponse();
                        s.setId(shop.getPublicCode());
                        s.setName(shop.getShopName());
                        s.setStatus(shop.getStatus().name());
                        return s;
                    })
                    .toList();

            res.setShops(shopResponses);
            return res;
        }

        Optional<Admin> adminOpt = adminRepo.findByEmail(email);
        if (adminOpt.isPresent()) {
            Admin admin = adminOpt.get();
            UserMeResponse res = new UserMeResponse();
            res.setId(admin.getId());
            res.setFullName(admin.getFullName());
            res.setEmail(admin.getEmail().trim().toLowerCase());
            res.setRole(admin.getRole().name());
            res.setEmailVerified(true);
            res.setShops(List.of());
            return res;
        }

        throw new RuntimeException("User not found");
    }



    @Override
    public LoginResponse login(LoginRequest request) {

        String email = request.getEmail().trim().toLowerCase();
        String password = request.getPassword() == null ? "" : request.getPassword();

        // Locked after too many wrong passwords (same for any address typed)
        loginAttempts.assertNotLocked("login", email);

        User user = userRepo.findByEmailIgnoreCase(email).orElse(null);

        if (user != null) {
            if (!passwordEncoder.matches(password, user.getPassword())) {
                loginAttempts.recordFailure("login", email);
                throw new RuntimeException(BAD_LOGIN);
            }
            // The password is right, so it is safe to say what is missing
            if (!user.isEnabled()) {
                throw new RuntimeException("Email not verified");
            }
            if (Boolean.FALSE.equals(user.getActive())) {
                throw new RuntimeException("Account is blocked. Please contact support.");
            }
            loginAttempts.recordSuccess("login", email);
            String token = jwtUtil.generateToken(user);
            return new LoginResponse(token, user.getRole().name(), user.getFullName(), user.isOnboarded());
        }

        // Not a shop owner: it may be an administrator signing in on the same page
        Admin admin = adminRepo.findByEmailIgnoreCase(email).orElse(null);
        if (admin != null && !Boolean.FALSE.equals(admin.getActive())
                && passwordEncoder.matches(password, admin.getPassword())) {
            loginAttempts.recordSuccess("login", email);
            String token = jwtUtil.generateToken(admin.getEmail(), "ADMIN");
            return new LoginResponse(token, "ADMIN", admin.getFullName(), true);
        }

        // Unknown email: do the same password work as a known one, so the time does not give it away
        passwordEncoder.matches(password, dummyHash());
        loginAttempts.recordFailure("login", email);
        throw new RuntimeException(BAD_LOGIN);
    }

    private volatile String dummyHash;

    private String dummyHash() {
        String h = dummyHash;
        if (h == null) {
            h = passwordEncoder.encode("not-a-real-password");
            dummyHash = h;
        }
        return h;
    }

    @Override
    public String changePassword(ChangePasswordRequest req) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || auth.getName() == null || "anonymousUser".equals(auth.getName())) {
            throw new IllegalStateException("Unauthorized");
        }
        User user = userRepo.findByEmailIgnoreCase(auth.getName())
                .orElseThrow(() -> new RuntimeException("User not found"));

        if (!passwordEncoder.matches(req.getCurrentPassword(), user.getPassword())) {
            throw new IllegalArgumentException("Current password is incorrect");
        }
        if (!req.getNewPassword().equals(req.getConfirmPassword())) {
            throw new IllegalArgumentException("Passwords do not match");
        }
        if (passwordEncoder.matches(req.getNewPassword(), user.getPassword())) {
            throw new IllegalArgumentException("New password must be different from current password");
        }

        user.setPassword(passwordEncoder.encode(req.getNewPassword()));
        userRepo.save(user);
        return user.getEmail();
    }

}
