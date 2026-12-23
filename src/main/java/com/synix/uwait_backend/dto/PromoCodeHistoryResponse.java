package com.synix.uwait_backend.dto;

import com.synix.uwait_backend.model.PromoCodeHistory;
import com.synix.uwait_backend.model.PromoHistoryAction;
import com.synix.uwait_backend.model.PromoKind;
import com.synix.uwait_backend.model.PromoScope;
import lombok.Builder;
import lombok.Getter;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Getter
@Builder
public class PromoCodeHistoryResponse {
    private Long id;
    private Long promoCodeId;
    private String code;
    private PromoKind kind;
    private PromoScope scope;
    private String shopCode;
    private PromoHistoryAction action;
    private String actorRole;
    private String actorEmail;
    private Long orderId;
    private String orderNumber;
    private Long subscriptionId;
    private BigDecimal amountApplied;
    private BigDecimal balanceAfter;
    private String notes;
    private LocalDateTime createdAt;

    public static PromoCodeHistoryResponse from(PromoCodeHistory h) {
        return PromoCodeHistoryResponse.builder()
                .id(h.getId())
                .promoCodeId(h.getPromoCode().getId())
                .code(h.getPromoCode().getCode())
                .kind(h.getPromoCode().getKind())
                .scope(h.getPromoCode().getScope())
                .shopCode(h.getShop() != null ? h.getShop().getPublicCode() : null)
                .action(h.getAction())
                .actorRole(h.getActorRole())
                .actorEmail(h.getActorEmail())
                .orderId(h.getOrderId())
                .orderNumber(h.getOrderNumber())
                .subscriptionId(h.getSubscriptionId())
                .amountApplied(h.getAmountApplied())
                .balanceAfter(h.getBalanceAfter())
                .notes(h.getNotes())
                .createdAt(h.getCreatedAt())
                .build();
    }
}

