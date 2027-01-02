package com.synix.uwait_backend.controller;

import com.razorpay.RazorpayException;
import com.synix.uwait_backend.config.PlanConfig;
import com.synix.uwait_backend.dto.BillingHistoryResponse;
import com.synix.uwait_backend.dto.DeleteAccountConfirmRequest;
import com.synix.uwait_backend.dto.PaymentResponse;
import com.synix.uwait_backend.dto.ShopResponse;
import com.synix.uwait_backend.dto.ownerorder.ShopOfferRequest;
import com.synix.uwait_backend.model.RequestStatus;
import com.synix.uwait_backend.model.Shop;
import com.synix.uwait_backend.model.ShopStatus;
import com.synix.uwait_backend.model.User;
import com.synix.uwait_backend.model.subscription.Subscription;
import com.synix.uwait_backend.model.subscription.SubscriptionPlan;
import com.synix.uwait_backend.model.subscription.SubscriptionStatus;
import com.synix.uwait_backend.repository.ShopRepository;
import com.synix.uwait_backend.repository.SubscriptionRepository;
import com.synix.uwait_backend.repository.UserRepository;
import com.synix.uwait_backend.dto.PromoValidateResponse;
import com.synix.uwait_backend.service.OwnerService;
import com.synix.uwait_backend.service.FileStorageService;
import com.synix.uwait_backend.service.PromoCodeService;
import com.synix.uwait_backend.service.ShopOnboardingService;
import com.synix.uwait_backend.service.SubscriptionService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/owner")
@RequiredArgsConstructor
public class OwnerController {

    private final OwnerService dashboardService;
    private final SubscriptionRepository subscriptionRepo;
    private final SubscriptionService subscriptionService;
    private final UserRepository userRepository;
    private final ShopRepository shopRepo;
    private final PromoCodeService promoCodeService;

    private static final int PROMO_RATE_LIMIT_MAX = 10;
    private static final long PROMO_RATE_WINDOW_MS = 60_000L;
    private final Map<String, java.util.Deque<Long>> promoAttempts = new java.util.concurrent.ConcurrentHashMap<>();

    private void enforcePromoRateLimit(String ownerEmail) {
        long now = System.currentTimeMillis();
        java.util.Deque<Long> deque = promoAttempts.computeIfAbsent(ownerEmail, k -> new java.util.ArrayDeque<>());
        synchronized (deque) {
            while (!deque.isEmpty() && now - deque.peekFirst() > PROMO_RATE_WINDOW_MS) {
                deque.pollFirst();
            }
            if (deque.size() >= PROMO_RATE_LIMIT_MAX) {
                throw new IllegalArgumentException("Too many promo code attempts. Please wait a minute and try again.");
            }
            deque.addLast(now);
        }
    }
    private final PlanConfig planConfig;
    private final ShopOnboardingService service;
    private final FileStorageService fileStorageService;

    @GetMapping("/earnings")
    public Map<String, Object> earnings(Authentication auth) {
        return dashboardService.getEarnings(auth.getName());
    }

    @PatchMapping("/shop/status")
    public void toggleShop(
            @RequestBody Map<String, Boolean> body,
            Authentication auth
    ) {
        dashboardService.updateShopStatus(
                auth.getName(),
                body.get("active")
        );
    }

    @GetMapping("/shop")
    public ResponseEntity<List<ShopResponse>> getMyShops(Authentication auth) {

        String email = auth.getName();

        User owner = userRepository.findByEmail(email)
                .orElseThrow(() -> new RuntimeException("User not found"));

        List<Shop> shops = shopRepo.findAllByOwner(owner);

        List<ShopResponse> responses = shops.stream().map(shop -> {

            ShopResponse.ShopResponseBuilder builder = ShopResponse.builder()
                    .publicCode(shop.getPublicCode())
                    .shopName(shop.getShopName())
                    .shopLogoUrl(shop.getLogoPath())
                    .shopBannerUrl(shop.getHeaderBannerUrl())
                    .offerBanners(shop.getBannerUrls())
                    .shopOfferName(shop.getShopOfferName())
                    .shopOfferPercent(shop.getShopOfferPercent())
                    .offerActive(shop.getOfferActive())
                    .category(shop.getCategory())
                    .whatsappNumber(shop.getWhatsappNumber())
                    .shortBio(shop.getShortBio())
                    .instagramId(shop.getInstagramId())
                    .status(shop.getStatus())
                    .active(shop.isActive())
                    .area(shop.getArea())
                    .city(shop.getCity())
                    .gpsLocation(shop.getGpsLocation())
                    .pincode(shop.getPincode());


            // Add active subscription (if any)
            subscriptionRepo.findFirstByShopOrderByExpiryDateDesc(shop)
                    .filter(sub -> sub.getStatus() == SubscriptionStatus.TRIAL
                            || sub.getStatus() == SubscriptionStatus.ACTIVE)
                    .ifPresent(sub -> builder
                            .subscriptionPlan(sub.getPlan().name())
                            .subscriptionStatus(sub.getStatus().name())
                            .subscriptionEndDate(sub.getExpiryDate())
                    );
            return builder.build();
        }).toList();

        return ResponseEntity.ok(responses);
    }

    private Shop getShopForAuth(Authentication auth) {
        if (auth == null || auth.getName() == null) {
            throw new RuntimeException("Unauthorized: Authentication is missing");
        }
        String email = auth.getName().trim();

        // 1. Try finding user by email (case-insensitive)
        User owner = userRepository.findByEmailIgnoreCase(email)
                .or(() -> userRepository.findByEmail(email))
                .orElse(null);

        if (owner != null) {
            List<Shop> shops = shopRepo.findAllByOwner(owner);
            if (!shops.isEmpty()) {
                return shops.get(0);
            }
        }

        // 2. Fallback to direct owner email in shop
        return shopRepo.findByOwner_Email(email)
                .orElseThrow(() -> new RuntimeException("Shop not found for owner: " + email));
    }

    @PostMapping(value = "/shops/offer-banners", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<?> addOfferBanner(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "replaceUrl", required = false) String replaceUrl,
            Authentication auth
    ) {
        Shop shop = getShopForAuth(auth);

        List<String> banners = shop.getBannerUrls();
        boolean isReplacing = replaceUrl != null && !replaceUrl.isBlank();

        if (!isReplacing && banners.size() >= 5) {
            return ResponseEntity.badRequest().body(Map.of("message", "Maximum 5 offer banners allowed. Please delete one first."));
        }

        // a real PNG, JPG, WEBP or animated GIF of 1 MB or less (a renamed file or an SVG is refused)
        try {
            com.synix.uwait_backend.util.ImageUploadValidator.validate(file, 1024 * 1024, true, "Offer card");
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }

        String bannerUrl = fileStorageService.store(file, "banners", shop.getPublicCode());

        if (isReplacing) {
            int idx = banners.indexOf(replaceUrl);
            if (idx != -1) {
                banners.set(idx, bannerUrl);
                // only the old card of THIS shop is deleted from the storage
                try {
                    fileStorageService.delete(replaceUrl);
                } catch (Exception e) {
                    // Ignore cloud deletion errors
                }
            } else {
                banners.add(bannerUrl);
            }
        } else {
            banners.add(bannerUrl);
        }

        shop.setBannerUrls(banners);
        shopRepo.save(shop);

        return ResponseEntity.ok(Map.of(
                "message", isReplacing ? "Offer banner replaced successfully" : "Offer banner added successfully",
                "offerBanners", shop.getBannerUrls()
        ));
    }

    @DeleteMapping("/shops/offer-banners")
    public ResponseEntity<?> deleteOfferBanner(
            @RequestParam("url") String url,
            Authentication auth
    ) {
        Shop shop = getShopForAuth(auth);

        List<String> banners = shop.getBannerUrls();
        boolean ownsUrl = (banners != null && banners.contains(url))
                || (url != null && shop.getPublicCode() != null && url.contains("/banners/" + shop.getPublicCode() + "/"));
        if (!ownsUrl) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.FORBIDDEN,
                    "Unauthorized access to banner"
            );
        }
        banners.remove(url);
        shop.setBannerUrls(banners);
        shopRepo.save(shop);

        try {
            fileStorageService.delete(url);
        } catch (Exception e) {
            // Log but don't fail if cloud storage deletion throws
        }

        return ResponseEntity.ok(Map.of(
                "message", "Offer banner deleted successfully",
                "offerBanners", shop.getBannerUrls()
        ));
    }

    @DeleteMapping("/shops/header-banner")
    public ResponseEntity<?> deleteHeaderBanner(Authentication auth) {
        Shop shop = getShopForAuth(auth);
        String oldBanner = shop.getHeaderBannerUrl();
        shop.setHeaderBannerUrl(null);
        shopRepo.save(shop);

        if (oldBanner != null) {
            try {
                fileStorageService.delete(oldBanner);
            } catch (Exception e) {
                // Ignore cloud deletion errors
            }
        }

        return ResponseEntity.ok(Map.of(
                "message", "Header banner removed successfully",
                "shopBannerUrl", ""
        ));
    }

    @PutMapping("/shops/offer")
    public ResponseEntity<?> setShopOffer(
            @RequestBody ShopOfferRequest request,
            Authentication auth

    ) {
        Shop shop = shopRepo.findByOwner_Email(auth.getName())
                .orElseThrow(() -> new RuntimeException("Shop not found"));

        shop.setShopOfferName(request.getOfferName());
        shop.setShopOfferPercent(request.getOfferPercent());
        shop.setOfferActive(request.getActive());

        shopRepo.save(shop);
        return ResponseEntity.ok(
                Map.of("message", "Your offer '" + request.getOfferName() + "' is now active.")
        );
    }

    @GetMapping("/shops/offer")
    public ResponseEntity<?> getShopOffer(Authentication auth) {

        Shop shop = shopRepo.findByOwner_Email(auth.getName())
                .orElseThrow(() -> new RuntimeException("Shop not found"));

        // Optional: return only offer-related data
        Map<String, Object> response = new HashMap<>();
        response.put("offerName", shop.getShopOfferName());
        response.put("offerPercent", shop.getShopOfferPercent());
        response.put("active", shop.getOfferActive());

        return ResponseEntity.ok(response);
    }


    @GetMapping("/shops/{publicCode}/qr")
    public ResponseEntity<byte[]> downloadQr(@PathVariable String publicCode, Authentication auth) throws IOException {

        Shop ownerShop = getShopForAuth(auth);
        if (ownerShop.getPublicCode() == null || !ownerShop.getPublicCode().equalsIgnoreCase(publicCode)) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.FORBIDDEN,
                    "Unauthorized access to another shop's QR"
            );
        }

        Shop shop = shopRepo.findByPublicCode(publicCode)
                .orElseThrow(() -> new RuntimeException("Shop not found"));

        // Activate ONLY FIRST TIME
        if (shop.getStatus() != ShopStatus.APPROVE) {
            service.activateShop(shop);
        }

        if (shop.getQrCode() == null) {
            service.generateQrCodeForShop(shop);
        }

        return ResponseEntity.ok()
                .header(
                        HttpHeaders.CONTENT_DISPOSITION,
                        "inline; filename=shop-qr.png"
                )
                .contentType(MediaType.IMAGE_PNG)
                .body(shop.getQrCode());
    }



    @GetMapping("/subscription")
    public ResponseEntity<?> getSubscription(
            @RequestParam String shopId,
            Authentication auth
    ) {

        User user = userRepository.findByEmail(auth.getName())
                .orElseThrow();

        Shop shop = shopRepo.findByOwner(user)
                .orElseThrow(() -> new RuntimeException("Shop not found"));

        Subscription sub = subscriptionRepo.findByShop(shop)
                .orElseThrow(() -> new RuntimeException("Subscription not found"));

        String billingCycle = switch (sub.getPlan()) {
            case RETAIL, GROWTH -> "1 Month";
            case BUSINESS -> "1 Year";
            case FREE_TRIAL -> "30 Days";
        };

        String paymentMethod = subscriptionService.getBillingHistory(auth.getName()).stream()
                .filter(b -> b.getStatus() == RequestStatus.SUCCESS)
                .findFirst()
                .map(b -> b.getPayment())
                .orElse("");

        return ResponseEntity.ok(Map.of(
                "plan", sub.getPlan(),
                "status", sub.getStatus(),
                "startDate", sub.getStartDate(),
                "expiryDate", sub.getExpiryDate(),
                "billingCycle", billingCycle,
                "paymentMethod", paymentMethod
        ));
    }

//    @PostMapping("/subscription/create-order")
//    public ResponseEntity<?> createOrder(
//            @RequestParam SubscriptionPlan plan,
//            Authentication auth
//    ) throws Exception {
//
//        Shop shop = shopRepo.findByOwner_Email(auth.getName())
//                .orElseThrow(() -> new RuntimeException("Shop not found"));
//
//        double amount = planConfig.getPlanAmount(plan);
//
//        Map<String, Object> response =
//                subscriptionService.createRazorpayOrder(shop, plan, amount);
//
//        return ResponseEntity.ok(response);
//    }

    @PostMapping("/subscription/validate-promo")
    public ResponseEntity<PromoValidateResponse> validateSubscriptionPromo(
            @RequestParam SubscriptionPlan plan,
            @RequestParam String promoCode,
            Authentication auth
    ) {
        enforcePromoRateLimit(auth.getName());
        Double amount = planConfig.getPlanAmount(plan);
        return ResponseEntity.ok(
                promoCodeService.validateForSubscription(
                        promoCode,
                        BigDecimal.valueOf(amount),
                        auth.getName()
                )
        );
    }

    @PostMapping("/subscription/pay")
    public ResponseEntity<?> createSubscriptionPayment(
            @RequestParam SubscriptionPlan plan,
            @RequestParam(required = false) String promoCode,
            Authentication auth
    ) throws RazorpayException {

        Shop shop = shopRepo.findByOwner_Email(auth.getName())
                .orElseThrow();

        Double amount = planConfig.getPlanAmount(plan);
        if (promoCode != null && !promoCode.isBlank()) {
            PromoCodeService.PromoRedemptionResult redeemed = promoCodeService.redeemForSubscription(
                    promoCode,
                    BigDecimal.valueOf(amount),
                    auth.getName(),
                    null
            );
            amount = Math.max(0.0, BigDecimal.valueOf(amount).subtract(redeemed.appliedAmount()).doubleValue());
        }

        if (amount <= 0.0) {
            subscriptionService.activateFreePromoOrder(shop, plan);
            PaymentResponse response = new PaymentResponse();
            response.setPayment_url("/dashboard/subscription?success=true");
            return ResponseEntity.ok(response);
        }

        PaymentResponse response =
                subscriptionService.createSubscriptionPaymentLink(
                        shop, plan, amount
                );

        return ResponseEntity.ok(response);
    }

    @PutMapping("/subscription/verify")
    public ResponseEntity<?> verifySubscriptionPayment(
            @RequestParam("razorpay_payment_id") String paymentId,
            @RequestParam("razorpay_payment_link_id") String orderId,
            Authentication auth
    ) throws RazorpayException {

        subscriptionService.verifyAndActivate(
                auth.getName(),
                orderId,
                paymentId
        );

        return ResponseEntity.ok(
                Map.of("message", "Subscription activated successfully")
        );
    }

    @GetMapping("/billing-history")
    public ResponseEntity<?> billingHistory(
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size,
            Authentication authentication
    ) {
        String ownerEmail = authentication.getName();
        if (page != null || size != null) {
            int safePage = Math.max(0, page != null ? page : 0);
            int safeSize = Math.min(Math.max(1, size != null ? size : 5), 100);
            Pageable pageable = PageRequest.of(safePage, safeSize);
            return ResponseEntity.ok(subscriptionService.getBillingHistoryPaged(ownerEmail, pageable));
        }
        return ResponseEntity.ok(subscriptionService.getBillingHistory(ownerEmail));
    }

//    @DeleteMapping
//    public ResponseEntity<?> deleteAccount(@RequestParam String email,Authentication authentication
//    ) {
//        Shop shop = shopRepo.findByOwner_Email(email)
//                .orElseThrow();
//        String ownerEmail = authentication.getName();
//        dashboardService.deleteOwnerAccount(ownerEmail);
//        return ResponseEntity.ok(Map.of("message", "Account deleted successfully"));
//    }

    @PostMapping("/delete/request")
    public ResponseEntity<?> requestDelete(Authentication auth) throws IOException {
        dashboardService.requestAccountDeletion(auth.getName());
        return ResponseEntity.ok("OTP sent to email");
    }

    @PostMapping("/delete/confirm")
    public ResponseEntity<?> confirmDelete(
            Authentication auth,
            @RequestBody DeleteAccountConfirmRequest req
    ) {
        dashboardService.confirmAccountDeletion(auth.getName(), req);
        return ResponseEntity.ok("Account deleted permanently");
    }



}

