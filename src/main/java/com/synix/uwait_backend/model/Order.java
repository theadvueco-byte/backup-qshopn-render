package com.synix.uwait_backend.model;

import com.fasterxml.jackson.annotation.JsonBackReference;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Entity
@Table(
        name = "orders",
        indexes = {
                @Index(name = "idx_order_status", columnList = "status"),
                @Index(name = "idx_order_shop", columnList = "shop_id"),
                @Index(name = "idx_order_created", columnList = "createdAt"),
                @Index(name = "idx_order_shop_status_created", columnList = "shop_id, status, createdAt")
        }
)
@Getter
@Setter
public class Order {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "order_number", length = 32, unique = true)
    private String orderNumber;

    @Column(nullable = false, length = 100)
    private String customerName;

    @Column(nullable = false, length = 15)
    private String customerPhone;

    @Column(name = "customer_email", length = 150)
    private String customerEmail;

    @Column(nullable = false, length = 300)
    private String deliveryAddress;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PaymentMode paymentMode;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private OrderStatus status;

    private BigDecimal subTotal;        // sum of items
    private BigDecimal orderDiscount;  // central offer / coupon
    private String couponCode;         // optional

    @Column(length = 32)
    private String giftCardCode;

    @Column(precision = 10, scale = 2)
    private BigDecimal giftCardAmount;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal totalAmount;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal deliveryCharge;

    @Column(name = "payment_screenshot", length = 1000)
    private String paymentScreenshot;

    @Column(name = "payment_screenshot_hash", length = 64)
    private String paymentScreenshotHash;

    @Enumerated(EnumType.STRING)
    @Column(name = "verification_status", length = 30)
    private VerificationStatus verificationStatus;

    @Column(name = "verification_score")
    private Integer verificationScore;

    @Column(name = "verification_notes", length = 500)
    private String verificationNotes;

    @Column(name = "pay_later")
    private Boolean payLater = false;

    @Column(name = "payment_reminder_due_at")
    private LocalDateTime paymentReminderDueAt;

    @Column(name = "payment_reminder_sent_at")
    private LocalDateTime paymentReminderSentAt;

    @Column(name = "payment_reminder_attempts")
    private Integer paymentReminderAttempts = 0;

    @Column(name = "payment_reminder_last_error", length = 500)
    private String paymentReminderLastError;

    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "shop_id", nullable = false)
    private Shop shop;

    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private CancelledBy cancelledBy;

    @Column(length = 300)
    private String cancelReason;

    @Column(name = "return_reason", length = 300)
    private String returnReason;

    @Column(name = "return_requested_at")
    private LocalDateTime returnRequestedAt;

    @Column(name = "returned_at")
    private LocalDateTime returnedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "return_refund_status", length = 30)
    private ReturnRefundStatus returnRefundStatus;

    @Column(name = "return_refund_amount", precision = 10, scale = 2)
    private BigDecimal returnRefundAmount;

    @Column(name = "return_refund_ref", length = 100)
    private String returnRefundRef;

    @Column(name = "return_resolved_at")
    private LocalDateTime returnResolvedAt;

    @OneToMany(
            mappedBy = "order",
            cascade = CascadeType.ALL,
            orphanRemoval = true,
            fetch = FetchType.EAGER
    )
    private List<OrderItem> items;



    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    private LocalDateTime completedAt;

    @Transient
    public String getFormattedOrderNumber() {
        if (this.orderNumber != null && !this.orderNumber.isBlank()) {
            return this.orderNumber;
        }
        LocalDateTime dt = this.createdAt != null ? this.createdAt : LocalDateTime.now();
        long seq = this.id != null ? this.id : 0L;
        return String.format("%04d-%02d-%05d", dt.getYear(), dt.getMonthValue(), seq);
    }

    @PrePersist
    protected void onCreate() {
        this.createdAt = LocalDateTime.now();
    }

    @PreUpdate
    public void onComplete() {
        if (this.status == OrderStatus.COMPLETED && this.completedAt == null) {
            this.completedAt = LocalDateTime.now();
        }
    }

}
