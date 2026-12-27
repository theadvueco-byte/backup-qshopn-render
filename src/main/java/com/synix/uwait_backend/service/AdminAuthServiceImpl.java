package com.synix.uwait_backend.service;

import com.synix.uwait_backend.model.Admin;
import com.synix.uwait_backend.model.NotificationSourceType;
import com.synix.uwait_backend.repository.AdminRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class AdminAuthServiceImpl implements AdminAuthService {
    private final AdminNotificationService adminNotificationService;

    private final AdminRepository adminRepo;
    private final PasswordEncoder passwordEncoder;
    private final LoginAttemptService loginAttempts;

    @Override
    public Admin registerAdmin(String fullName, String email, String password) {
        if (adminRepo.findByEmail(email).isPresent()) {
            throw new RuntimeException("Email already registered");
        }

        Admin admin = Admin.builder()
                .fullName(fullName)
                .email(email)
                .password(passwordEncoder.encode(password))
                .active(true)
                .build();



        List<Admin> admins = adminRepo.findAll();

        for (Admin ad : admins) {
            adminNotificationService.createNotification(
                    ad,
                    "New admin '" + fullName + "' registered with email '" + email + "'.",
                    "New Admin Registration",
                    NotificationSourceType.SYSTEM
            );
        }

        return adminRepo.save(admin);
    }

    public Admin loginAdmin(String rawEmail, String password) {
        String email = rawEmail == null ? "" : rawEmail.trim().toLowerCase();
        String pwd = password == null ? "" : password;

        loginAttempts.assertNotLocked("admin", email);

        Admin admin = adminRepo.findByEmailIgnoreCase(email).orElse(null);
        // one text for "no such admin", "wrong password" and "switched off"
        if (admin == null || Boolean.FALSE.equals(admin.getActive())
                || !passwordEncoder.matches(pwd, admin.getPassword())) {
            loginAttempts.recordFailure("admin", email);
            throw new RuntimeException("Invalid email or password");
        }

        loginAttempts.recordSuccess("admin", email);
        return admin;
    }
}
