package com.synix.uwait_backend.dto;

import com.synix.uwait_backend.model.PromoCode;
import com.synix.uwait_backend.model.PromoDiscountType;
import com.synix.uwait_backend.model.PromoKind;
import com.synix.uwait_backend.model.PromoScope;
import lombok.Builder;
import lombok.Getter;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

@Getter
@Builder
public class PromoCodeResponse {
    private Long id;
    private String code;
    private PromoKind kind;
    private PromoScope scope;
    private UUID shopId;
    private String shopCode;
    private String shopName;
    private PromoDiscountType discountType;
    private BigDecimal discountValue;
    private BigDecimal maxDiscountAmount;
    private BigDecimal minOrderAmount;
    private BigDecimal initialBalance;
    private BigDecimal remainingBalance;
    private Integer usageLimit;
    private Integer perCustomerLimit;
    private Integer usedCount;
    private LocalDateTime startsAt;
    private LocalDateTime expiresAt;
    private Boolean active;
    private String description;
    private String createdByRole;
    private String createdByEmail;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;

    public static PromoCodeResponse from(PromoCode p) {
        return PromoCodeResponse.builder()
                .id(p.getId())
                .code(p.getCode())
                .kind(p.getKind())
                .scope(p.getScope())
                .shopId(p.getShop() != null ? p.getShop().getId() : null)
                .shopCode(p.getShop() != null ? p.getShop().getPublicCode() : null)
                .shopName(p.getShop() != null ? p.getShop().getShopName() : null)
                .discountType(p.getDiscountType())
                .discountValue(p.getDiscountValue())
                .maxDiscountAmount(p.getMaxDiscountAmount())
                .minOrderAmount(p.getMinOrderAmount())
                .initialBalance(p.getInitialBalance())
                .remainingBalance(p.getRemainingBalance())
                .usageLimit(p.getUsageLimit())
                .perCustomerLimit(p.getPerCustomerLimit())
                .usedCount(p.getUsedCount())
                .startsAt(p.getStartsAt())
                .expiresAt(p.getExpiresAt())
                .active(p.getActive())
                .description(p.getDescription())
                .createdByRole(p.getCreatedByRole())
                .createdByEmail(p.getCreatedByEmail())
                .createdAt(p.getCreatedAt())
                .updatedAt(p.getUpdatedAt())
                .build();
    }
}
