package com.synix.uwait_backend.service;

import com.synix.uwait_backend.dto.PromoCodeHistoryResponse;
import com.synix.uwait_backend.dto.PromoCodeRequest;
import com.synix.uwait_backend.dto.PromoCodeResponse;
import com.synix.uwait_backend.dto.PromoValidateResponse;
import com.synix.uwait_backend.model.*;
import com.synix.uwait_backend.repository.PromoCodeHistoryRepository;
import com.synix.uwait_backend.repository.PromoCodeRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class PromoCodeServiceImpl implements PromoCodeService {

    private static final String CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final PromoCodeRepository promoRepo;
    private final PromoCodeHistoryRepository historyRepo;

    @Override
    @Transactional
    public PromoCodeResponse createAdminPromo(PromoCodeRequest request, String adminEmail) {
        return createPromoInternal(null, PromoScope.ADMIN_PLATFORM, request, "ADMIN", adminEmail);
    }

    @Override
    @Transactional
    public PromoCodeResponse createOwnerPromo(Shop shop, PromoCodeRequest request, String ownerEmail) {
        return createPromoInternal(shop, PromoScope.SHOP_STOREFRONT, request, "OWNER", ownerEmail);
    }

    private PromoCodeResponse createPromoInternal(
            Shop shop,
            PromoScope scope,
            PromoCodeRequest request,
            String actorRole,
            String actorEmail
    ) {
        String normalizedCode = normalizeOrGenerateCode(request.getCode(), request.getKind());

        boolean exists = scope == PromoScope.ADMIN_PLATFORM
                ? promoRepo.existsByCodeIgnoreCaseAndScopeAndShopIsNull(normalizedCode, scope)
                : promoRepo.existsByCodeIgnoreCaseAndScopeAndShop(normalizedCode, scope, shop);

        if (exists) {
            throw new IllegalArgumentException("Promo or gift card code already exists: " + normalizedCode);
        }

        PromoDiscountType discountType = resolveDiscountType(request);
        validatePromoValues(request.getKind(), discountType, request);

        BigDecimal initialBal = request.getKind() == PromoKind.GIFT_CARD
                ? request.getInitialBalance()
                : null;

        boolean active = request.getActive() == null || request.getActive();

        PromoCode promo = PromoCode.builder()
                .code(normalizedCode)
                .kind(request.getKind())
                .scope(scope)
                .shop(shop)
                .discountType(discountType)
                .discountValue(request.getKind() == PromoKind.GIFT_CARD ? initialBal : request.getDiscountValue())
                .maxDiscountAmount(request.getMaxDiscountAmount())
                .minOrderAmount(request.getMinOrderAmount())
                .initialBalance(initialBal)
                .remainingBalance(initialBal)
                .usageLimit(request.getUsageLimit())
                .perCustomerLimit(request.getPerCustomerLimit())
                .usedCount(0)
                .startsAt(request.getStartsAt())
                .expiresAt(request.getExpiresAt())
                .active(active)
                .description(request.getDescription())
                .createdByRole(actorRole)
                .createdByEmail(actorEmail)
                .build();

        PromoCode saved = promoRepo.save(promo);

        logHistory(
                saved,
                PromoHistoryAction.CREATED,
                actorRole,
                actorEmail,
                null,
                null,
                null,
                null,
                saved.getRemainingBalance(),
                "Created " + saved.getKind().name() + " " + saved.getCode()
        );

        if (active) {
            logHistory(
                    saved,
                    PromoHistoryAction.ACTIVATED,
                    actorRole,
                    actorEmail,
                    null,
                    null,
                    null,
                    null,
                    saved.getRemainingBalance(),
                    "Activated on creation"
            );
        }

        return PromoCodeResponse.from(saved);
    }

    @Override
    @Transactional
    public PromoCodeResponse updateAdminPromo(Long id, PromoCodeRequest request, String adminEmail) {
        PromoCode promo = promoRepo.findById(id)
                .filter(p -> p.getScope() == PromoScope.ADMIN_PLATFORM)
                .orElseThrow(() -> new IllegalArgumentException("Admin promo not found"));
        return updatePromoInternal(promo, request, "ADMIN", adminEmail);
    }

    @Override
    @Transactional
    public PromoCodeResponse updateOwnerPromo(Shop shop, Long id, PromoCodeRequest request, String ownerEmail) {
        PromoCode promo = promoRepo.findById(id)
                .filter(p -> p.getScope() == PromoScope.SHOP_STOREFRONT
                        && p.getShop() != null
                        && p.getShop().getId().equals(shop.getId()))
                .orElseThrow(() -> new IllegalArgumentException("Shop promo not found"));
        return updatePromoInternal(promo, request, "OWNER", ownerEmail);
    }

    private PromoCodeResponse updatePromoInternal(
            PromoCode promo,
            PromoCodeRequest request,
            String actorRole,
            String actorEmail
    ) {
        if (request.getDescription() != null) {
            promo.setDescription(request.getDescription());
        }
        if (request.getMinOrderAmount() != null) {
            promo.setMinOrderAmount(request.getMinOrderAmount());
        }
        if (request.getMaxDiscountAmount() != null) {
            promo.setMaxDiscountAmount(request.getMaxDiscountAmount());
        }
        if (request.getUsageLimit() != null) {
            promo.setUsageLimit(request.getUsageLimit());
        }
        if (request.getPerCustomerLimit() != null) {
            promo.setPerCustomerLimit(request.getPerCustomerLimit());
        }
        if (request.getStartsAt() != null) {
            promo.setStartsAt(request.getStartsAt());
        }
        if (request.getExpiresAt() != null) {
            promo.setExpiresAt(request.getExpiresAt());
        }
        validateDatesAndLimits(promo.getStartsAt(), promo.getExpiresAt(), promo.getUsageLimit(), promo.getPerCustomerLimit());
        if (promo.getKind() == PromoKind.COUPON && request.getDiscountValue() != null) {
            if (request.getDiscountValue().compareTo(BigDecimal.ZERO) <= 0) {
                throw new IllegalArgumentException("Discount value must be greater than 0");
            }
            promo.setDiscountValue(request.getDiscountValue());
        }
        if (request.getActive() != null && !request.getActive().equals(promo.getActive())) {
            promo.setActive(request.getActive());
            logHistory(
                    promo,
                    Boolean.TRUE.equals(request.getActive())
                            ? PromoHistoryAction.ACTIVATED
                            : PromoHistoryAction.DEACTIVATED,
                    actorRole,
                    actorEmail,
                    null,
                    null,
                    null,
                    null,
                    promo.getRemainingBalance(),
                    "Status updated"
            );
        }

        PromoCode saved = promoRepo.save(promo);
        logHistory(
                saved,
                PromoHistoryAction.UPDATED,
                actorRole,
                actorEmail,
                null,
                null,
                null,
                null,
                saved.getRemainingBalance(),
                "Updated code settings"
        );
        return PromoCodeResponse.from(saved);
    }

    @Override
    @Transactional
    public PromoCodeResponse toggleAdminPromo(Long id, String adminEmail) {
        PromoCode promo = promoRepo.findById(id)
                .filter(p -> p.getScope() == PromoScope.ADMIN_PLATFORM)
                .orElseThrow(() -> new IllegalArgumentException("Admin promo not found"));
        return toggleInternal(promo, "ADMIN", adminEmail);
    }

    @Override
    @Transactional
    public PromoCodeResponse toggleOwnerPromo(Shop shop, Long id, String ownerEmail) {
        PromoCode promo = promoRepo.findById(id)
                .filter(p -> p.getScope() == PromoScope.SHOP_STOREFRONT
                        && p.getShop() != null
                        && p.getShop().getId().equals(shop.getId()))
                .orElseThrow(() -> new IllegalArgumentException("Shop promo not found"));
        return toggleInternal(promo, "OWNER", ownerEmail);
    }

    @Override
    @Transactional
    public void deleteAdminPromo(Long id) {
        PromoCode promo = promoRepo.findById(id)
                .filter(p -> p.getScope() == PromoScope.ADMIN_PLATFORM)
                .orElseThrow(() -> new IllegalArgumentException("Admin promo not found"));
        historyRepo.deleteByPromoCode(promo);
        promoRepo.delete(promo);
    }

    @Override
    @Transactional
    public void deleteOwnerPromo(Shop shop, Long id) {
        PromoCode promo = promoRepo.findById(id)
                .filter(p -> p.getScope() == PromoScope.SHOP_STOREFRONT
                        && p.getShop() != null
                        && p.getShop().getId().equals(shop.getId()))
                .orElseThrow(() -> new IllegalArgumentException("Shop promo not found"));
        historyRepo.deleteByPromoCode(promo);
        promoRepo.delete(promo);
    }

    private PromoCodeResponse toggleInternal(PromoCode promo, String actorRole, String actorEmail) {
        boolean next = !Boolean.TRUE.equals(promo.getActive());
        promo.setActive(next);
        PromoCode saved = promoRepo.save(promo);
        logHistory(
                saved,
                next ? PromoHistoryAction.ACTIVATED : PromoHistoryAction.DEACTIVATED,
                actorRole,
                actorEmail,
                null,
                null,
                null,
                null,
                saved.getRemainingBalance(),
                next ? "Activated code" : "Deactivated code"
        );
        return PromoCodeResponse.from(saved);
    }

    @Override
    public List<PromoCodeResponse> listAdminPromos(PromoKind kind) {
        List<PromoCode> list = kind == null
                ? promoRepo.findByScopeOrderByCreatedAtDesc(PromoScope.ADMIN_PLATFORM)
                : promoRepo.findByScopeAndKindOrderByCreatedAtDesc(PromoScope.ADMIN_PLATFORM, kind);
        return list.stream().map(PromoCodeResponse::from).toList();
    }

    @Override
    public List<PromoCodeResponse> listOwnerPromos(Shop shop, PromoKind kind) {
        List<PromoCode> list = kind == null
                ? promoRepo.findByShopOrderByCreatedAtDesc(shop)
                : promoRepo.findByShopAndKindOrderByCreatedAtDesc(shop, kind);
        return list.stream().map(PromoCodeResponse::from).toList();
    }

    @Override
    public PromoCodeResponse getAdminPromo(Long id) {
        PromoCode promo = promoRepo.findById(id)
                .filter(p -> p.getScope() == PromoScope.ADMIN_PLATFORM)
                .orElseThrow(() -> new IllegalArgumentException("Admin promo not found"));
        return PromoCodeResponse.from(promo);
    }

    @Override
    public PromoCodeResponse getOwnerPromo(Shop shop, Long id) {
        PromoCode promo = promoRepo.findById(id)
                .filter(p -> p.getScope() == PromoScope.SHOP_STOREFRONT
                        && p.getShop() != null
                        && p.getShop().getId().equals(shop.getId()))
                .orElseThrow(() -> new IllegalArgumentException("Shop promo not found"));
        return PromoCodeResponse.from(promo);
    }

    @Override
    public List<PromoCodeHistoryResponse> listAdminHistory(Long promoId) {
        if (promoId != null) {
            PromoCode promo = promoRepo.findById(promoId)
                    .filter(p -> p.getScope() == PromoScope.ADMIN_PLATFORM)
                    .orElseThrow(() -> new IllegalArgumentException("Admin promo not found"));
            return historyRepo.findByPromoCodeOrderByCreatedAtDesc(promo)
                    .stream().map(PromoCodeHistoryResponse::from).toList();
        }
        return historyRepo.findAllByScope(PromoScope.ADMIN_PLATFORM)
                .stream().map(PromoCodeHistoryResponse::from).toList();
    }

    @Override
    public List<PromoCodeHistoryResponse> listOwnerHistory(Shop shop, Long promoId) {
        if (promoId != null) {
            PromoCode promo = promoRepo.findById(promoId)
                    .filter(p -> p.getShop() != null && p.getShop().getId().equals(shop.getId()))
                    .orElseThrow(() -> new IllegalArgumentException("Shop promo not found"));
            return historyRepo.findByPromoCodeOrderByCreatedAtDesc(promo)
                    .stream().map(PromoCodeHistoryResponse::from).toList();
        }
        return historyRepo.findByShopOrderByCreatedAtDesc(shop)
                .stream().map(PromoCodeHistoryResponse::from).toList();
    }

    @Override
    public PromoValidateResponse validateForShopCheckout(
            Shop shop,
            String code,
            BigDecimal subTotal,
            String customerEmail
    ) {
        if (code == null || code.isBlank()) {
            throw new IllegalArgumentException("Please enter a promo or gift card code");
        }
        PromoCode promo = promoRepo
                .findByCodeIgnoreCaseAndScopeAndShop(code.trim().toUpperCase(), PromoScope.SHOP_STOREFRONT, shop)
                .orElseThrow(() -> new IllegalArgumentException("Invalid promo or gift card code"));

        BigDecimal safeSubTotal = subTotal != null ? subTotal : BigDecimal.ZERO;
        validateEligibility(promo, safeSubTotal, customerEmail);
        BigDecimal discount = computeDiscount(promo, safeSubTotal);

        return PromoValidateResponse.builder()
                .valid(true)
                .code(promo.getCode())
                .kind(promo.getKind())
                .discountType(promo.getDiscountType())
                .discountAmount(discount)
                .remainingBalance(promo.getRemainingBalance())
                .finalPayable(safeSubTotal.subtract(discount).max(BigDecimal.ZERO))
                .minOrderAmount(promo.getMinOrderAmount())
                .message(promo.getKind() == PromoKind.GIFT_CARD
                        ? "Gift card applied (-₹" + discount + ")"
                        : "Promo code applied (-₹" + discount + ")")
                .build();
    }

    @Override
    public PromoValidateResponse validateForSubscription(
            String code,
            BigDecimal planAmount,
            String ownerEmail
    ) {
        if (code == null || code.isBlank()) {
            throw new IllegalArgumentException("Please enter a promo or gift card code");
        }
        PromoCode promo = promoRepo
                .findByCodeIgnoreCaseAndScopeAndShopIsNull(code.trim().toUpperCase(), PromoScope.ADMIN_PLATFORM)
                .orElseThrow(() -> new IllegalArgumentException("Invalid platform promo or gift card code"));

        BigDecimal safeAmount = planAmount != null ? planAmount : BigDecimal.ZERO;
        validateEligibility(promo, safeAmount, ownerEmail);
        BigDecimal discount = computeDiscount(promo, safeAmount);

        return PromoValidateResponse.builder()
                .valid(true)
                .code(promo.getCode())
                .kind(promo.getKind())
                .discountType(promo.getDiscountType())
                .discountAmount(discount)
                .remainingBalance(promo.getRemainingBalance())
                .finalPayable(safeAmount.subtract(discount).max(BigDecimal.ZERO))
                .message("Code applied (-₹" + discount + ")")
                .build();
    }

    @Override
    @Transactional
    public PromoRedemptionResult redeemForShopOrder(
            Shop shop,
            String code,
            PromoKind expectedKind,
            BigDecimal baseAmount,
            String customerEmail
    ) {
        PromoCode promo = promoRepo
                .findByCodeIgnoreCaseAndScopeAndShop(code.trim().toUpperCase(), PromoScope.SHOP_STOREFRONT, shop)
                .orElseThrow(() -> new IllegalArgumentException("Invalid code: " + code));

        if (expectedKind != null && promo.getKind() != expectedKind) {
            throw new IllegalArgumentException(
                    expectedKind == PromoKind.GIFT_CARD
                            ? code + " is not a gift card"
                            : code + " is not a coupon code"
            );
        }

        validateEligibility(promo, baseAmount, customerEmail);
        BigDecimal applied = computeDiscount(promo, baseAmount);

        promo.setUsedCount((promo.getUsedCount() == null ? 0 : promo.getUsedCount()) + 1);
        if (promo.getKind() == PromoKind.GIFT_CARD) {
            BigDecimal nextBal = promo.getRemainingBalance().subtract(applied).max(BigDecimal.ZERO);
            promo.setRemainingBalance(nextBal);
            if (nextBal.compareTo(BigDecimal.ZERO) == 0) {
                promo.setActive(false);
            }
        }
        PromoCode saved = promoRepo.save(promo);

        PromoCodeHistory hist = logHistory(
                saved,
                PromoHistoryAction.REDEEMED,
                "CUSTOMER",
                customerEmail,
                null,
                null,
                null,
                applied,
                saved.getRemainingBalance(),
                "Redeemed on storefront order"
        );

        return new PromoRedemptionResult(saved, applied, hist.getId());
    }

    @Override
    @Transactional
    public void attachOrderToHistory(Long historyId, Long orderId, String orderNumber) {
        if (historyId == null) return;
        historyRepo.findById(historyId).ifPresent(h -> {
            h.setOrderId(orderId);
            h.setOrderNumber(orderNumber);
            h.setNotes("Redeemed on order " + (orderNumber != null ? orderNumber : "#" + orderId));
            historyRepo.save(h);
        });
    }

    @Override
    @Transactional
    public PromoRedemptionResult redeemForSubscription(
            String code,
            BigDecimal planAmount,
            String ownerEmail,
            Long subscriptionId
    ) {
        PromoCode promo = promoRepo
                .findByCodeIgnoreCaseAndScopeAndShopIsNull(code.trim().toUpperCase(), PromoScope.ADMIN_PLATFORM)
                .orElseThrow(() -> new IllegalArgumentException("Invalid platform promo or gift card code"));

        validateEligibility(promo, planAmount, ownerEmail);
        BigDecimal applied = computeDiscount(promo, planAmount);

        promo.setUsedCount((promo.getUsedCount() == null ? 0 : promo.getUsedCount()) + 1);
        if (promo.getKind() == PromoKind.GIFT_CARD) {
            BigDecimal nextBal = promo.getRemainingBalance().subtract(applied).max(BigDecimal.ZERO);
            promo.setRemainingBalance(nextBal);
            if (nextBal.compareTo(BigDecimal.ZERO) == 0) {
                promo.setActive(false);
            }
        }
        PromoCode saved = promoRepo.save(promo);

        PromoCodeHistory hist = logHistory(
                saved,
                PromoHistoryAction.REDEEMED,
                "OWNER",
                ownerEmail,
                null,
                null,
                subscriptionId,
                applied,
                saved.getRemainingBalance(),
                "Redeemed on subscription upgrade"
        );

        return new PromoRedemptionResult(saved, applied, hist.getId());
    }

    private void validateEligibility(PromoCode promo, BigDecimal amount, String actorEmail) {
        if (!Boolean.TRUE.equals(promo.getActive())) {
            throw new IllegalArgumentException("This code is currently inactive");
        }
        LocalDateTime now = LocalDateTime.now();
        if (promo.getStartsAt() != null && now.isBefore(promo.getStartsAt())) {
            throw new IllegalArgumentException("This code is not active yet");
        }
        if (promo.getExpiresAt() != null && now.isAfter(promo.getExpiresAt())) {
            throw new IllegalArgumentException("This code has expired");
        }
        if (promo.getUsageLimit() != null && promo.getUsedCount() != null
                && promo.getUsedCount() >= promo.getUsageLimit()) {
            throw new IllegalArgumentException("Usage limit reached for this code");
        }
        if (promo.getPerCustomerLimit() != null && actorEmail != null && !actorEmail.isBlank()) {
            long usedByCustomer = historyRepo.countByPromoCodeAndActionAndActorEmailIgnoreCase(
                    promo,
                    PromoHistoryAction.REDEEMED,
                    actorEmail.trim()
            );
            if (usedByCustomer >= promo.getPerCustomerLimit()) {
                throw new IllegalArgumentException("You have already reached the usage limit for this code");
            }
        }
        if (promo.getMinOrderAmount() != null && amount.compareTo(promo.getMinOrderAmount()) < 0) {
            throw new IllegalArgumentException(
                    "Minimum order amount of ₹" + promo.getMinOrderAmount() + " required for this code"
            );
        }
        if (promo.getKind() == PromoKind.GIFT_CARD) {
            if (promo.getRemainingBalance() == null || promo.getRemainingBalance().compareTo(BigDecimal.ZERO) <= 0) {
                throw new IllegalArgumentException("Gift card balance is exhausted");
            }
        }
    }

    private BigDecimal computeDiscount(PromoCode promo, BigDecimal baseAmount) {
        if (baseAmount == null || baseAmount.compareTo(BigDecimal.ZERO) <= 0) {
            return BigDecimal.ZERO;
        }
        BigDecimal discount;
        if (promo.getKind() == PromoKind.GIFT_CARD || promo.getDiscountType() == PromoDiscountType.GIFT_BALANCE) {
            discount = promo.getRemainingBalance() != null ? promo.getRemainingBalance() : BigDecimal.ZERO;
        } else if (promo.getDiscountType() == PromoDiscountType.PERCENTAGE) {
            BigDecimal pct = promo.getDiscountValue() != null ? promo.getDiscountValue() : BigDecimal.ZERO;
            discount = baseAmount.multiply(pct)
                    .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
            if (promo.getMaxDiscountAmount() != null && promo.getMaxDiscountAmount().compareTo(BigDecimal.ZERO) > 0) {
                discount = discount.min(promo.getMaxDiscountAmount());
            }
        } else {
            discount = promo.getDiscountValue() != null ? promo.getDiscountValue() : BigDecimal.ZERO;
        }
        return discount.min(baseAmount).max(BigDecimal.ZERO);
    }

    private PromoDiscountType resolveDiscountType(PromoCodeRequest request) {
        if (request.getKind() == PromoKind.GIFT_CARD) {
            return PromoDiscountType.GIFT_BALANCE;
        }
        return request.getDiscountType() != null ? request.getDiscountType() : PromoDiscountType.PERCENTAGE;
    }

    @Override
    @Transactional
    public void reverseShopOrderPromos(Shop shop, Long orderId, String orderNumber, String actorEmail) {
        if (orderId == null) return;
        List<PromoCodeHistory> redeemedList = historyRepo.findByOrderIdAndAction(orderId, PromoHistoryAction.REDEEMED);
        if (redeemedList.isEmpty()) return;

        List<PromoCodeHistory> alreadyReversed = historyRepo.findByOrderIdAndAction(orderId, PromoHistoryAction.REVERSED);
        java.util.Set<Long> reversedPromoIds = alreadyReversed.stream()
                .map(h -> h.getPromoCode().getId())
                .collect(java.util.stream.Collectors.toSet());

        for (PromoCodeHistory hist : redeemedList) {
            PromoCode promo = hist.getPromoCode();
            if (promo == null || reversedPromoIds.contains(promo.getId())) {
                continue;
            }
            if (promo.getUsedCount() != null && promo.getUsedCount() > 0) {
                promo.setUsedCount(promo.getUsedCount() - 1);
            }
            if (promo.getKind() == PromoKind.GIFT_CARD && hist.getAmountApplied() != null) {
                BigDecimal currentBal = promo.getRemainingBalance() != null ? promo.getRemainingBalance() : BigDecimal.ZERO;
                BigDecimal restored = currentBal.add(hist.getAmountApplied());
                if (promo.getInitialBalance() != null) {
                    restored = restored.min(promo.getInitialBalance());
                }
                promo.setRemainingBalance(restored);
                if (restored.compareTo(BigDecimal.ZERO) > 0) {
                    promo.setActive(true);
                }
            }
            PromoCode saved = promoRepo.save(promo);
            logHistory(
                    saved,
                    PromoHistoryAction.REVERSED,
                    "SYSTEM",
                    actorEmail,
                    orderId,
                    orderNumber,
                    null,
                    hist.getAmountApplied(),
                    saved.getRemainingBalance(),
                    "Reversed on order cancellation/refund"
            );
        }
    }

    private void validateDatesAndLimits(
            LocalDateTime startsAt,
            LocalDateTime expiresAt,
            Integer usageLimit,
            Integer perCustomerLimit
    ) {
        if (startsAt != null && expiresAt != null && !expiresAt.isAfter(startsAt)) {
            throw new IllegalArgumentException("End date must be after start date");
        }
        if (expiresAt != null && expiresAt.isBefore(LocalDateTime.now())) {
            throw new IllegalArgumentException("End date cannot be in the past");
        }
        if (usageLimit != null && usageLimit <= 0) {
            throw new IllegalArgumentException("Usage limit must be at least 1");
        }
        if (perCustomerLimit != null && perCustomerLimit <= 0) {
            throw new IllegalArgumentException("Per-customer limit must be at least 1");
        }
    }

    private void validatePromoValues(PromoKind kind, PromoDiscountType discountType, PromoCodeRequest request) {
        validateDatesAndLimits(
                request.getStartsAt(),
                request.getExpiresAt(),
                request.getUsageLimit(),
                request.getPerCustomerLimit()
        );
        if (kind == PromoKind.GIFT_CARD) {
            if (request.getInitialBalance() == null || request.getInitialBalance().compareTo(BigDecimal.ZERO) <= 0) {
                throw new IllegalArgumentException("Gift card balance must be greater than 0");
            }
            return;
        }
        if (request.getDiscountValue() == null || request.getDiscountValue().compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Discount value must be greater than 0");
        }
        if (discountType == PromoDiscountType.PERCENTAGE
                && request.getDiscountValue().compareTo(BigDecimal.valueOf(100)) > 0) {
            throw new IllegalArgumentException("Percentage discount cannot exceed 100%");
        }
    }

    private String normalizeOrGenerateCode(String rawCode, PromoKind kind) {
        if (rawCode != null && !rawCode.isBlank()) {
            String trimmed = rawCode.trim().toUpperCase();
            if (!trimmed.matches("^[A-Z0-9_-]{3,32}$")) {
                throw new IllegalArgumentException("Code must be 3-32 characters using only letters, numbers, hyphens, or underscores");
            }
            return trimmed;
        }
        if (kind == PromoKind.GIFT_CARD) {
            return "GIFT-" + randomChars(4) + "-" + randomChars(4);
        }
        return "PROMO-" + randomChars(6);
    }

    private String randomChars(int len) {
        StringBuilder sb = new StringBuilder(len);
        for (int i = 0; i < len; i++) {
            sb.append(CODE_CHARS.charAt(RANDOM.nextInt(CODE_CHARS.length())));
        }
        return sb.toString();
    }

    private PromoCodeHistory logHistory(
            PromoCode promo,
            PromoHistoryAction action,
            String actorRole,
            String actorEmail,
            Long orderId,
            String orderNumber,
            Long subscriptionId,
            BigDecimal amountApplied,
            BigDecimal balanceAfter,
            String notes
    ) {
        PromoCodeHistory history = PromoCodeHistory.builder()
                .promoCode(promo)
                .shop(promo.getShop())
                .action(action)
                .actorRole(actorRole)
                .actorEmail(actorEmail)
                .orderId(orderId)
                .orderNumber(orderNumber)
                .subscriptionId(subscriptionId)
                .amountApplied(amountApplied)
                .balanceAfter(balanceAfter)
                .notes(notes)
                .build();
        return historyRepo.save(history);
    }
}

