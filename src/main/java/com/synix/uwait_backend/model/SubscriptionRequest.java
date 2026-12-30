package com.synix.uwait_backend.model;

import com.fasterxml.jackson.annotation.JsonBackReference;
import com.synix.uwait_backend.model.subscription.SubscriptionPlan;
import jakarta.persistence.*;
import lombok.*;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(
        name = "subscription_request",
        indexes = {
                @Index(name = "idx_sub_req_status_next_check", columnList = "status, nextCheckAt, requestedAt"),
                @Index(name = "idx_sub_req_rzp_order_id", columnList = "razorpayOrderId"),
                @Index(name = "idx_sub_req_rzp_payment_status", columnList = "razorpayPaymentId, status")
        }
)
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@EntityListeners(AuditingEntityListener.class)
public class SubscriptionRequest {

    @Id
    @GeneratedValue
    private Long id;

    @ManyToOne
    @JoinColumn(name = "shop_id")
    @JsonBackReference
    private Shop shop;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private SubscriptionPlan requestedPlan;

    private Double amount;

    @Enumerated(EnumType.STRING)
    private RequestStatus status;

    private String razorpayOrderId;
    private String razorpayPaymentId;
    private String paymentMethod;
    private String failureReason;

    @Builder.Default
    private Integer reconcileAttempts = 0;

    private LocalDateTime nextCheckAt;

    @Builder.Default
    private String currency = "INR";

    private LocalDateTime requestedAt;
    private LocalDateTime approvedAt;

    @PrePersist
    protected void onCreate() {
        this.requestedAt = LocalDateTime.now();
    }

    @PreUpdate
    void onUpdate() {
        approvedAt = LocalDateTime.now();
    }

}
