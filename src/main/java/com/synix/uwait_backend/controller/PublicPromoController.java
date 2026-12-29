package com.synix.uwait_backend.controller;

import com.synix.uwait_backend.dto.PromoValidateRequest;
import com.synix.uwait_backend.dto.PromoValidateResponse;
import com.synix.uwait_backend.model.Shop;
import com.synix.uwait_backend.repository.ShopRepository;
import com.synix.uwait_backend.service.PromoCodeService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/public/{shopCode}/promos")
@RequiredArgsConstructor
public class PublicPromoController {

    private final PromoCodeService promoCodeService;
    private final ShopRepository shopRepo;

    private static final int MAX_ATTEMPTS_PER_MINUTE = 20;
    private static final long WINDOW_MS = 60_000L;
    private final java.util.Map<String, java.util.Deque<Long>> rateMap = new java.util.concurrent.ConcurrentHashMap<>();

    private void checkRateLimit(String key) {
        long now = System.currentTimeMillis();
        java.util.Deque<Long> deque = rateMap.computeIfAbsent(key, k -> new java.util.ArrayDeque<>());
        synchronized (deque) {
            while (!deque.isEmpty() && now - deque.peekFirst() > WINDOW_MS) {
                deque.pollFirst();
            }
            if (deque.size() >= MAX_ATTEMPTS_PER_MINUTE) {
                throw new IllegalArgumentException("Too many promo code attempts. Please wait a minute and try again.");
            }
            deque.addLast(now);
        }
    }

    @PostMapping("/validate")
    public ResponseEntity<PromoValidateResponse> validate(
            @PathVariable String shopCode,
            @RequestBody PromoValidateRequest request,
            jakarta.servlet.http.HttpServletRequest httpReq
    ) {
        String ip = httpReq.getRemoteAddr() != null ? httpReq.getRemoteAddr() : "unknown";
        checkRateLimit(shopCode + ":" + ip);

        Shop shop = shopRepo.findByPublicCode(shopCode)
                .orElseThrow(() -> new RuntimeException("Shop not found"));

        return ResponseEntity.ok(
                promoCodeService.validateForShopCheckout(
                        shop,
                        request.getCode(),
                        request.getSubTotal(),
                        request.getCustomerEmail()
                )
        );
    }
}

