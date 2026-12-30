package com.synix.uwait_backend.service;

import com.synix.uwait_backend.model.*;
import com.synix.uwait_backend.repository.*;
import com.synix.uwait_backend.service.emailsend.EmailService;
import com.synix.uwait_backend.util.PaymentImageValidator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;

import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class UpiPaymentCancellationTest {

    @Mock private OrderRepository orderRepo;
    @Mock private ShopRepository shopRepo;
    @Mock private ProductRepository productRepo;
    @Mock private FileStorageService fileStorage;
    @Mock private EmailService emailService;
    @Mock private OrderRequestRepository orderRequestRepo;
    @Mock private SubscriptionGuardService subscriptionGuard;
    @Mock private NotificationService notificationService;
    @Mock private StockHistoryRepository stockHistoryRepo;
    @Mock private PaymentImageValidator paymentImageValidator;
    @Mock private PaymentProofAuditRepository paymentProofAuditRepo;
    @Mock private EmailNotificationService emailNotificationService;
    @Mock private OrderTimelineEventRepository timelineRepo;
    @Mock private StockManagementService stockManagementService;
    @Mock private PromoCodeService promoCodeService;

    @InjectMocks
    private OrderServiceImpl orderService;

    private Shop shop;
    private Order order;

    @BeforeEach
    void setUp() {
        shop = new Shop();
        shop.setId(UUID.randomUUID());
        shop.setPublicCode("SHOP1");
        shop.setShopName("Demo Shop");
        shop.setOwnerEmail("owner@example.com");
        shop.setUpiId("demo@upi");

        order = new Order();
        order.setId(45L);
        order.setOrderNumber("2026-12-00005");
        order.setShop(shop);
        order.setPaymentMode(PaymentMode.UPI);
        order.setStatus(OrderStatus.NEW);
        order.setTotalAmount(new BigDecimal("99.5"));
    }

    @Test
    void generateUpiLink_formatsPaiseToTwoDecimals() {
        when(orderRepo.findById(45L)).thenReturn(Optional.of(order));

        String link = orderService.generateUpiLink(45L);

        assertTrue(link.contains("&am=99.50&"), "Expected 2-decimal amount in: " + link);
        assertTrue(link.contains("pn=Demo%20Shop"), "Expected URL-encoded shop name in: " + link);
        assertTrue(link.contains("tn=ORDER_2026-12-00005"), "Expected orderNumber in QR note: " + link);
    }

    @Test
    void cancelOrderByCustomer_restoresStockOnceEvenWhenCustomerEmailIsNull() throws Exception {
        order.setCustomerEmail(null);
        when(orderRepo.findByIdForUpdate(45L)).thenReturn(Optional.of(order));

        orderService.cancelOrderByCustomer(45L, "", "Customer cancelled UPI payment");

        assertEquals(OrderStatus.CANCELLED, order.getStatus());
        assertEquals(CancelledBy.CUSTOMER, order.getCancelledBy());
        verify(stockManagementService, times(1)).restoreOrderStock(order);
        verify(orderRepo).save(order);
    }

    @Test
    void cancelOrderByCustomer_rejectsRepeatedCancellationWithoutRestoringStock() {
        order.setStatus(OrderStatus.CANCELLED);
        when(orderRepo.findByIdForUpdate(45L)).thenReturn(Optional.of(order));

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> orderService.cancelOrderByCustomer(45L, "", "Retry"));

        assertTrue(ex.getMessage().contains("already cancelled"));
        verify(stockManagementService, never()).restoreOrderStock(any());
    }

    @Test
    void cancelOrderByCustomer_rejectsPaidOrder() {
        order.setStatus(OrderStatus.PAID);
        when(orderRepo.findByIdForUpdate(45L)).thenReturn(Optional.of(order));

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> orderService.cancelOrderByCustomer(45L, "", "Cancel"));

        assertTrue(ex.getMessage().contains("under verification"));
        verify(stockManagementService, never()).restoreOrderStock(any());
    }

    @Test
    void confirmPayment_rejectsCancelledOrder() {
        order.setStatus(OrderStatus.CANCELLED);
        when(orderRepo.findByIdForUpdate(45L)).thenReturn(Optional.of(order));
        MockMultipartFile file = new MockMultipartFile("screenshot", "proof.png", "image/png", new byte[]{1, 2, 3});

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> orderService.confirmPayment(45L, file));

        assertTrue(ex.getMessage().contains("CANCELLED"));
    }

    @Test
    void generateUpiLink_rejectsAlreadyPaidOrder() {
        order.setStatus(OrderStatus.PAID);
        when(orderRepo.findById(45L)).thenReturn(Optional.of(order));

        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> orderService.generateUpiLink(45L));

        assertTrue(ex.getMessage().contains("already submitted"));
    }

    @Test
    void generateUpiLink_rejectsCancelledOrder() {
        order.setStatus(OrderStatus.CANCELLED);
        when(orderRepo.findById(45L)).thenReturn(Optional.of(order));

        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> orderService.generateUpiLink(45L));

        assertTrue(ex.getMessage().contains("CANCELLED"));
    }
}

