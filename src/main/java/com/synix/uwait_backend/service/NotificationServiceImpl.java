package com.synix.uwait_backend.service;

import com.synix.uwait_backend.model.Notification;
import com.synix.uwait_backend.model.Shop;
import com.synix.uwait_backend.repository.NotificationRepository;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class NotificationServiceImpl implements NotificationService{

    private final NotificationRepository notificationRepo;

    // Get all active (non-deleted) notifications for shop
    @Override
    public List<Notification> getNotifications(Shop shop) {
        return notificationRepo.findActiveByShop(shop);
    }

    // Mark as read and soft-delete from the panel
    @Override
    @Transactional
    public void markAsRead(Long notificationId) {
        Notification notification = notificationRepo.findById(notificationId)
                .orElseThrow(() -> new RuntimeException("Notification not found"));
        notification.setRead(true);
        notification.setIsDeleted(true);
        notificationRepo.save(notification);
    }

    @Override
    @Transactional
    public void markAsReadForShop(Long notificationId, Shop shop) {
        Notification notification = notificationRepo.findById(notificationId)
                .orElseThrow(() -> new RuntimeException("Notification not found"));
        if (notification.getShop() == null || !notification.getShop().getId().equals(shop.getId())) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.FORBIDDEN,
                    "Unauthorized access to another shop's notification"
            );
        }
        notification.setRead(true);
        notification.setIsDeleted(true);
        notificationRepo.save(notification);
    }

    // Soft-delete notification
    @Override
    @Transactional
    public void deleteNotification(Long notificationId) {
        Notification notification = notificationRepo.findById(notificationId)
                .orElseThrow(() -> new RuntimeException("Notification not found"));
        notification.setRead(true);
        notification.setIsDeleted(true);
        notificationRepo.save(notification);
    }

    @Override
    @Transactional
    public void deleteNotificationForShop(Long notificationId, Shop shop) {
        markAsReadForShop(notificationId, shop);
    }

    // Create notification
    @Override
    public void createNotification(Shop shop, String title, String message) {
        createNotification(shop, title, message, null);
    }

    @Override
    public void createNotification(Shop shop, String title, String message, String orderNumber) {
        Notification notification = new Notification();
        notification.setShop(shop);
        notification.setTitle(title);
        notification.setMessage(message);
        notification.setOrderNumber(orderNumber);

        notificationRepo.save(notification);
    }

    @Override
    @Transactional
    public void createNotificationIdempotent(Shop shop, String title, String message, String orderNumber) {
        if (shop == null) return;
        if (orderNumber != null && !orderNumber.isBlank()
                && notificationRepo.existsByShopAndTitleAndOrderNumber(shop, title, orderNumber)) {
            return;
        }
        createNotification(shop, title, message, orderNumber);
    }

    @Override
    @Transactional
    public void deleteAllNotifications(Shop shop) {
        List<Notification> notifications = notificationRepo.findActiveByShop(shop);
        notifications.forEach(n -> {
            n.setRead(true);
            n.setIsDeleted(true);
        });
        notificationRepo.saveAll(notifications);
    }
}
