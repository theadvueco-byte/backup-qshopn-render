package com.synix.uwait_backend.controller;

import com.synix.uwait_backend.dto.PromoCodeHistoryResponse;
import com.synix.uwait_backend.dto.PromoCodeRequest;
import com.synix.uwait_backend.dto.PromoCodeResponse;
import com.synix.uwait_backend.model.PromoKind;
import com.synix.uwait_backend.model.Shop;
import com.synix.uwait_backend.repository.ShopRepository;
import com.synix.uwait_backend.service.PromoCodeService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/owner/promos")
@RequiredArgsConstructor
public class OwnerPromoController {

    private final PromoCodeService promoCodeService;
    private final ShopRepository shopRepo;

    private Shop resolveOwnerShop(Authentication auth) {
        return shopRepo.findByOwner_Email(auth.getName())
                .orElseThrow(() -> new RuntimeException("Shop not found"));
    }

    @GetMapping
    public ResponseEntity<List<PromoCodeResponse>> list(
            @RequestParam(required = false) PromoKind kind,
            Authentication auth
    ) {
        return ResponseEntity.ok(promoCodeService.listOwnerPromos(resolveOwnerShop(auth), kind));
    }

    @GetMapping("/{id}")
    public ResponseEntity<PromoCodeResponse> getOne(
            @PathVariable Long id,
            Authentication auth
    ) {
        return ResponseEntity.ok(promoCodeService.getOwnerPromo(resolveOwnerShop(auth), id));
    }

    @PostMapping
    public ResponseEntity<PromoCodeResponse> create(
            @Valid @RequestBody PromoCodeRequest request,
            Authentication auth
    ) {
        return ResponseEntity.ok(
                promoCodeService.createOwnerPromo(resolveOwnerShop(auth), request, auth.getName())
        );
    }

    @PutMapping("/{id}")
    public ResponseEntity<PromoCodeResponse> update(
            @PathVariable Long id,
            @RequestBody PromoCodeRequest request,
            Authentication auth
    ) {
        return ResponseEntity.ok(
                promoCodeService.updateOwnerPromo(resolveOwnerShop(auth), id, request, auth.getName())
        );
    }

    @PatchMapping("/{id}/toggle")
    public ResponseEntity<PromoCodeResponse> toggle(
            @PathVariable Long id,
            Authentication auth
    ) {
        return ResponseEntity.ok(
                promoCodeService.toggleOwnerPromo(resolveOwnerShop(auth), id, auth.getName())
        );
    }

    @GetMapping("/history")
    public ResponseEntity<List<PromoCodeHistoryResponse>> history(
            @RequestParam(required = false) Long promoId,
            Authentication auth
    ) {
        return ResponseEntity.ok(
                promoCodeService.listOwnerHistory(resolveOwnerShop(auth), promoId)
        );
    }
}

