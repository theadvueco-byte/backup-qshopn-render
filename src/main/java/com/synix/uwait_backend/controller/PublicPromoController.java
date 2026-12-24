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

    @PostMapping("/validate")
    public ResponseEntity<PromoValidateResponse> validate(
            @PathVariable String shopCode,
            @RequestBody PromoValidateRequest request
    ) {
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

