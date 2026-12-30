package com.synix.uwait_backend.repository;

import com.synix.uwait_backend.model.Notification;
import com.synix.uwait_backend.model.Shop;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface NotificationRepository extends JpaRepository<Notification, Long> {
    List<Notification> findByShopOrderByCreatedAtDesc(Shop shop);

    @Query("SELECT n FROM Notification n WHERE n.shop = :shop AND (n.isDeleted = false OR n.isDeleted IS NULL) ORDER BY n.createdAt DESC")
    List<Notification> findActiveByShop(@Param("shop") Shop shop);

    long deleteByCreatedAtBefore(LocalDateTime todayStart);

    boolean existsByShopAndTitleAndOrderNumber(Shop shop, String title, String orderNumber);
}
