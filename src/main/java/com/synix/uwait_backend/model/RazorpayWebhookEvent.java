package com.synix.uwait_backend.model;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

@Entity
@Table(name = "razorpay_webhook_events")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RazorpayWebhookEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 128)
    private String eventId;

    @Column(length = 64)
    private String eventType;

    @Column(length = 128)
    private String targetRef;

    @Column(length = 128)
    private String paymentId;

    @Column(columnDefinition = "TEXT")
    private String payload;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private WebhookEventStatus status;

    @Builder.Default
    private int attempts = 0;

    @Column(columnDefinition = "TEXT")
    private String lastError;

    private LocalDateTime receivedAt;
    private LocalDateTime processedAt;
}

