package com.synix.uwait_backend.model;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(
        name = "promo_code_history",
        indexes = {
                @Index(name = "idx_promo_hist_promo", columnList = "promo_code_id"),
                @Index(name = "idx_promo_hist_shop", columnList = "shop_id"),
                @Index(name = "idx_promo_hist_created", columnList = "created_at")
        }
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PromoCodeHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "promo_code_id", nullable = false)
    private PromoCode promoCode;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "shop_id")
    private Shop shop;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PromoHistoryAction action;

    @Column(length = 20)
    private String actorRole;

    @Column(length = 150)
    private String actorEmail;

    private Long orderId;

    @Column(length = 32)
    private String orderNumber;

    private Long subscriptionId;

    @Column(precision = 10, scale = 2)
    private BigDecimal amountApplied;

    @Column(precision = 10, scale = 2)
    private BigDecimal balanceAfter;

    @Column(length = 300)
    private String notes;

    @Column(nullable = false)
    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        if (createdAt == null) {
            createdAt = LocalDateTime.now();
        }
    }
}

