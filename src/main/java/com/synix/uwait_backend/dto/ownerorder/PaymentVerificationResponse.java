package com.synix.uwait_backend.dto.ownerorder;

import com.synix.uwait_backend.model.OrderStatus;
import com.synix.uwait_backend.model.VerificationStatus;
import lombok.AllArgsConstructor;
import lombok.Data;

import java.math.BigDecimal;

@Data
@AllArgsConstructor
public class PaymentVerificationResponse {
    private Long orderId;
    private String paymentMode;
    private String paymentScreenshotUrl;
    private OrderStatus status;
    private BigDecimal totalAmount;
    private VerificationStatus verificationStatus;
    private Integer verificationScore;
    private String verificationNotes;
}
