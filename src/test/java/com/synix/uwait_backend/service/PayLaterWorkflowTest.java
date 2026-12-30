package com.synix.uwait_backend.service;

import com.synix.uwait_backend.dto.CreateOrderItemRequest;
import com.synix.uwait_backend.dto.CreateOrderRequest;
import com.synix.uwait_backend.model.*;
import com.synix.uwait_backend.model.subscription.Subscription;
import com.synix.uwait_backend.repository.*;
import com.synix.uwait_backend.scheduler.PayLaterReminderScheduler;
import com.synix.uwait_backend.service.emailsend.EmailService;
import com.synix.uwait_backend.util.PaymentImageValidator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PayLaterWorkflowTest {

    @Mock private OrderRepository orderRepo;
    @Mock private ShopRepository shopRepo;
    @Mock private ProductRepository productRepo;
    @Mock private FileStorageService fileStorage;
    @Mock private EmailService emailService;
    @Mock private OrderRequestRepository orderRequestRepo;
    @Mock private SubscriptionGuardService subscriptionGuard;
    @Mock private NotificationService notificationService;
    @Mock private StockHistoryRepository stockHistoryRepo;
    @Mock private PromoCodeService promoCodeService;
    @Mock private PaymentImageValidator paymentImageValidator;
    @Mock private PaymentProofAuditRepository paymentProofAuditRepo;
    @Mock private OrderTimelineEventRepository timelineRepo;
    @Mock private StockManagementService stockManagementService;
    @Mock private MoneyCalculationService moneyCalculationService;
    @Mock private ShopAuthorizationService shopAuthorizationService;
    @Mock private EmailNotificationService emailNotificationService;
    @Mock private NotificationRepository notificationRepo;

    private ZoneId appZoneId;
    private OrderServiceImpl orderService;
    private PayLaterReminderScheduler reminderScheduler;

    private Shop shop;
    private Subscription subscription;
    private Product product;

    @BeforeEach
    void setUp() {
        appZoneId = ZoneId.of("Asia/Kolkata");
        orderService = new OrderServiceImpl(
                orderRepo, shopRepo, productRepo, fileStorage, emailService,
                orderRequestRepo, subscriptionGuard, notificationService, stockHistoryRepo,
                promoCodeService, paymentImageValidator, paymentProofAuditRepo, timelineRepo,
                stockManagementService, new MoneyCalculationService(), shopAuthorizationService,
                emailNotificationService, appZoneId, new OrderTrackAccess()
        );
        reminderScheduler = new PayLaterReminderScheduler(orderRepo, emailNotificationService, appZoneId);

        shop = new Shop();
        shop.setId(UUID.randomUUID());
        shop.setPublicCode("SHOP1");
        shop.setShopName("Demo Shop");
        shop.setOwnerEmail("owner@example.com");
        shop.setUpiId("demo@upi");
        shop.setActive(true);

        subscription = new Subscription();
        subscription.setId(2L);
        subscription.setShop(shop);

        product = new Product();
        product.setId(10L);
        product.setName("Ceramic Mug");
        product.setShop(shop);
        product.setActive(true);
        product.setStock(5);
        product.setSellingPrice(new BigDecimal("200"));
        product.setDeliveryCharge(new BigDecimal("40"));
        product.setAllowCod(true);
        product.setAllowUpi(true);
    }

    @Test
    void placeOrder_payLaterSetsThreeHourReminderSendsCustomerEmailAndOwnerPendingNotification() throws Exception {
        CreateOrderItemRequest itemReq = new CreateOrderItemRequest();
        itemReq.setProductId(10L);
        itemReq.setQuantity(1);

        CreateOrderRequest req = new CreateOrderRequest();
        req.setCustomerName("Asha K");
        req.setCustomerPhone("9876543210");
        req.setCustomerEmail("asha@example.com");
        req.setDeliveryAddress("12 Main Street, Chennai, 600001");
        req.setPayLater(true);
        req.setItems(List.of(itemReq));

        when(shopRepo.findByPublicCode("SHOP1")).thenReturn(Optional.of(shop));
        when(subscriptionGuard.validateWritable(shop)).thenReturn(subscription);
        when(orderRepo.countCurrentMonthOrders(shop.getId())).thenReturn(0L);
        when(productRepo.findByIdForUpdate(10L)).thenReturn(Optional.of(product));
        when(orderRepo.findTopByOrderNumberStartingWithOrderByIdDesc(anyString())).thenReturn(Optional.empty());
        when(orderRepo.save(any(Order.class))).thenAnswer(inv -> {
            Order o = inv.getArgument(0);
            o.setId(99L);
            return o;
        });

        Order saved = orderService.placeOrder("SHOP1", req, PaymentMode.UPI);

        assertTrue(Boolean.TRUE.equals(saved.getPayLater()));
        assertNotNull(saved.getPaymentReminderDueAt());
        assertEquals(0, saved.getPaymentReminderAttempts());
        verify(notificationService).createNotificationIdempotent(
                eq(shop),
                eq("New Pay Later Order (Payment Pending)"),
                contains("Payment Pending"),
                anyString()
        );
        verify(emailNotificationService).sendMail(
                eq("asha@example.com"),
                contains("Payment Pending"),
                contains("/SHOP1/order-track")
        );
    }

    @Test
    void confirmPayment_clearsReminderSendsCustomerSuccessEmailAndOwnerNotification() throws Exception {
        Order order = new Order();
        order.setId(45L);
        order.setOrderNumber("2026-12-00005");
        order.setCustomerName("Asha");
        order.setCustomerEmail("asha@example.com");
        order.setShop(shop);
        order.setPaymentMode(PaymentMode.UPI);
        order.setPayLater(true);
        order.setPaymentReminderDueAt(LocalDateTime.now(appZoneId).plusHours(2));
        order.setStatus(OrderStatus.NEW);
        order.setTotalAmount(new BigDecimal("240.00"));

        MockMultipartFile file = new MockMultipartFile("screenshot", "proof.png", "image/png", new byte[]{1, 2, 3});
        PaymentImageValidator.ValidationResult validResult = PaymentImageValidator.ValidationResult.builder()
                .valid(true)
                .sha256Hash("abcdef1234567890")
                .status(VerificationStatus.PENDING_REVIEW)
                .score(65)
                .notes("Looks valid")
                .build();

        when(orderRepo.findByIdForUpdate(45L)).thenReturn(Optional.of(order));
        when(paymentImageValidator.validate(any(), any(), any(), any())).thenReturn(validResult);
        when(orderRepo.existsByPaymentScreenshotHashAndIdNot("abcdef1234567890", 45L)).thenReturn(false);
        when(fileStorage.storePaymentScreenshot(file, 45L)).thenReturn("/uploads/payments/order_45.png");

        orderService.confirmPayment(45L, file);

        assertEquals(OrderStatus.PAID, order.getStatus());
        assertNull(order.getPaymentReminderDueAt());
        verify(notificationService).createNotificationIdempotent(
                eq(shop),
                eq("UPI Payment Completed"),
                contains("2026-12-00005"),
                eq("2026-12-00005")
        );
        verify(emailNotificationService).sendMail(
                eq("asha@example.com"),
                contains("Payment Successful"),
                contains("ORDER_45-ABCDEF12")
        );
    }

    @Test
    void reminderScheduler_sendsOnceForEligibleUnpaidOrder() {
        Order order = new Order();
        order.setId(45L);
        order.setOrderNumber("2026-12-00005");
        order.setCustomerName("Asha");
        order.setCustomerEmail("asha@example.com");
        order.setShop(shop);
        order.setPaymentMode(PaymentMode.UPI);
        order.setPayLater(true);
        order.setStatus(OrderStatus.NEW);
        order.setTotalAmount(new BigDecimal("240.00"));
        order.setPaymentReminderDueAt(LocalDateTime.now(appZoneId).minusMinutes(5));
        order.setPaymentReminderAttempts(0);

        when(orderRepo.findByIdForUpdate(45L)).thenReturn(Optional.of(order));

        boolean sent = reminderScheduler.sendReminderForOrder(45L);

        assertTrue(sent);
        assertNotNull(order.getPaymentReminderSentAt());
        verify(emailNotificationService, times(1)).sendMail(
                eq("asha@example.com"),
                contains("Payment Reminder"),
                contains("/SHOP1/order-track")
        );
    }

    @Test
    void reminderScheduler_suppressesPaidCancelledAndAlreadyRemindedOrders() {
        Order paid = new Order();
        paid.setId(1L);
        paid.setPayLater(true);
        paid.setPaymentMode(PaymentMode.UPI);
        paid.setStatus(OrderStatus.PAID);
        paid.setCustomerEmail("a@b.com");

        Order cancelled = new Order();
        cancelled.setId(2L);
        cancelled.setPayLater(true);
        cancelled.setPaymentMode(PaymentMode.UPI);
        cancelled.setStatus(OrderStatus.CANCELLED);
        cancelled.setCustomerEmail("a@b.com");

        Order alreadySent = new Order();
        alreadySent.setId(3L);
        alreadySent.setPayLater(true);
        alreadySent.setPaymentMode(PaymentMode.UPI);
        alreadySent.setStatus(OrderStatus.NEW);
        alreadySent.setCustomerEmail("a@b.com");
        alreadySent.setPaymentReminderSentAt(LocalDateTime.now(appZoneId).minusMinutes(10));

        when(orderRepo.findByIdForUpdate(1L)).thenReturn(Optional.of(paid));
        when(orderRepo.findByIdForUpdate(2L)).thenReturn(Optional.of(cancelled));
        when(orderRepo.findByIdForUpdate(3L)).thenReturn(Optional.of(alreadySent));

        assertFalse(reminderScheduler.sendReminderForOrder(1L));
        assertFalse(reminderScheduler.sendReminderForOrder(2L));
        assertFalse(reminderScheduler.sendReminderForOrder(3L));
        verify(emailNotificationService, never()).sendMail(any(), any(), any());
    }

    @Test
    void reminderScheduler_logsFailureIncrementsAttemptAndSchedulesRetry() {
        Order order = new Order();
        order.setId(46L);
        order.setOrderNumber("2026-12-00006");
        order.setCustomerName("Asha");
        order.setCustomerEmail("asha@example.com");
        order.setShop(shop);
        order.setPaymentMode(PaymentMode.UPI);
        order.setPayLater(true);
        order.setStatus(OrderStatus.NEW);
        order.setTotalAmount(new BigDecimal("199.00"));
        order.setPaymentReminderDueAt(LocalDateTime.now(appZoneId).minusMinutes(1));
        order.setPaymentReminderAttempts(0);

        when(orderRepo.findByIdForUpdate(46L)).thenReturn(Optional.of(order));
        doThrow(new RuntimeException("SMTP timeout")).when(emailNotificationService)
                .sendMail(anyString(), anyString(), anyString());

        boolean sent = reminderScheduler.sendReminderForOrder(46L);

        assertFalse(sent);
        assertNull(order.getPaymentReminderSentAt());
        assertEquals(1, order.getPaymentReminderAttempts());
        assertEquals("SMTP timeout", order.getPaymentReminderLastError());
        assertTrue(order.getPaymentReminderDueAt().isAfter(LocalDateTime.now(appZoneId)));
    }

    @Test
    void notificationService_isolatesShopNotificationsAndPreventsDuplicates() {
        NotificationServiceImpl realNotifService = new NotificationServiceImpl(notificationRepo);
        Shop otherShop = new Shop();
        otherShop.setId(UUID.randomUUID());

        Notification shopANotif = new Notification();
        shopANotif.setId(77L);
        shopANotif.setShop(shop);

        when(notificationRepo.findById(77L)).thenReturn(Optional.of(shopANotif));
        assertThrows(ResponseStatusException.class,
                () -> realNotifService.markAsReadForShop(77L, otherShop));

        when(notificationRepo.existsByShopAndTitleAndOrderNumber(shop, "UPI Payment Completed", "2026-12-00005"))
                .thenReturn(true);
        realNotifService.createNotificationIdempotent(shop, "UPI Payment Completed", "msg", "2026-12-00005");
        verify(notificationRepo, never()).save(any(Notification.class));
    }
}

