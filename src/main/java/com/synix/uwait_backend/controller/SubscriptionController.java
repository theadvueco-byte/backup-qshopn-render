package com.synix.uwait_backend.controller;

import com.synix.uwait_backend.config.PlanConfig;
import com.synix.uwait_backend.config.PlanFeatureConfig;
import java.util.List;
import java.util.Map;
import com.synix.uwait_backend.dto.SubscriptionFeatureResponse;
import com.synix.uwait_backend.model.Shop;
import com.synix.uwait_backend.model.User;
import com.synix.uwait_backend.model.subscription.Subscription;
import com.synix.uwait_backend.repository.ShopRepository;
import com.synix.uwait_backend.repository.SubscriptionRepository;
import com.synix.uwait_backend.service.ShopAuthorizationService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class SubscriptionController {

    private final SubscriptionRepository subscriptionRepo;
    private final ShopRepository shopRepo;
    private final ShopAuthorizationService shopAuthorizationService;
    private final PlanFeatureConfig planFeatureConfig;
    private final PlanConfig planConfig;

    @GetMapping("/subscription/plans")
    public List<Map<String, Object>> getPlanCatalog() {
        return planConfig.getPlanCatalog();
    }

    @GetMapping("/subscription/features")
    public SubscriptionFeatureResponse getAllowedFeatures(
            Authentication auth
    ) {
        Shop shop = shopAuthorizationService.requireOwnedShop(auth);

        Subscription sub = subscriptionRepo.findByShop(shop)
                .orElseThrow(() -> new RuntimeException("Subscription not found"));

        return new SubscriptionFeatureResponse(
                planFeatureConfig.featuresFor(sub.getPlan())
        );
    }

    @GetMapping("/public/{shopCode}/features")
    public SubscriptionFeatureResponse getAllowedFeaturesForPublicShop(
            @PathVariable String shopCode
    ) {
        Shop shop = shopRepo.findByPublicCode(shopCode)
                .orElseThrow(() -> new RuntimeException("Shop not found"));

        Subscription sub = subscriptionRepo.findByShop(shop)
                .orElseThrow(() -> new RuntimeException("Subscription not found"));

        return new SubscriptionFeatureResponse(
                planFeatureConfig.featuresFor(sub.getPlan())
        );
    }

}
