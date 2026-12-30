package com.synix.uwait_backend.config;

import com.synix.uwait_backend.model.subscription.Subscription;
import com.synix.uwait_backend.model.subscription.SubscriptionPlan;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

@Component
public class PlanConfig {

    @Value("${app.subscription.price.retail:199}")
    private double retailPrice;

    @Value("${app.subscription.price.growth:299}")
    private double growthPrice;

    @Value("${app.subscription.price.business:1749}")
    private double businessPrice;

    /* ================= PLAN AMOUNTS ================= */
    public double getPlanAmount(SubscriptionPlan plan) {
        return switch (plan) {
            case RETAIL -> retailPrice;
            case GROWTH -> growthPrice;
            case BUSINESS -> businessPrice;
            case FREE_TRIAL -> 0;
        };
    }

    /** Centralized plan catalog consumed by the Subscription UI so limits & prices never drift. */
    public List<Map<String, Object>> getPlanCatalog() {
        return List.of(
                Map.of(
                        "id", "free",
                        "name", "FREE",
                        "price", 0,
                        "cycle", "30 Days",
                        "recommended", false,
                        "limits", Map.of(
                                "products", 5,
                                "categories", 3,
                                "ordersPerMonth", 50,
                                "imagesPerProduct", 1
                        )
                ),
                Map.of(
                        "id", "retail",
                        "name", "RETAIL",
                        "price", retailPrice,
                        "cycle", "1 Month",
                        "recommended", false,
                        "limits", Map.of(
                                "products", 30,
                                "categories", 10,
                                "ordersPerMonth", 100,
                                "imagesPerProduct", 3
                        )
                ),
                Map.of(
                        "id", "growth",
                        "name", "GROWTH",
                        "price", growthPrice,
                        "cycle", "1 Month",
                        "recommended", true,
                        "limits", Map.of(
                                "products", 50,
                                "categories", 25,
                                "ordersPerMonth", 500,
                                "imagesPerProduct", 5
                        )
                ),
                Map.of(
                        "id", "business",
                        "name", "BUSINESS",
                        "price", businessPrice,
                        "cycle", "1 Year",
                        "recommended", false,
                        "limits", Map.of(
                                "products", "unlimited",
                                "categories", "unlimited",
                                "ordersPerMonth", "unlimited",
                                "imagesPerProduct", "unlimited"
                        )
                )
        );
    }

    /* ================= PLAN RULES ================= */
    public void applyPlanConfig(Subscription sub, SubscriptionPlan plan) {

        switch (plan) {
            case FREE_TRIAL -> {
                sub.setMonthlyOrderLimit(50);
                sub.setProductLimit(5);
                sub.setCategoryLimit(3);
                sub.setAllowUpi(true);
                sub.setAllowCod(false);
                sub.setPerProductPaymentControl(false);
            }

            case RETAIL -> {
                sub.setMonthlyOrderLimit(100);
                sub.setProductLimit(30);
                sub.setCategoryLimit(10);
                sub.setAllowUpi(false);
                sub.setAllowCod(true);
                sub.setPerProductPaymentControl(false);
            }

            case GROWTH -> {
                sub.setMonthlyOrderLimit(500);
                sub.setProductLimit(50);
                sub.setCategoryLimit(25);
                sub.setAllowUpi(true);
                sub.setAllowCod(true);
                sub.setPerProductPaymentControl(true);
            }

            case BUSINESS -> {
                sub.setMonthlyOrderLimit(Integer.MAX_VALUE);
                sub.setProductLimit(Integer.MAX_VALUE);
                sub.setCategoryLimit(Integer.MAX_VALUE);
                sub.setAllowUpi(true);
                sub.setAllowCod(true);
                sub.setPerProductPaymentControl(true);
            }
        }
    }
}
