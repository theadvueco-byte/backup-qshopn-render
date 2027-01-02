package com.synix.uwait_backend.service;

import com.razorpay.*;
import com.razorpay.Order;
import com.synix.uwait_backend.config.PlanConfig;
import com.synix.uwait_backend.dto.BillingHistoryResponse;
import com.synix.uwait_backend.dto.PaymentResponse;
import com.synix.uwait_backend.model.*;
import com.synix.uwait_backend.model.subscription.Subscription;
import com.synix.uwait_backend.model.subscription.SubscriptionPlan;
import com.synix.uwait_backend.model.subscription.SubscriptionStatus;
import com.synix.uwait_backend.repository.AdminRepository;
import com.synix.uwait_backend.repository.RazorpayWebhookEventRepository;
import com.synix.uwait_backend.repository.ShopRepository;
import com.synix.uwait_backend.repository.SubscriptionRepository;
import com.synix.uwait_backend.repository.SubscriptionRequestRepository;
import com.synix.uwait_backend.service.emailsend.EmailService;
import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.json.JSONObject;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

@Slf4j
@Service
@RequiredArgsConstructor
public class SubscriptionServiceImpl implements SubscriptionService{

    @Value("${razorpay.api.key}")
    private String apiKey;

    @Value("${razorpay.api.secret}")
    private String apiSecretKey;

    @Value("${razorpay.webhook.secret:}")
    private String webhookSecret;

    @Value("${app.frontend-url:http://localhost:5173}")
    private String frontendUrl;

    @Value("${app.payment-fallback:http://localhost:5173/owner/subscription/callback}")
    private String paymentFallbackUrl;

    private static final List<Long> RECONCILE_INTERVAL_MINUTES = List.of(5L, 15L, 60L, 360L);
    private static final int RECONCILE_BATCH_SIZE = 15;
    private static final int MAX_WEBHOOK_RETRY_ATTEMPTS = 5;

    private final SubscriptionRepository subscriptionRepo;
    private final ShopRepository shopRepo;
    private final PlanConfig planConfig;
    private final NotificationService notificationService;
    private final EmailService emailService;
    private final SubscriptionRequestRepository subscriptionRequestRepo;
    private final RazorpayWebhookEventRepository webhookEventRepo;
    private final SubscriptionPaymentTxHelper txHelper;
    private final AdminNotificationService adminNotificationService;
    private final AdminRepository adminRepo;

    private final EmailNotificationService emailNotificationService;
    private final ZoneId appZoneId;

    private volatile RazorpayClient cachedRazorpayClient;

    private RazorpayClient getRazorpayClient() throws RazorpayException {
        if (cachedRazorpayClient == null) {
            synchronized (this) {
                if (cachedRazorpayClient == null && apiKey != null && !apiKey.isBlank()
                        && apiSecretKey != null && !apiSecretKey.isBlank()) {
                    cachedRazorpayClient = new RazorpayClient(apiKey, apiSecretKey);
                }
            }
        }
        return cachedRazorpayClient;
    }


    /* ================= CREATE TRIAL ON SHOP ONBOARD ================= */
   @Override
    @Transactional
    public void createTrialSubscription(Shop shop) {

        if (subscriptionRepo.existsByShop(shop)) return;

        LocalDate today = LocalDate.now(appZoneId);
        Subscription sub = Subscription.builder()
                .shop(shop)
                .plan(SubscriptionPlan.FREE_TRIAL)
                .status(SubscriptionStatus.TRIAL)
                .startDate(today)
                .expiryDate(today.plusDays(30))
                .monthlyOrderLimit(50)
                .productLimit(5)
                .categoryLimit(3)
                .allowUpi(true)
                .allowCod(false)
                .perProductPaymentControl(false)
                .build();

        subscriptionRepo.save(sub);
    }

    private boolean isPaymentAlreadyProcessed(String paymentId) {
        return paymentId != null && !paymentId.isBlank()
                && subscriptionRequestRepo.existsByRazorpayPaymentIdAndStatus(paymentId, RequestStatus.SUCCESS);
    }

    @Override
    @Transactional
    public Map<String, Object> createRazorpayOrder( Shop shop, SubscriptionPlan plan, double amount ) throws Exception {

        RazorpayClient client = getRazorpayClient();

        JSONObject options = new JSONObject();
        options.put("amount", (int) (amount * 100)); // paise
        options.put("currency", "INR");
        options.put("receipt", "sub_" + shop.getId());

        Order order = client.orders.create(options);

        LocalDateTime now = LocalDateTime.now(appZoneId);
        SubscriptionRequest req = SubscriptionRequest.builder()
                .shop(shop)
                .requestedPlan(plan)
                .amount(amount)
                .currency("INR")
                .razorpayOrderId(order.get("id"))
                .status(RequestStatus.PENDING)
                .reconcileAttempts(0)
                .requestedAt(now)
                .nextCheckAt(now.plusMinutes(RECONCILE_INTERVAL_MINUTES.get(0)))
                .build();

        subscriptionRequestRepo.save(req);

        return Map.of(
                "orderId", order.get("id"),
                "amount", amount,
                "key", apiKey
        );
    }

    @Override
    public PaymentResponse createSubscriptionPaymentLink(
            Shop shop,
            SubscriptionPlan plan,
            Double amount
    ) throws RazorpayException {

        Double finalAmount = amount * 100; // paise

        RazorpayClient razorpay = getRazorpayClient();

        JSONObject request = new JSONObject();
        request.put("amount", finalAmount);
        request.put("currency", "INR");

        JSONObject customer = new JSONObject();
        customer.put("name", shop.getShopName());
        customer.put("email", shop.getOwnerEmail());

        request.put("customer", customer);
        String callbackUrl = (paymentFallbackUrl == null || paymentFallbackUrl.isBlank())
                ? ((frontendUrl == null || frontendUrl.isBlank() ? "http://localhost:5173" : frontendUrl.replaceAll("/+$", ""))
                    + "/owner/subscription/callback")
                : paymentFallbackUrl.trim();
        request.put("callback_url", callbackUrl);
        request.put("expire_by", Instant.now().plus(24, ChronoUnit.HOURS).getEpochSecond());

        PaymentLink link = razorpay.paymentLink.create(request);

        LocalDateTime now = LocalDateTime.now(appZoneId);
        SubscriptionRequest order =
                subscriptionRequestRepo.save(
                        SubscriptionRequest.builder()
                                .shop(shop)
                                .requestedPlan(plan)
                                .amount(amount)
                                .currency("INR")
                                .status(RequestStatus.PENDING)
                                .reconcileAttempts(0)
                                .requestedAt(now)
                                .nextCheckAt(now.plusMinutes(RECONCILE_INTERVAL_MINUTES.get(0)))
                                .razorpayOrderId(link.get("id"))
                                .build()
                );

        PaymentResponse res = new PaymentResponse();
        res.setPayment_url(link.get("short_url"));
        return res;
    }

    @Override
    @Transactional
    public void verifyAndActivate(
            String ownerEmail,
            String razorpayOrderId,
            String paymentId
    ) throws RazorpayException {

        if (paymentId == null || paymentId.isBlank()) {
            throw new RuntimeException("Payment ID is required");
        }

        Shop shop = shopRepo.findByOwner_Email(ownerEmail)
                .orElseThrow();

        SubscriptionRequest order =
                subscriptionRequestRepo
                        .findByRazorpayOrderIdForUpdate(razorpayOrderId)
                        .orElseThrow(() -> new RuntimeException("Subscription order not found"));

        if (!order.getShop().getId().equals(shop.getId())) {
            throw new RuntimeException("Unauthorized subscription verification");
        }

        // Idempotent: already activated for this order
        if (order.getStatus() == RequestStatus.SUCCESS) {
            return;
        }

        // Prevent replaying the same payment ID on a different subscription request
        if (isPaymentAlreadyProcessed(paymentId)) {
            throw new RuntimeException("Payment ID has already been used");
        }

        RazorpayClient razorpay = getRazorpayClient();

        Payment payment = razorpay.payments.fetch(paymentId);

        String fetchedStatus = Objects.toString((Object) payment.get("status"), "");
        if ("captured".equalsIgnoreCase(fetchedStatus)) {
            if (razorpayOrderId != null && razorpayOrderId.startsWith("order_")) {
                String paymentOrderId = Objects.toString((Object) payment.get("order_id"), "");
                if (!razorpayOrderId.equals(paymentOrderId)) {
                    throw new RuntimeException("Payment does not belong to this subscription order");
                }
            } else if (razorpayOrderId != null && razorpayOrderId.startsWith("plink_")) {
                PaymentLink link = razorpay.paymentLink.fetch(razorpayOrderId);
                String linkStatus = Objects.toString((Object) link.get("status"), "");
                if (!"paid".equalsIgnoreCase(linkStatus) && !isPaymentInLink(link, paymentId, payment)) {
                    throw new RuntimeException("Payment does not belong to this payment link");
                }
            }

            String fetchedCurrency = Objects.toString((Object) payment.get("currency"), "");
            String expectedCurrency = (order.getCurrency() != null && !order.getCurrency().isBlank())
                    ? order.getCurrency()
                    : "INR";
            if (!expectedCurrency.equalsIgnoreCase(fetchedCurrency)) {
                throw new RuntimeException("Payment currency mismatch");
            }

            Object amountObj = payment.get("amount");
            long expectedPaise = order.getAmount() != null ? Math.round(order.getAmount() * 100) : 0L;
            if (expectedPaise > 0 && (!(amountObj instanceof Number) || ((Number) amountObj).longValue() < expectedPaise)) {
                throw new RuntimeException("Payment amount mismatch");
            }

            Object methodObj = payment.get("method");
            String method = (methodObj != null && !methodObj.toString().isBlank())
                    ? methodObj.toString().trim().toUpperCase()
                    : "RAZORPAY";

            activateSubscriptionForRequest(order, paymentId, method);
            return;
        }

        String paymentStatus = fetchedStatus;
        Object errDescObj = payment.get("error_description");
        Object errCodeObj = payment.get("error_code");
        String reason = "Status=" + paymentStatus
                + (errCodeObj != null ? ", code=" + errCodeObj : "")
                + (errDescObj != null ? ", reason=" + errDescObj : "");

        log.error("Subscription payment verification failed: shop={}, orderId={}, paymentId={}, {}",
                shop.getPublicCode(), razorpayOrderId, paymentId, reason);

        order.setStatus(RequestStatus.FAILED);
        order.setRazorpayPaymentId(paymentId);
        order.setFailureReason(reason);
        List<Admin> admins = adminRepo.findAll();

        for (Admin admin : admins) {
            adminNotificationService.createNotification(
                    admin,
                    "Subscription Failed",
                    "Shop '" + shop.getPublicCode() + "' failed to activate " + order.getRequestedPlan() + " plan (" + reason + ").",
                    NotificationSourceType.SHOP_OWNER
            );
        }
        subscriptionRequestRepo.save(order);

        throw new RuntimeException("Payment verification failed (" + reason + ")");
    }

    @Override
    @Transactional
    public void activateFromWebhook(String razorpayOrderOrLinkId, String paymentId, String method) {
        activateFromWebhook(razorpayOrderOrLinkId, paymentId, method, null, null);
    }

    @Override
    @Transactional
    public void activateFromWebhook(
            String razorpayOrderOrLinkId,
            String paymentId,
            String method,
            Long amountPaise,
            String currency
    ) {
        if (razorpayOrderOrLinkId == null || razorpayOrderOrLinkId.isBlank()) {
            return;
        }
        if (paymentId == null || paymentId.isBlank()) {
            log.warn("Ignoring webhook activation without paymentId for orderId={}", razorpayOrderOrLinkId);
            return;
        }

        SubscriptionRequest order = subscriptionRequestRepo
                .findByRazorpayOrderIdForUpdate(razorpayOrderOrLinkId)
                .orElse(null);
        if (order == null || order.getStatus() == RequestStatus.SUCCESS) {
            return;
        }

        if (isPaymentAlreadyProcessed(paymentId)) {
            log.warn("Duplicate paymentId replay ignored in webhook: paymentId={}, orderId={}", paymentId, razorpayOrderOrLinkId);
            return;
        }

        String expectedCurrency = (order.getCurrency() != null && !order.getCurrency().isBlank())
                ? order.getCurrency()
                : "INR";
        if (currency != null && !currency.isBlank() && !expectedCurrency.equalsIgnoreCase(currency)) {
            throw new IllegalArgumentException("Webhook payment currency mismatch: expected=" + expectedCurrency + ", got=" + currency);
        }

        long expectedPaise = order.getAmount() != null ? Math.round(order.getAmount() * 100) : 0L;
        if (amountPaise != null && amountPaise >= 0 && expectedPaise > 0 && amountPaise < expectedPaise) {
            throw new IllegalArgumentException("Webhook payment amount mismatch: expectedPaise=" + expectedPaise + ", got=" + amountPaise);
        }

        String cleanMethod = (method != null && !method.isBlank())
                ? method.trim().toUpperCase()
                : "RAZORPAY";

        boolean newerSubscriptionExists = order.getId() != null
                && order.getRequestedAt() != null
                && subscriptionRequestRepo.existsByShopAndStatusAndIdNotAndRequestedAtAfter(
                        order.getShop(),
                        RequestStatus.SUCCESS,
                        order.getId(),
                        order.getRequestedAt()
                );

        if (!newerSubscriptionExists && order.getRequestedAt() != null) {
            Subscription currentSub = subscriptionRepo.findByShopForUpdate(order.getShop()).orElse(null);
            if (currentSub != null
                    && currentSub.getStatus() == SubscriptionStatus.ACTIVE
                    && currentSub.getPlan() != SubscriptionPlan.FREE_TRIAL
                    && currentSub.getStartDate() != null
                    && currentSub.getStartDate().isAfter(order.getRequestedAt().toLocalDate())) {
                newerSubscriptionExists = true;
            }
        }

        if (newerSubscriptionExists) {
            log.warn("Late payment webhook recorded without overwriting newer subscription: shop={}, orderId={}, paymentId={}",
                    order.getShop().getPublicCode(), razorpayOrderOrLinkId, paymentId);
            order.setStatus(RequestStatus.SUCCESS);
            order.setRazorpayPaymentId(paymentId);
            order.setPaymentMethod(cleanMethod);
            order.setNextCheckAt(null);
            order.setFailureReason("Late payment recorded; newer subscription already active");
            subscriptionRequestRepo.save(order);

            for (Admin admin : adminRepo.findAll()) {
                adminNotificationService.createNotification(
                        admin,
                        "Late Subscription Payment Recorded",
                        "Shop '" + order.getShop().getPublicCode() + "' completed a late payment (" + paymentId + ") for an older request; active subscription was preserved.",
                        NotificationSourceType.SHOP_OWNER
                );
            }
            return;
        }

        log.info("Activating subscription via webhook: orderId={}, paymentId={}, method={}",
                razorpayOrderOrLinkId, paymentId, cleanMethod);
        activateSubscriptionForRequest(order, paymentId, cleanMethod);
    }

    @Override
    @Transactional
    public void markPaymentFailed(String razorpayOrderOrLinkId, String paymentId, String reason) {
        if (razorpayOrderOrLinkId == null || razorpayOrderOrLinkId.isBlank()) {
            return;
        }
        SubscriptionRequest order = subscriptionRequestRepo
                .findByRazorpayOrderIdForUpdate(razorpayOrderOrLinkId)
                .orElse(null);
        if (order == null
                || order.getStatus() == RequestStatus.SUCCESS
                || order.getStatus() == RequestStatus.FAILED
                || order.getStatus() == RequestStatus.EXPIRED) {
            return;
        }
        String safeReason = (reason != null && !reason.isBlank()) ? reason : "Payment failed or expired";
        log.error("Marking subscription payment FAILED: shop={}, orderId={}, paymentId={}, reason={}",
                order.getShop().getPublicCode(), razorpayOrderOrLinkId, paymentId, safeReason);

        order.setStatus(RequestStatus.FAILED);
        order.setNextCheckAt(null);
        if (paymentId != null && !paymentId.isBlank()) {
            order.setRazorpayPaymentId(paymentId);
        }
        order.setFailureReason(safeReason);
        subscriptionRequestRepo.save(order);

        for (Admin admin : adminRepo.findAll()) {
            adminNotificationService.createNotification(
                    admin,
                    "Subscription Failed",
                    "Shop '" + order.getShop().getPublicCode() + "' payment failed (" + safeReason + ").",
                    NotificationSourceType.SHOP_OWNER
            );
        }
    }

    @Override
    @Transactional
    public void activateFreePromoOrder(Shop shop, SubscriptionPlan plan) {
        SubscriptionRequest req = SubscriptionRequest.builder()
                .shop(shop)
                .requestedPlan(plan)
                .amount(0.0)
                .status(RequestStatus.PENDING)
                .build();
        req = subscriptionRequestRepo.save(req);
        activateSubscriptionForRequest(req, "PROMO_FREE", "PROMO");
    }

    private void activateSubscriptionForRequest(SubscriptionRequest order, String paymentId, String method) {
        Shop shop = order.getShop();
        order.setStatus(RequestStatus.SUCCESS);
        order.setRazorpayPaymentId(paymentId);
        order.setPaymentMethod(method);
        order.setNextCheckAt(null);

        Subscription sub = subscriptionRepo.findByShopForUpdate(shop).orElseThrow();

        LocalDate today = LocalDate.now(appZoneId);
        LocalDate newExpiry;
        if (sub.getStatus() == SubscriptionStatus.ACTIVE
                && sub.getPlan() != SubscriptionPlan.FREE_TRIAL
                && sub.getExpiryDate() != null
                && sub.getExpiryDate().isAfter(today)) {
            if (sub.getPlan() == order.getRequestedPlan()) {
                newExpiry = calculateExpiryFrom(order.getRequestedPlan(), sub.getExpiryDate());
            } else {
                long remainingDays = ChronoUnit.DAYS.between(today, sub.getExpiryDate());
                newExpiry = calculateExpiryFrom(order.getRequestedPlan(), today).plusDays(remainingDays);
            }
        } else {
            newExpiry = calculateExpiryFrom(order.getRequestedPlan(), today);
        }

        planConfig.applyPlanConfig(sub, order.getRequestedPlan());
        sub.setPlan(order.getRequestedPlan());
        sub.setStatus(SubscriptionStatus.ACTIVE);
        sub.setStartDate(today);
        sub.setExpiryDate(newExpiry);

        if (!shop.isActive()) {
            shop.setActive(true);
            shopRepo.save(shop);
        }

        subscriptionRepo.save(sub);
        subscriptionRequestRepo.save(order);

        notificationService.createNotification(
                shop,
                "Subscription Activated",
                "Your " + order.getRequestedPlan() + " plan is active"
        );

        for (Admin admin : adminRepo.findAll()) {
            adminNotificationService.createNotification(
                    admin,
                    "Subscription Activated",
                    "Shop '" + shop.getPublicCode() + "' activated " + order.getRequestedPlan() + " plan.",
                    NotificationSourceType.SHOP_OWNER
            );
        }
    }

    @Override
    public boolean verifyWebhookSignature(String payload, String signatureHeader) {
        if (payload == null || signatureHeader == null || signatureHeader.isBlank()) {
            return false;
        }
        String secret = (webhookSecret != null && !webhookSecret.isBlank()) ? webhookSecret : apiSecretKey;
        if (secret == null || secret.isBlank()) {
            return false;
        }
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] digest = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
            String expectedHex = HexFormat.of().formatHex(digest);
            return MessageDigest.isEqual(
                    expectedHex.getBytes(StandardCharsets.UTF_8),
                    signatureHeader.trim().toLowerCase(Locale.ROOT).getBytes(StandardCharsets.UTF_8)
            );
        } catch (Exception e) {
            return false;
        }
    }

    @Override
    public RazorpayWebhookEvent recordOrGetWebhookEvent(String eventIdHeader, String rawPayload) {
        String eventId = (eventIdHeader != null && !eventIdHeader.isBlank())
                ? eventIdHeader.trim()
                : "sha256:" + sha256Hex(rawPayload);

        RazorpayWebhookEvent existing = webhookEventRepo.findByEventId(eventId).orElse(null);
        if (existing != null) {
            return existing;
        }

        JSONObject root = new JSONObject(rawPayload);
        String eventType = root.optString("event", "");
        JSONObject payload = root.optJSONObject("payload");
        JSONObject linkEntity = payload != null && payload.optJSONObject("payment_link") != null
                ? payload.optJSONObject("payment_link").optJSONObject("entity")
                : null;
        JSONObject paymentEntity = payload != null && payload.optJSONObject("payment") != null
                ? payload.optJSONObject("payment").optJSONObject("entity")
                : null;

        String linkId = linkEntity != null ? linkEntity.optString("id", "") : "";
        String orderId = paymentEntity != null ? paymentEntity.optString("order_id", "") : "";
        String paymentId = paymentEntity != null ? paymentEntity.optString("id", "") : "";
        String targetRef = !linkId.isBlank() ? linkId : orderId;

        RazorpayWebhookEvent event = RazorpayWebhookEvent.builder()
                .eventId(eventId)
                .eventType(eventType)
                .targetRef(targetRef)
                .paymentId(paymentId)
                .payload(rawPayload)
                .status(WebhookEventStatus.RECEIVED)
                .attempts(0)
                .receivedAt(LocalDateTime.now(appZoneId))
                .build();

        try {
            return txHelper.callInNewTransaction(() -> webhookEventRepo.saveAndFlush(event));
        } catch (DataIntegrityViolationException ex) {
            return webhookEventRepo.findByEventId(eventId).orElseThrow(() -> ex);
        }
    }

    @Override
    @Transactional
    public void processRecordedWebhookEvent(Long webhookEventId) {
        RazorpayWebhookEvent event = webhookEventRepo.findByIdForUpdate(webhookEventId)
                .orElseThrow(() -> new IllegalArgumentException("Webhook event not found: " + webhookEventId));
        if (event.getStatus() == WebhookEventStatus.PROCESSED) {
            return;
        }

        event.setAttempts(event.getAttempts() + 1);

        JSONObject root = new JSONObject(event.getPayload());
        String eventType = root.optString("event", "");
        JSONObject payload = root.optJSONObject("payload");
        JSONObject linkEntity = payload != null && payload.optJSONObject("payment_link") != null
                ? payload.optJSONObject("payment_link").optJSONObject("entity")
                : null;
        JSONObject paymentEntity = payload != null && payload.optJSONObject("payment") != null
                ? payload.optJSONObject("payment").optJSONObject("entity")
                : null;

        String linkId = linkEntity != null ? linkEntity.optString("id", "") : "";
        String orderId = paymentEntity != null ? paymentEntity.optString("order_id", "") : "";
        String paymentId = paymentEntity != null ? paymentEntity.optString("id", "") : "";
        String method = paymentEntity != null ? paymentEntity.optString("method", "RAZORPAY") : "RAZORPAY";
        String targetRef = !linkId.isBlank() ? linkId : orderId;

        if ("payment_link.paid".equals(eventType) || "payment.captured".equals(eventType)) {
            if (paymentEntity != null) {
                String pStatus = paymentEntity.optString("status", "");
                if (!pStatus.isBlank() && !"captured".equalsIgnoreCase(pStatus)) {
                    throw new IllegalStateException("Webhook payment is not captured: status=" + pStatus);
                }
            } else if (linkEntity != null) {
                String lStatus = linkEntity.optString("status", "");
                if (!lStatus.isBlank() && !"paid".equalsIgnoreCase(lStatus)) {
                    throw new IllegalStateException("Webhook payment_link is not paid: status=" + lStatus);
                }
            }

            Long amountPaise = null;
            if (paymentEntity != null && paymentEntity.has("amount")) {
                amountPaise = paymentEntity.optLong("amount", -1L);
            } else if (linkEntity != null && linkEntity.has("amount_paid")) {
                amountPaise = linkEntity.optLong("amount_paid", -1L);
            } else if (linkEntity != null && linkEntity.has("amount")) {
                amountPaise = linkEntity.optLong("amount", -1L);
            }

            String currency = paymentEntity != null && !paymentEntity.optString("currency", "").isBlank()
                    ? paymentEntity.optString("currency", "")
                    : (linkEntity != null ? linkEntity.optString("currency", "") : "");

            activateFromWebhook(targetRef, paymentId, method, amountPaise, currency);
        } else if ("payment.failed".equals(eventType)) {
            String errCode = paymentEntity != null ? paymentEntity.optString("error_code", "") : "";
            String errDesc = paymentEntity != null ? paymentEntity.optString("error_description", "Payment failed") : "Payment failed";
            String reason = errCode.isBlank() ? errDesc : (errCode + ": " + errDesc);
            log.error("Razorpay webhook payment.failed: ref={}, paymentId={}, reason={}", targetRef, paymentId, reason);
            markPaymentFailed(targetRef, paymentId, reason);
        } else if ("payment_link.expired".equals(eventType) || "payment_link.cancelled".equals(eventType)) {
            log.warn("Razorpay webhook {}: linkId={}", eventType, linkId);
            markPaymentFailed(linkId, paymentId, "Webhook event: " + eventType);
        }

        event.setStatus(WebhookEventStatus.PROCESSED);
        event.setProcessedAt(LocalDateTime.now(appZoneId));
        event.setLastError(null);
        webhookEventRepo.save(event);
    }

    @Override
    @Transactional
    public void markWebhookEventFailed(Long webhookEventId, String errorMessage) {
        webhookEventRepo.findById(webhookEventId).ifPresent(event -> {
            if (event.getStatus() == WebhookEventStatus.PROCESSED) {
                return;
            }
            event.setStatus(WebhookEventStatus.FAILED);
            event.setAttempts(event.getAttempts() + 1);
            event.setLastError(errorMessage != null ? errorMessage : "Unknown webhook processing error");
            webhookEventRepo.save(event);
        });
    }

    @Scheduled(cron = "0 */5 * * * ?")
    public void retryFailedWebhookEvents() {
        LocalDateTime staleCutoff = LocalDateTime.now(appZoneId).minusMinutes(2);
        List<RazorpayWebhookEvent> retryable = webhookEventRepo.findRetryableEvents(
                MAX_WEBHOOK_RETRY_ATTEMPTS,
                staleCutoff,
                PageRequest.of(0, 20)
        );
        for (RazorpayWebhookEvent event : retryable) {
            try {
                txHelper.runInNewTransaction(() -> processRecordedWebhookEvent(event.getId()));
            } catch (Exception e) {
                log.error("Retry failed for webhook eventId={}: {}", event.getEventId(), e.getMessage(), e);
                txHelper.runInNewTransaction(() -> markWebhookEventFailed(event.getId(), e.getMessage()));
            }
        }
    }

    private String sha256Hex(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest((input == null ? "" : input).getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            return String.valueOf(Objects.hashCode(input));
        }
    }

    /**
     * Every 5 minutes: reconciles due PENDING subscription payments (batch size 15)
     * using backoff intervals (5m, 15m, 1h, 6h) and expires unpaid requests locally after 24h.
     * External Razorpay HTTP calls run outside any DB transaction; each DB mutation runs in REQUIRES_NEW.
     */
    @Scheduled(cron = "0 */5 * * * ?")
    public void reconcilePendingPayments() {
        LocalDateTime now = LocalDateTime.now(appZoneId);
        List<SubscriptionRequest> dueList = subscriptionRequestRepo
                .findDuePendingRequests(now, PageRequest.of(0, RECONCILE_BATCH_SIZE));
        if (dueList.isEmpty()) {
            return;
        }

        LocalDateTime expiryCutoff = now.minusHours(24);
        RazorpayClient client = null;
        try {
            client = getRazorpayClient();
        } catch (Exception e) {
            log.error("Failed to initialize RazorpayClient in reconciliation cron: {}", e.getMessage(), e);
        }

        for (SubscriptionRequest req : dueList) {
            String refId = req.getRazorpayOrderId();
            Long reqId = req.getId();
            try {
                if (req.getRequestedAt() != null && req.getRequestedAt().isBefore(expiryCutoff)) {
                    txHelper.runInNewTransaction(() -> expirePendingRequestLocally(reqId));
                    continue;
                }

                if (client == null || refId == null || refId.isBlank()) {
                    continue;
                }

                if (refId.startsWith("plink_")) {
                    PaymentLink link = client.paymentLink.fetch(refId);
                    String linkStatus = Objects.toString((Object) link.get("status"), "");
                    if ("paid".equalsIgnoreCase(linkStatus)) {
                        String expectedCurrency = (req.getCurrency() != null && !req.getCurrency().isBlank())
                                ? req.getCurrency()
                                : "INR";
                        String linkCurrency = Objects.toString((Object) link.get("currency"), "");
                        if (!linkCurrency.isBlank() && !expectedCurrency.equalsIgnoreCase(linkCurrency)) {
                            log.error("Reconciliation currency mismatch for linkId={}: expected={}, got={}",
                                    refId, expectedCurrency, linkCurrency);
                            txHelper.runInNewTransaction(() -> rescheduleLockedRequest(reqId, now));
                            continue;
                        }
                        long expectedPaise = req.getAmount() != null ? Math.round(req.getAmount() * 100) : 0L;
                        Object paidObj = link.has("amount_paid") ? link.get("amount_paid")
                                : (link.has("amount") ? link.get("amount") : null);
                        if (expectedPaise > 0 && paidObj instanceof Number && ((Number) paidObj).longValue() < expectedPaise) {
                            log.error("Reconciliation amount mismatch for linkId={}: expectedPaise={}, got={}",
                                    refId, expectedPaise, ((Number) paidObj).longValue());
                            txHelper.runInNewTransaction(() -> rescheduleLockedRequest(reqId, now));
                            continue;
                        }
                        String realPaymentId = extractPaymentIdFromLink(link, refId);
                        txHelper.runInNewTransaction(() -> activateLockedPendingRequest(reqId, realPaymentId, "RAZORPAY"));
                        continue;
                    }
                    if ("expired".equalsIgnoreCase(linkStatus) || "cancelled".equalsIgnoreCase(linkStatus)) {
                        txHelper.runInNewTransaction(() -> markPaymentFailed(refId, null, "Payment link " + linkStatus));
                        continue;
                    }
                    txHelper.runInNewTransaction(() -> rescheduleLockedRequest(reqId, now));
                } else if (refId.startsWith("order_")) {
                    List<Payment> payments = client.orders.fetchPayments(refId);
                    Payment captured = payments.stream()
                            .filter(p -> "captured".equalsIgnoreCase(Objects.toString((Object) p.get("status"), "")))
                            .findFirst()
                            .orElse(null);
                    if (captured != null) {
                        String fetchedCurrency = Objects.toString((Object) captured.get("currency"), "");
                        String expectedCurrency = (req.getCurrency() != null && !req.getCurrency().isBlank())
                                ? req.getCurrency()
                                : "INR";
                        if (!fetchedCurrency.isBlank() && !expectedCurrency.equalsIgnoreCase(fetchedCurrency)) {
                            log.error("Reconciliation currency mismatch for orderId={}: expected={}, got={}",
                                    refId, expectedCurrency, fetchedCurrency);
                            txHelper.runInNewTransaction(() -> rescheduleLockedRequest(reqId, now));
                            continue;
                        }
                        Object amountObj = captured.get("amount");
                        long expectedPaise = req.getAmount() != null ? Math.round(req.getAmount() * 100) : 0L;
                        if (expectedPaise > 0 && amountObj instanceof Number && ((Number) amountObj).longValue() < expectedPaise) {
                            log.error("Reconciliation amount mismatch for orderId={}: expectedPaise={}, got={}",
                                    refId, expectedPaise, ((Number) amountObj).longValue());
                            txHelper.runInNewTransaction(() -> rescheduleLockedRequest(reqId, now));
                            continue;
                        }
                        String capturedId = Objects.toString((Object) captured.get("id"), "");
                        Object methodObj = captured.get("method");
                        String method = methodObj != null ? methodObj.toString().toUpperCase(Locale.ROOT) : "RAZORPAY";
                        txHelper.runInNewTransaction(() -> activateLockedPendingRequest(reqId, capturedId, method));
                        continue;
                    }
                    txHelper.runInNewTransaction(() -> rescheduleLockedRequest(reqId, now));
                }
            } catch (Exception e) {
                String msg = e.getMessage() != null ? e.getMessage() : "";
                String lower = msg.toLowerCase(Locale.ROOT);
                if (lower.contains("429") || lower.contains("too many requests")) {
                    log.warn("Payment reconciliation rate-limited (HTTP 429) by Razorpay; stopping batch early at orderId={}", refId);
                    break;
                } else if (lower.contains("does not exist")) {
                    log.warn("Payment reconciliation: Razorpay ID {} does not exist (shop={}); marking FAILED",
                            refId,
                            req.getShop() != null ? req.getShop().getPublicCode() : "unknown");
                    txHelper.runInNewTransaction(() -> markPaymentFailed(refId, null, msg));
                } else {
                    log.error("Payment reconciliation error for orderId={}, shop={}: {}",
                            refId,
                            req.getShop() != null ? req.getShop().getPublicCode() : "unknown",
                            msg,
                            e);
                    txHelper.runInNewTransaction(() -> rescheduleLockedRequest(reqId, now));
                }
            }
        }
    }

    private void expirePendingRequestLocally(Long reqId) {
        if (reqId == null) {
            return;
        }
        subscriptionRequestRepo.findByIdForUpdate(reqId).ifPresent(locked -> {
            if (locked.getStatus() != RequestStatus.PENDING) {
                return;
            }
            locked.setStatus(RequestStatus.EXPIRED);
            locked.setFailureReason("Pending payment expired after 24 hours");
            locked.setNextCheckAt(null);
            subscriptionRequestRepo.save(locked);
            log.info("Expired stale pending subscription request locally after 24h: orderId={}, shop={}",
                    locked.getRazorpayOrderId(),
                    locked.getShop() != null ? locked.getShop().getPublicCode() : "unknown");
        });
    }

    private void activateLockedPendingRequest(Long reqId, String paymentId, String method) {
        if (reqId == null) {
            return;
        }
        subscriptionRequestRepo.findByIdForUpdate(reqId).ifPresent(locked -> {
            if (locked.getStatus() != RequestStatus.PENDING) {
                return;
            }
            if (isPaymentAlreadyProcessed(paymentId)) {
                log.warn("Duplicate paymentId skipped in reconciliation: paymentId={}, orderId={}",
                        paymentId, locked.getRazorpayOrderId());
                return;
            }
            activateSubscriptionForRequest(locked, paymentId, method);
        });
    }

    private void rescheduleLockedRequest(Long reqId, LocalDateTime now) {
        if (reqId == null) {
            return;
        }
        subscriptionRequestRepo.findByIdForUpdate(reqId).ifPresent(locked -> {
            if (locked.getStatus() != RequestStatus.PENDING) {
                return;
            }
            scheduleNextReconciliationCheck(locked, now);
        });
    }

    private boolean isPaymentInLink(PaymentLink link, String paymentId, Payment payment) {
        try {
            Object linkOrderId = link.has("order_id") ? link.get("order_id") : null;
            Object payOrderId = payment != null ? payment.get("order_id") : null;
            if (linkOrderId != null && payOrderId != null
                    && linkOrderId.toString().equals(payOrderId.toString())) {
                return true;
            }
            if (link.has("payments")) {
                Object paymentsObj = link.get("payments");
                if (paymentsObj instanceof org.json.JSONArray arr) {
                    for (int i = 0; i < arr.length(); i++) {
                        org.json.JSONObject item = arr.optJSONObject(i);
                        if (item != null && paymentId.equals(item.optString("payment_id", ""))) {
                            return true;
                        }
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return false;
    }

    private String extractPaymentIdFromLink(PaymentLink link, String fallbackRefId) {
        try {
            if (link.has("payments")) {
                Object paymentsObj = link.get("payments");
                if (paymentsObj instanceof org.json.JSONArray arr && arr.length() > 0) {
                    for (int i = arr.length() - 1; i >= 0; i--) {
                        org.json.JSONObject item = arr.optJSONObject(i);
                        if (item != null) {
                            String pid = item.optString("payment_id", "");
                            if (!pid.isBlank()) {
                                return pid;
                            }
                        }
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return "RECONCILED_" + fallbackRefId;
    }

    private void scheduleNextReconciliationCheck(SubscriptionRequest req, LocalDateTime now) {
        int currentStep = req.getReconcileAttempts() != null ? req.getReconcileAttempts() : 0;
        int nextStep = currentStep + 1;
        long delayMinutes = RECONCILE_INTERVAL_MINUTES.get(Math.min(nextStep, RECONCILE_INTERVAL_MINUTES.size() - 1));
        req.setReconcileAttempts(nextStep);
        req.setNextCheckAt(now.plusMinutes(delayMinutes));
        subscriptionRequestRepo.save(req);
    }


    /* ================= ADMIN OVERRIDE ================= */
    @Override
    @Transactional
    public void extendTrial(String shopCode, int days) {

        Shop shop = shopRepo.findByPublicCode(shopCode)
                .orElseThrow(() -> new RuntimeException("Shop not found"));

        Subscription sub = subscriptionRepo.findByShop(shop)
                .orElseThrow(() -> new RuntimeException("Subscription not found"));

        sub.setExpiryDate(sub.getExpiryDate().plusDays(days));
        sub.setStatus(SubscriptionStatus.TRIAL);

        subscriptionRepo.save(sub);
    }

    @Override
    @Transactional
    public void activate(String shopCode) {

        Shop shop = shopRepo.findByPublicCode(shopCode)
                .orElseThrow(() -> new RuntimeException("Shop not found"));

        Subscription sub = subscriptionRepo.findByShop(shop)
                .orElseThrow(() -> new RuntimeException("Subscription not found"));

        sub.setStatus(SubscriptionStatus.ACTIVE);
        subscriptionRepo.save(sub);
    }

    @Override
    public List<BillingHistoryResponse> getBillingHistory(String ownerEmail) {

        Shop shop = shopRepo.findByOwner_Email(ownerEmail)
                .orElseThrow(() -> new RuntimeException("Shop not found"));

        List<SubscriptionRequest> requests =
                subscriptionRequestRepo.findByShopOrderByRequestedAtDesc(shop);

        return requests.stream()
                .map(this::toBillingHistoryResponse)
                .toList();
    }

    @Override
    public Page<BillingHistoryResponse> getBillingHistoryPaged(String ownerEmail, Pageable pageable) {
        Shop shop = shopRepo.findByOwner_Email(ownerEmail)
                .orElseThrow(() -> new RuntimeException("Shop not found"));

        return subscriptionRequestRepo.findByShopOrderByRequestedAtDesc(shop, pageable)
                .map(this::toBillingHistoryResponse);
    }

    private BillingHistoryResponse toBillingHistoryResponse(SubscriptionRequest r) {
        return new BillingHistoryResponse(
                generateInvoiceNo(r),
                r.getRequestedAt(),
                r.getRequestedPlan().name(),
                r.getAmount(),
                r.getPaymentMethod() != null ? r.getPaymentMethod() : "RAZORPAY",
                r.getStatus()
        );
    }



    private String generateInvoiceNo(SubscriptionRequest req) {

        int year = req.getRequestedAt().getYear();
        long id = req.getId();

        return "INV-" + year + "-" + String.format("%04d", id);
    }


    /* ================= TRIAL & GRACE LIFECYCLE ================= */
    @Scheduled(cron = "0 0 9 * * ?")
    @Transactional
    public void handleTrialReminders() throws IOException {
        LocalDate today = LocalDate.now(appZoneId);
        List<Subscription> allSubs = subscriptionRepo.findAll();

        for (Subscription sub : allSubs) {
            if (sub.getStatus() == SubscriptionStatus.EXPIRED
                    || sub.getStatus() == SubscriptionStatus.SUSPENDED
                    || sub.getExpiryDate() == null) {
                continue;
            }

            long daysLeft = ChronoUnit.DAYS.between(today, sub.getExpiryDate());

            if (daysLeft == 7) {
                emailNotificationService.sendMail(
                        sub.getShop().getOwnerEmail(),
                        sub.getStatus() == SubscriptionStatus.GRACE ? "Grace period ending soon" : "Subscription ending soon",
                        "Your current plan ends in 7 days. Please renew to keep your shop active."
                );
            }

            if (daysLeft == 2) {
                notificationService.createNotification(
                        sub.getShop(),
                        "Plan ending soon",
                        "Your plan ends in 2 days"
                );
                emailNotificationService.sendMail(
                        sub.getShop().getOwnerEmail(),
                        "Plan ending soon",
                        "Your plan ends in 2 days. Please renew to avoid your shop going inactive."
                );
            }

            if (daysLeft < 0) {
                // Paid plan expired -> transition to 30-day Grace Period (FREE_TRIAL limits)
                if (sub.getPlan() != SubscriptionPlan.FREE_TRIAL && sub.getStatus() == SubscriptionStatus.ACTIVE) {
                    sub.setPlan(SubscriptionPlan.FREE_TRIAL);
                    planConfig.applyPlanConfig(sub, SubscriptionPlan.FREE_TRIAL);
                    sub.setStatus(SubscriptionStatus.GRACE);
                    sub.setStartDate(today);
                    sub.setExpiryDate(today.plusDays(30));
                    subscriptionRepo.save(sub);

                    notificationService.createNotification(
                            sub.getShop(),
                            "Grace Period Started",
                            "Your paid subscription expired. You have a 30-day Grace Period on Free Trial limits."
                    );
                    emailNotificationService.sendMail(
                            sub.getShop().getOwnerEmail(),
                            "30-Day Grace Period Started",
                            "Your paid subscription has expired. You now have a 30-day grace period on Free Trial limits before your public shop becomes inactive."
                    );
                } else {
                    // 30-day Free Trial or 30-day Grace Period expired -> strict EXPIRED + shop inactive
                    sub.setStatus(SubscriptionStatus.EXPIRED);
                    subscriptionRepo.save(sub);

                    Shop shop = sub.getShop();
                    shop.setActive(false);
                    shopRepo.save(shop);

                    notificationService.createNotification(
                            shop,
                            "Subscription Expired",
                            "Your 30-day free trial / grace period has expired. Your public shop is now inactive."
                    );
                    emailNotificationService.sendMail(
                            shop.getOwnerEmail(),
                            "Subscription Expired – Shop Inactive",
                            "Your 30-day free trial / grace period has expired and your public shop is now inactive. Please subscribe to reactivate your shop."
                    );

                    adminNotificationService.notifyAllAdmins(
                            "Plan Expired",
                            "Shop '" + shop.getPublicCode() + "' subscription expired and shop was set inactive.",
                            NotificationSourceType.SHOP_OWNER
                    );
                }
            }
        }
    }

    /* ================= EXPIRY CALC ================= */
    private LocalDate calculateExpiryFrom(SubscriptionPlan plan, LocalDate baseDate) {
        return switch (plan) {
            case RETAIL -> baseDate.plusMonths(1);
            case GROWTH -> baseDate.plusMonths(1);
            case BUSINESS -> baseDate.plusYears(1);
            default -> baseDate.plusDays(30);
        };
    }



    private String HmacSHA256(String data, String secret) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            SecretKeySpec secretKey =
                    new SecretKeySpec(secret.getBytes(), "HmacSHA256");
            mac.init(secretKey);
            byte[] raw = mac.doFinal(data.getBytes());
            return Base64.getEncoder().encodeToString(raw);
        } catch (Exception e) {
            throw new RuntimeException("Signature error");
        }
    }
}
