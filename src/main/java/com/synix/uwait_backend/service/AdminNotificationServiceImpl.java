package com.synix.uwait_backend.service;

import com.synix.uwait_backend.model.Admin;
import com.synix.uwait_backend.model.AdminNotification;
import com.synix.uwait_backend.model.NotificationSourceType;
import com.synix.uwait_backend.repository.AdminNotificationRepository;
import com.synix.uwait_backend.repository.AdminRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class AdminNotificationServiceImpl implements AdminNotificationService {

    private final AdminNotificationRepository notificationRepo;
    private final AdminRepository adminRepo;

    // 🔹 Get all notifications for admin
    @Override
    @Transactional(readOnly = true)
    public List<AdminNotification> getNotifications(Admin admin) {
        return notificationRepo.findByAdminOrderByCreatedAtDesc(admin);
    }

    // 🔹 Create notification
    @Override
    @Transactional
    public void createNotification(
            Admin admin,
            String title,
            String message,
            NotificationSourceType sourceType
    ) {
        AdminNotification notification = new AdminNotification();
        notification.setAdmin(admin);
        notification.setTitle(title);
        notification.setMessage(message);
        notification.setSourceType(sourceType);

        notificationRepo.save(notification);
    }

    @Override
    @Transactional
    public void notifyAllAdmins(String title, String message, NotificationSourceType sourceType) {
        List<Admin> admins = adminRepo.findAll();
        if (admins.isEmpty()) {
            return;
        }
        List<AdminNotification> batch = admins.stream()
                .map(admin -> {
                    AdminNotification notification = new AdminNotification();
                    notification.setAdmin(admin);
                    notification.setTitle(title);
                    notification.setMessage(message);
                    notification.setSourceType(sourceType);
                    return notification;
                })
                .toList();
        notificationRepo.saveAll(batch);
    }

    // 🔹 Mark as read
    @Override
    @Transactional
    public void markAsRead(Long notificationId) {
        AdminNotification notification = notificationRepo.findById(notificationId)
                .orElseThrow(() -> new RuntimeException("Notification not found"));

        notification.setRead(true);
        // No save() needed because of @Transactional
    }

    // 🔹 Delete single
    @Override
    public void deleteNotification(Long notificationId) {
        notificationRepo.deleteById(notificationId);
    }

    // 🔹 Delete all for admin
    @Override
    @Transactional
    public void deleteAllNotifications(Admin admin) {
        notificationRepo.deleteByAdmin(admin);
    }
}