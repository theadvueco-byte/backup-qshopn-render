package com.synix.uwait_backend.service;

import com.synix.uwait_backend.config.DateTimeProvider;
import com.synix.uwait_backend.repository.NotificationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class NotificationCleanupService {

    private final NotificationRepository notificationRepo;
    private final DateTimeProvider dateTimeProvider;

    // Scheduler (auto)
    @Scheduled(cron = "0 0 0 * * ?")
    @Transactional
    public void deleteOldNotificationsJob() {
        deleteOldNotifications();
    }

    // Manual call (endpoint will use this)
    @Transactional
    public long deleteOldNotifications() {

        LocalDateTime todayStart = dateTimeProvider.today().atStartOfDay();

        return notificationRepo.deleteByCreatedAtBefore(todayStart);
    }
}

