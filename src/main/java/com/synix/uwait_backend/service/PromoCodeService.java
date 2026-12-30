package com.synix.uwait_backend.service;

import com.synix.uwait_backend.dto.PromoCodeHistoryResponse;
import com.synix.uwait_backend.dto.PromoCodeRequest;
import com.synix.uwait_backend.dto.PromoCodeResponse;
import com.synix.uwait_backend.dto.PromoValidateResponse;
import com.synix.uwait_backend.model.PromoCode;
import com.synix.uwait_backend.model.PromoKind;
import com.synix.uwait_backend.model.PromoScope;
import com.synix.uwait_backend.model.Shop;

import java.math.BigDecimal;
import java.util.List;

public interface PromoCodeService {

    PromoCodeResponse createAdminPromo(PromoCodeRequest request, String adminEmail);

    PromoCodeResponse createOwnerPromo(Shop shop, PromoCodeRequest request, String ownerEmail);

    PromoCodeResponse updateAdminPromo(Long id, PromoCodeRequest request, String adminEmail);

    PromoCodeResponse updateOwnerPromo(Shop shop, Long id, PromoCodeRequest request, String ownerEmail);

    PromoCodeResponse toggleAdminPromo(Long id, String adminEmail);

    PromoCodeResponse toggleOwnerPromo(Shop shop, Long id, String ownerEmail);

    void deleteAdminPromo(Long id);

    void deleteOwnerPromo(Shop shop, Long id);

    List<PromoCodeResponse> listAdminPromos(PromoKind kind);

    List<PromoCodeResponse> listOwnerPromos(Shop shop, PromoKind kind);

    PromoCodeResponse getAdminPromo(Long id);

    PromoCodeResponse getOwnerPromo(Shop shop, Long id);

    List<PromoCodeHistoryResponse> listAdminHistory(Long promoId);

    List<PromoCodeHistoryResponse> listOwnerHistory(Shop shop, Long promoId);

    PromoValidateResponse validateForShopCheckout(Shop shop, String code, BigDecimal subTotal, String customerEmail);

    PromoValidateResponse validateForSubscription(String code, BigDecimal planAmount, String ownerEmail);

    PromoRedemptionResult redeemForShopOrder(
            Shop shop,
            String code,
            PromoKind expectedKind,
            BigDecimal baseAmount,
            String customerEmail
    );

    void attachOrderToHistory(Long historyId, Long orderId, String orderNumber);

    PromoRedemptionResult redeemForSubscription(
            String code,
            BigDecimal planAmount,
            String ownerEmail,
            Long subscriptionId
    );

    void reverseShopOrderPromos(Shop shop, Long orderId, String orderNumber, String actorEmail);

    record PromoRedemptionResult(PromoCode promoCode, BigDecimal appliedAmount, Long historyId) {}
}

