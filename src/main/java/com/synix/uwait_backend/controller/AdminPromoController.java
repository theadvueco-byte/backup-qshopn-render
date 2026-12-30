package com.synix.uwait_backend.controller;

import com.synix.uwait_backend.dto.PromoCodeHistoryResponse;
import com.synix.uwait_backend.dto.PromoCodeRequest;
import com.synix.uwait_backend.dto.PromoCodeResponse;
import com.synix.uwait_backend.model.PromoKind;
import com.synix.uwait_backend.service.PromoCodeService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/admin/promos")
@RequiredArgsConstructor
public class AdminPromoController {

    private final PromoCodeService promoCodeService;

    @GetMapping
    public ResponseEntity<List<PromoCodeResponse>> list(
            @RequestParam(required = false) PromoKind kind
    ) {
        return ResponseEntity.ok(promoCodeService.listAdminPromos(kind));
    }

    @GetMapping("/{id}")
    public ResponseEntity<PromoCodeResponse> getOne(@PathVariable Long id) {
        return ResponseEntity.ok(promoCodeService.getAdminPromo(id));
    }

    @PostMapping
    public ResponseEntity<PromoCodeResponse> create(
            @Valid @RequestBody PromoCodeRequest request,
            Authentication auth
    ) {
        return ResponseEntity.ok(promoCodeService.createAdminPromo(request, auth.getName()));
    }

    @PutMapping("/{id}")
    public ResponseEntity<PromoCodeResponse> update(
            @PathVariable Long id,
            @RequestBody PromoCodeRequest request,
            Authentication auth
    ) {
        return ResponseEntity.ok(promoCodeService.updateAdminPromo(id, request, auth.getName()));
    }

    @PatchMapping("/{id}/toggle")
    public ResponseEntity<PromoCodeResponse> toggle(
            @PathVariable Long id,
            Authentication auth
    ) {
        return ResponseEntity.ok(promoCodeService.toggleAdminPromo(id, auth.getName()));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<?> delete(@PathVariable Long id) {
        promoCodeService.deleteAdminPromo(id);
        return ResponseEntity.ok(java.util.Map.of("message", "Code deleted permanently"));
    }

    @GetMapping("/history")
    public ResponseEntity<List<PromoCodeHistoryResponse>> history(
            @RequestParam(required = false) Long promoId
    ) {
        return ResponseEntity.ok(promoCodeService.listAdminHistory(promoId));
    }
}

