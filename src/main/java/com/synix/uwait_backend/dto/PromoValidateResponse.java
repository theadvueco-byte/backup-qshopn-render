package com.synix.uwait_backend.dto;

import com.synix.uwait_backend.model.PromoDiscountType;
import com.synix.uwait_backend.model.PromoKind;
import lombok.Builder;
import lombok.Getter;

import java.math.BigDecimal;

@Getter
@Builder
public class PromoValidateResponse {
    private boolean valid;
    private String code;
    private PromoKind kind;
    private PromoDiscountType discountType;
    private BigDecimal discountAmount;
    private BigDecimal remainingBalance;
    private BigDecimal finalPayable;
    private BigDecimal minOrderAmount;
    private String message;
}

