package com.synix.uwait_backend.service;

import com.synix.uwait_backend.config.PlanConfig;
import com.synix.uwait_backend.controller.RazorpayWebhookController;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.test.util.ReflectionTestUtils;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class SubscriptionWebhookAndIdempotencyTest {

    @Mock private SubscriptionRepository subscriptionRepo;
    @Mock private ShopRepository shopRepo;
    @Mock private NotificationService notificationService;
    @Mock private EmailService emailService;
    @Mock private SubscriptionRequestRepository subscriptionRequestRepo;
    @Mock private RazorpayWebhookEventRepository webhookEventRepo;
    @Mock private AdminNotificationService adminNotificationService;
    @Mock private AdminRepository adminRepo;
    @Mock private EmailNotificationService emailNotificationService;

    private PlanConfig planConfig;
    private SubscriptionPaymentTxHelper txHelper;
    private SubscriptionServiceImpl service;
    private RazorpayWebhookController webhookController;

    private static final String WEBHOOK_SECRET = "test_webhook_secret_123456";
    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

    @BeforeEach
    void setUp() {
        planConfig = new PlanConfig();
        txHelper = new SubscriptionPaymentTxHelper();
        service = new SubscriptionServiceImpl(
                subscriptionRepo,
                shopRepo,
                planConfig,
                notificationService,
                emailService,
                subscriptionRequestRepo,
                webhookEventRepo,
                txHelper,
                adminNotificationService,
                adminRepo,
                emailNotificationService,
                IST
        );
        ReflectionTestUtils.setField(service, "webhookSecret", WEBHOOK_SECRET);
        ReflectionTestUtils.setField(service, "apiKey", "");
        ReflectionTestUtils.setField(service, "apiSecretKey", "");
        webhookController = new RazorpayWebhookController(service);
    }

    private String sign(String payload) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(WEBHOOK_SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return HexFormat.of().formatHex(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void webhookRejectsInvalidSignature() {
        ResponseEntity<?> res = webhookController.handleRazorpayWebhook(
                "{\"event\":\"payment_link.paid\"}", "bad_sig", "evt_1");
        assertEquals(401, res.getStatusCode().value());
    }

    @Test
    void webhookPaymentLinkPaidIsIdempotentWhenCalledTwice() throws Exception {
        Shop shop = new Shop();
        shop.setId(UUID.randomUUID());
        shop.setPublicCode("SHOP01");
        shop.setActive(false);

        Subscription sub = Subscription.builder()
                .shop(shop)
                .plan(SubscriptionPlan.FREE_TRIAL)
                .status(SubscriptionStatus.EXPIRED)
                .startDate(LocalDate.now(IST).minusDays(35))
                .expiryDate(LocalDate.now(IST).minusDays(5))
                .build();

        SubscriptionRequest req = SubscriptionRequest.builder()
                .id(1L)
                .shop(shop)
                .requestedPlan(SubscriptionPlan.RETAIL)
                .amount(199.0)
                .currency("INR")
                .razorpayOrderId("plink_abc123")
                .status(RequestStatus.PENDING)
                .requestedAt(LocalDateTime.now(IST).minusMinutes(2))
                .build();

        String body = """
                {"event":"payment_link.paid","payload":{"payment_link":{"entity":{"id":"plink_abc123","status":"paid"}},"payment":{"entity":{"id":"pay_xyz","status":"captured","amount":19900,"currency":"INR","method":"upi"}}}}
                """.trim();
        String sig = sign(body);

        RazorpayWebhookEvent persistedEvent = RazorpayWebhookEvent.builder()
                .id(10L)
                .eventId("evt_paid_1")
                .eventType("payment_link.paid")
                .targetRef("plink_abc123")
                .paymentId("pay_xyz")
                .payload(body)
                .status(WebhookEventStatus.RECEIVED)
                .attempts(0)
                .build();

        when(webhookEventRepo.findByEventId("evt_paid_1"))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(persistedEvent));
        when(webhookEventRepo.saveAndFlush(any(RazorpayWebhookEvent.class))).thenAnswer(inv -> {
            RazorpayWebhookEvent ev = inv.getArgument(0);
            if (ev.getId() == null) ev.setId(10L);
            return ev;
        });
        when(webhookEventRepo.findByIdForUpdate(10L)).thenReturn(Optional.of(persistedEvent));
        when(subscriptionRequestRepo.findByRazorpayOrderIdForUpdate("plink_abc123")).thenReturn(Optional.of(req));
        when(subscriptionRequestRepo.existsByRazorpayPaymentIdAndStatus("pay_xyz", RequestStatus.SUCCESS))
                .thenReturn(false);
        when(subscriptionRequestRepo.existsByShopAndStatusAndIdNotAndRequestedAtAfter(
                eq(shop), eq(RequestStatus.SUCCESS), eq(1L), any(LocalDateTime.class)))
                .thenReturn(false);
        when(subscriptionRepo.findByShopForUpdate(shop)).thenReturn(Optional.of(sub));
        when(adminRepo.findAll()).thenReturn(List.of());

        // First webhook activates
        ResponseEntity<?> first = webhookController.handleRazorpayWebhook(body, sig, "evt_paid_1");
        assertEquals(200, first.getStatusCode().value());
        assertEquals(RequestStatus.SUCCESS, req.getStatus());
        assertEquals("UPI", req.getPaymentMethod());
        assertEquals(WebhookEventStatus.PROCESSED, persistedEvent.getStatus());
        assertTrue(shop.isActive());

        // Second webhook with same eventId is a no-op (idempotent)
        ResponseEntity<?> second = webhookController.handleRazorpayWebhook(body, sig, "evt_paid_1");
        assertEquals(200, second.getStatusCode().value());
        verify(subscriptionRepo, times(1)).save(sub);
        verify(notificationService, times(1)).createNotification(eq(shop), any(), any());
    }

    @Test
    void webhookPaymentFailedRecordsReasonAndMarksFailed() throws Exception {
        Shop shop = new Shop();
        shop.setId(UUID.randomUUID());
        shop.setPublicCode("SHOP02");

        SubscriptionRequest req = SubscriptionRequest.builder()
                .id(2L)
                .shop(shop)
                .requestedPlan(SubscriptionPlan.GROWTH)
                .razorpayOrderId("order_fail1")
                .status(RequestStatus.PENDING)
                .build();

        String body = """
                {"event":"payment.failed","payload":{"payment":{"entity":{"id":"pay_f1","order_id":"order_fail1","error_code":"BAD_REQUEST_ERROR","error_description":"Insufficient funds"}}}}
                """.trim();

        RazorpayWebhookEvent ev = RazorpayWebhookEvent.builder()
                .id(20L)
                .eventId("evt_fail_1")
                .payload(body)
                .status(WebhookEventStatus.RECEIVED)
                .build();

        when(webhookEventRepo.findByEventId("evt_fail_1")).thenReturn(Optional.empty());
        when(webhookEventRepo.saveAndFlush(any(RazorpayWebhookEvent.class))).thenReturn(ev);
        when(webhookEventRepo.findByIdForUpdate(20L)).thenReturn(Optional.of(ev));
        when(subscriptionRequestRepo.findByRazorpayOrderIdForUpdate("order_fail1")).thenReturn(Optional.of(req));
        when(adminRepo.findAll()).thenReturn(List.of());

        ResponseEntity<?> res = webhookController.handleRazorpayWebhook(body, sign(body), "evt_fail_1");

        assertEquals(200, res.getStatusCode().value());
        assertEquals(RequestStatus.FAILED, req.getStatus());
        assertEquals("BAD_REQUEST_ERROR: Insufficient funds", req.getFailureReason());
        assertEquals(WebhookEventStatus.PROCESSED, ev.getStatus());
        verify(subscriptionRequestRepo, times(1)).save(req);
    }

    @Test
    void webhookRejectsAmountMismatchAndMarksEventFailedForRetry() throws Exception {
        Shop shop = new Shop();
        shop.setId(UUID.randomUUID());
        shop.setPublicCode("SHOP_AMT");

        SubscriptionRequest req = SubscriptionRequest.builder()
                .id(21L)
                .shop(shop)
                .requestedPlan(SubscriptionPlan.GROWTH)
                .amount(299.0)
                .currency("INR")
                .razorpayOrderId("order_underpaid")
                .status(RequestStatus.PENDING)
                .build();

        String body = """
                {"event":"payment.captured","payload":{"payment":{"entity":{"id":"pay_low","order_id":"order_underpaid","status":"captured","amount":100,"currency":"INR","method":"upi"}}}}
                """.trim();

        RazorpayWebhookEvent ev = RazorpayWebhookEvent.builder()
                .id(21L)
                .eventId("evt_low_amt")
                .payload(body)
                .status(WebhookEventStatus.RECEIVED)
                .build();

        when(webhookEventRepo.findByEventId("evt_low_amt")).thenReturn(Optional.empty());
        when(webhookEventRepo.saveAndFlush(any(RazorpayWebhookEvent.class))).thenReturn(ev);
        when(webhookEventRepo.findByIdForUpdate(21L)).thenReturn(Optional.of(ev));
        when(webhookEventRepo.findById(21L)).thenReturn(Optional.of(ev));
        when(subscriptionRequestRepo.findByRazorpayOrderIdForUpdate("order_underpaid")).thenReturn(Optional.of(req));
        when(subscriptionRequestRepo.existsByRazorpayPaymentIdAndStatus("pay_low", RequestStatus.SUCCESS))
                .thenReturn(false);

        ResponseEntity<?> res = webhookController.handleRazorpayWebhook(body, sign(body), "evt_low_amt");

        assertEquals(500, res.getStatusCode().value());
        assertEquals(WebhookEventStatus.FAILED, ev.getStatus());
        assertEquals(RequestStatus.PENDING, req.getStatus());
        verify(subscriptionRepo, never()).save(any());
    }

    @Test
    void latePaymentWebhookActivatesExpiredRequestWhenNoNewerSubscriptionExists() {
        Shop shop = new Shop();
        shop.setId(UUID.randomUUID());
        shop.setPublicCode("SHOP_LATE_OK");
        shop.setActive(false);

        Subscription sub = Subscription.builder()
                .shop(shop)
                .plan(SubscriptionPlan.FREE_TRIAL)
                .status(SubscriptionStatus.EXPIRED)
                .startDate(LocalDate.now(IST).minusDays(35))
                .expiryDate(LocalDate.now(IST).minusDays(5))
                .build();

        SubscriptionRequest expiredReq = SubscriptionRequest.builder()
                .id(30L)
                .shop(shop)
                .requestedPlan(SubscriptionPlan.RETAIL)
                .amount(199.0)
                .currency("INR")
                .razorpayOrderId("plink_late1")
                .status(RequestStatus.EXPIRED)
                .requestedAt(LocalDateTime.now(IST).minusHours(26))
                .build();

        when(subscriptionRequestRepo.findByRazorpayOrderIdForUpdate("plink_late1")).thenReturn(Optional.of(expiredReq));
        when(subscriptionRequestRepo.existsByRazorpayPaymentIdAndStatus("pay_late1", RequestStatus.SUCCESS)).thenReturn(false);
        when(subscriptionRequestRepo.existsByShopAndStatusAndIdNotAndRequestedAtAfter(
                eq(shop), eq(RequestStatus.SUCCESS), eq(30L), any(LocalDateTime.class)))
                .thenReturn(false);
        when(subscriptionRepo.findByShopForUpdate(shop)).thenReturn(Optional.of(sub));
        when(adminRepo.findAll()).thenReturn(List.of());

        service.activateFromWebhook("plink_late1", "pay_late1", "upi", 19900L, "INR");

        assertEquals(RequestStatus.SUCCESS, expiredReq.getStatus());
        assertEquals("pay_late1", expiredReq.getRazorpayPaymentId());
        assertEquals(SubscriptionPlan.RETAIL, sub.getPlan());
        assertEquals(SubscriptionStatus.ACTIVE, sub.getStatus());
        assertTrue(shop.isActive());
    }

    @Test
    void latePaymentWebhookDoesNotOverwriteNewerSubscription() {
        Shop shop = new Shop();
        shop.setId(UUID.randomUUID());
        shop.setPublicCode("SHOP_LATE_SAFE");

        SubscriptionRequest oldExpired = SubscriptionRequest.builder()
                .id(31L)
                .shop(shop)
                .requestedPlan(SubscriptionPlan.RETAIL)
                .amount(199.0)
                .currency("INR")
                .razorpayOrderId("plink_old_late")
                .status(RequestStatus.EXPIRED)
                .requestedAt(LocalDateTime.now(IST).minusHours(30))
                .build();

        when(subscriptionRequestRepo.findByRazorpayOrderIdForUpdate("plink_old_late"))
                .thenReturn(Optional.of(oldExpired));
        when(subscriptionRequestRepo.existsByRazorpayPaymentIdAndStatus("pay_late2", RequestStatus.SUCCESS))
                .thenReturn(false);
        when(subscriptionRequestRepo.existsByShopAndStatusAndIdNotAndRequestedAtAfter(
                eq(shop), eq(RequestStatus.SUCCESS), eq(31L), any(LocalDateTime.class)))
                .thenReturn(true);
        when(adminRepo.findAll()).thenReturn(List.of());

        service.activateFromWebhook("plink_old_late", "pay_late2", "upi", 19900L, "INR");

        assertEquals(RequestStatus.SUCCESS, oldExpired.getStatus());
        assertEquals("pay_late2", oldExpired.getRazorpayPaymentId());
        assertTrue(oldExpired.getFailureReason().contains("newer subscription already active"));
        verify(subscriptionRepo, never()).findByShopForUpdate(any());
        verify(subscriptionRepo, never()).save(any());
    }

    @Test
    void reconcilePendingPaymentsExpiresRequestsOlderThan24HoursLocally() {
        Shop shop = new Shop();
        shop.setId(UUID.randomUUID());
        shop.setPublicCode("SHOP03");

        SubscriptionRequest stale = SubscriptionRequest.builder()
                .id(3L)
                .shop(shop)
                .requestedPlan(SubscriptionPlan.RETAIL)
                .razorpayOrderId("plink_old")
                .status(RequestStatus.PENDING)
                .requestedAt(LocalDateTime.now(IST).minusHours(25))
                .nextCheckAt(LocalDateTime.now(IST).minusMinutes(1))
                .build();

        when(subscriptionRequestRepo.findDuePendingRequests(any(LocalDateTime.class), any(Pageable.class)))
                .thenReturn(List.of(stale));
        when(subscriptionRequestRepo.findByIdForUpdate(3L)).thenReturn(Optional.of(stale));

        service.reconcilePendingPayments();

        assertEquals(RequestStatus.EXPIRED, stale.getStatus());
        assertEquals("Pending payment expired after 24 hours", stale.getFailureReason());
        assertNull(stale.getNextCheckAt());
        verify(subscriptionRequestRepo, times(1)).save(stale);
    }

    @Test
    void recordOrGetWebhookEventRecoversFromConcurrentDuplicateInsert() {
        RazorpayWebhookEvent existing = RazorpayWebhookEvent.builder()
                .id(99L)
                .eventId("evt_concurrent")
                .status(WebhookEventStatus.PROCESSED)
                .build();

        when(webhookEventRepo.findByEventId("evt_concurrent"))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(existing));
        when(webhookEventRepo.saveAndFlush(any(RazorpayWebhookEvent.class)))
                .thenThrow(new DataIntegrityViolationException("duplicate key"));

        RazorpayWebhookEvent result = service.recordOrGetWebhookEvent(
                "evt_concurrent",
                "{\"event\":\"payment_link.paid\",\"payload\":{}}"
        );

        assertEquals(99L, result.getId());
        assertEquals(WebhookEventStatus.PROCESSED, result.getStatus());
    }

    @Test
    void retryFailedWebhookEventsRecoversFailedEvent() {
        Shop shop = new Shop();
        shop.setId(UUID.randomUUID());
        shop.setPublicCode("SHOP_RETRY");

        SubscriptionRequest req = SubscriptionRequest.builder()
                .id(50L)
                .shop(shop)
                .requestedPlan(SubscriptionPlan.RETAIL)
                .razorpayOrderId("order_retry1")
                .status(RequestStatus.PENDING)
                .build();

        String body = """
                {"event":"payment.failed","payload":{"payment":{"entity":{"id":"pay_r1","order_id":"order_retry1","error_code":"GATEWAY_ERROR","error_description":"Timeout"}}}}
                """.trim();

        RazorpayWebhookEvent failedEv = RazorpayWebhookEvent.builder()
                .id(55L)
                .eventId("evt_retry_1")
                .payload(body)
                .status(WebhookEventStatus.FAILED)
                .attempts(1)
                .build();

        when(webhookEventRepo.findRetryableEvents(eq(5), any(LocalDateTime.class), any(Pageable.class)))
                .thenReturn(List.of(failedEv));
        when(webhookEventRepo.findByIdForUpdate(55L)).thenReturn(Optional.of(failedEv));
        when(subscriptionRequestRepo.findByRazorpayOrderIdForUpdate("order_retry1")).thenReturn(Optional.of(req));
        when(adminRepo.findAll()).thenReturn(List.of());

        service.retryFailedWebhookEvents();

        assertEquals(WebhookEventStatus.PROCESSED, failedEv.getStatus());
        assertEquals(RequestStatus.FAILED, req.getStatus());
    }

    @Test
    void latePaymentWebhookDoesNotOverwriteAdminActivatedSubscription() {
        Shop shop = new Shop();
        shop.setId(UUID.randomUUID());
        shop.setPublicCode("SHOP_ADMIN_ACTIVE");

        Subscription adminSub = Subscription.builder()
                .shop(shop)
                .plan(SubscriptionPlan.BUSINESS)
                .status(SubscriptionStatus.ACTIVE)
                .startDate(LocalDate.now(IST))
                .expiryDate(LocalDate.now(IST).plusDays(365))
                .build();

        SubscriptionRequest oldExpired = SubscriptionRequest.builder()
                .id(60L)
                .shop(shop)
                .requestedPlan(SubscriptionPlan.RETAIL)
                .amount(199.0)
                .currency("INR")
                .razorpayOrderId("plink_admin_safe")
                .status(RequestStatus.EXPIRED)
                .requestedAt(LocalDateTime.now(IST).minusDays(2))
                .build();

        when(subscriptionRequestRepo.findByRazorpayOrderIdForUpdate("plink_admin_safe"))
                .thenReturn(Optional.of(oldExpired));
        when(subscriptionRequestRepo.existsByRazorpayPaymentIdAndStatus("pay_late_adm", RequestStatus.SUCCESS))
                .thenReturn(false);
        when(subscriptionRequestRepo.existsByShopAndStatusAndIdNotAndRequestedAtAfter(
                eq(shop), eq(RequestStatus.SUCCESS), eq(60L), any(LocalDateTime.class)))
                .thenReturn(false);
        when(subscriptionRepo.findByShopForUpdate(shop)).thenReturn(Optional.of(adminSub));
        when(adminRepo.findAll()).thenReturn(List.of());

        service.activateFromWebhook("plink_admin_safe", "pay_late_adm", "upi", 19900L, "INR");

        assertEquals(RequestStatus.SUCCESS, oldExpired.getStatus());
        assertEquals("pay_late_adm", oldExpired.getRazorpayPaymentId());
        assertEquals(SubscriptionPlan.BUSINESS, adminSub.getPlan());
        verify(subscriptionRepo, never()).save(any());
    }

    @Test
    void reconcileBackoffScheduleUses15m1h6hIntervals() {
        SubscriptionRequest req = SubscriptionRequest.builder()
                .id(40L)
                .razorpayOrderId("plink_backoff")
                .reconcileAttempts(0)
                .build();

        LocalDateTime t0 = LocalDateTime.of(2026, 12, 27, 12, 0);

        ReflectionTestUtils.invokeMethod(service, "scheduleNextReconciliationCheck", req, t0);
        assertEquals(1, req.getReconcileAttempts());
        assertEquals(15L, ChronoUnit.MINUTES.between(t0, req.getNextCheckAt()));

        ReflectionTestUtils.invokeMethod(service, "scheduleNextReconciliationCheck", req, t0);
        assertEquals(2, req.getReconcileAttempts());
        assertEquals(60L, ChronoUnit.MINUTES.between(t0, req.getNextCheckAt()));

        ReflectionTestUtils.invokeMethod(service, "scheduleNextReconciliationCheck", req, t0);
        assertEquals(3, req.getReconcileAttempts());
        assertEquals(360L, ChronoUnit.MINUTES.between(t0, req.getNextCheckAt()));
    }

    @Test
    void verifyAndActivateRejectsWrongShopAndReplayedPaymentId() {
        Shop ownerShop = new Shop();
        ownerShop.setId(UUID.randomUUID());
        Shop otherShop = new Shop();
        otherShop.setId(UUID.randomUUID());

        SubscriptionRequest otherOrder = SubscriptionRequest.builder()
                .shop(otherShop)
                .razorpayOrderId("plink_other")
                .status(RequestStatus.PENDING)
                .build();

        when(shopRepo.findByOwner_Email("owner@qshopn.com")).thenReturn(Optional.of(ownerShop));
        when(subscriptionRequestRepo.findByRazorpayOrderIdForUpdate("plink_other")).thenReturn(Optional.of(otherOrder));

        RuntimeException wrongShop = assertThrows(RuntimeException.class,
                () -> service.verifyAndActivate("owner@qshopn.com", "plink_other", "pay_1"));
        assertTrue(wrongShop.getMessage().toLowerCase().contains("unauthorized"));

        SubscriptionRequest ownOrder = SubscriptionRequest.builder()
                .shop(ownerShop)
                .razorpayOrderId("plink_own")
                .status(RequestStatus.PENDING)
                .build();
        when(subscriptionRequestRepo.findByRazorpayOrderIdForUpdate("plink_own")).thenReturn(Optional.of(ownOrder));
        when(subscriptionRequestRepo.existsByRazorpayPaymentIdAndStatus("pay_used", RequestStatus.SUCCESS))
                .thenReturn(true);

        RuntimeException replay = assertThrows(RuntimeException.class,
                () -> service.verifyAndActivate("owner@qshopn.com", "plink_own", "pay_used"));
        assertTrue(replay.getMessage().toLowerCase().contains("already been used"));
    }
}
