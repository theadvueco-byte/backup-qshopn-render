package com.synix.uwait_backend.dto;

import com.synix.uwait_backend.model.PromoDiscountType;
import com.synix.uwait_backend.model.PromoKind;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Getter
@Setter
public class PromoCodeRequest {
    private String code;

    @NotNull(message = "Promo kind is required")
    private PromoKind kind;

    private PromoDiscountType discountType;

    private BigDecimal discountValue;

    private BigDecimal maxDiscountAmount;

    private BigDecimal minOrderAmount;

    private BigDecimal initialBalance;

    private Integer usageLimit;

    private Integer perCustomerLimit;

    private LocalDateTime startsAt;

    private LocalDateTime expiresAt;

    private Boolean active = true;

    private String description;
}

