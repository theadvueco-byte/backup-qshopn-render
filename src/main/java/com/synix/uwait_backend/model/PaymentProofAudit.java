package com.synix.uwait_backend.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(
        name = "payment_proof_audits",
        indexes = {
                @Index(name = "idx_ppa_flow", columnList = "flow"),
                @Index(name = "idx_ppa_status", columnList = "status"),
                @Index(name = "idx_ppa_shop", columnList = "shopId"),
                @Index(name = "idx_ppa_hash", columnList = "imageHash")
        }
)
@Getter
@Setter
public class PaymentProofAudit {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PaymentProofFlow flow;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private VerificationStatus status;

    private UUID shopId;
    private String shopName;
    private Long orderId;

    @Column(precision = 10, scale = 2)
    private BigDecimal expectedAmount;

    @Column(length = 64)
    private String imageHash;

    @Column(length = 64)
    private String utrNumber;

    private Integer score;

    @Column(length = 500)
    private String notes;

    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        this.createdAt = LocalDateTime.now();
    }
}

