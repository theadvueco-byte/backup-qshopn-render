package com.synix.uwait_backend.repository;

import com.synix.uwait_backend.model.RazorpayWebhookEvent;
import com.synix.uwait_backend.model.WebhookEventStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface RazorpayWebhookEventRepository extends JpaRepository<RazorpayWebhookEvent, Long> {

    Optional<RazorpayWebhookEvent> findByEventId(String eventId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT e FROM RazorpayWebhookEvent e WHERE e.id = :id")
    Optional<RazorpayWebhookEvent> findByIdForUpdate(@Param("id") Long id);

    @Query("""
        SELECT e FROM RazorpayWebhookEvent e
        WHERE e.attempts < :maxAttempts
          AND (
               e.status = com.synix.uwait_backend.model.WebhookEventStatus.FAILED
            OR (e.status = com.synix.uwait_backend.model.WebhookEventStatus.RECEIVED AND e.receivedAt <= :staleCutoff)
          )
        ORDER BY e.receivedAt ASC
    """)
    List<RazorpayWebhookEvent> findRetryableEvents(
            @Param("maxAttempts") int maxAttempts,
            @Param("staleCutoff") LocalDateTime staleCutoff,
            org.springframework.data.domain.Pageable pageable
    );
}
