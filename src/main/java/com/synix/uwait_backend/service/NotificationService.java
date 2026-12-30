package com.synix.uwait_backend.service;

import com.synix.uwait_backend.model.Notification;
import com.synix.uwait_backend.model.Shop;

import java.util.List;


public interface NotificationService {

    List<Notification> getNotifications(Shop shop);

    void markAsRead(Long notificationId);

    void markAsReadForShop(Long notificationId, Shop shop);

    void deleteNotification(Long notificationId);

    void deleteNotificationForShop(Long notificationId, Shop shop);

    void createNotification(Shop shop, String title, String message);

    void createNotification(Shop shop, String title, String message, String orderNumber);

    default void createNotificationIdempotent(Shop shop, String title, String message, String orderNumber) {
        createNotification(shop, title, message, orderNumber);
    }

    void deleteAllNotifications(Shop shop);
}
