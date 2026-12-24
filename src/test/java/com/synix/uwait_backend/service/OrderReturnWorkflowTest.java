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
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OrderReturnWorkflowTest {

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

    @InjectMocks
    private OrderServiceImpl orderService;

    private Shop shop;
    private Order completedOrder;
    private Product product;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(orderService, "returnWindowDays", 7);

        shop = new Shop();
        shop.setShopName("Demo Shop");
        shop.setOwnerEmail("owner@example.com");

        product = new Product();
        product.setName("Headphones");
        product.setStock(5);

        OrderItem item = new OrderItem();
        item.setProduct(product);
        item.setQuantity(2);

        completedOrder = new Order();
        completedOrder.setId(42L);
        completedOrder.setCustomerName("Alice");
        completedOrder.setCustomerEmail("alice@example.com");
        completedOrder.setStatus(OrderStatus.COMPLETED);
        completedOrder.setTotalAmount(new BigDecimal("1800.00"));
        completedOrder.setShop(shop);
        completedOrder.setCompletedAt(LocalDateTime.now().minusDays(2));
        completedOrder.setItems(List.of(item));
    }

    @Test
    void requestReturnRejectsExpiredWindow() {
        completedOrder.setCompletedAt(LocalDateTime.now().minusDays(9));
        when(orderRepo.findById(42L)).thenReturn(Optional.of(completedOrder));

        RuntimeException ex = assertThrows(RuntimeException.class, () ->
                orderService.requestReturnByCustomer(42L, "alice@example.com", "Damaged item"));
        assertTrue(ex.getMessage().contains("7 days"));
    }

    @Test
    void requestReturnSavesPendingRequestWithin7Days() {
        when(orderRepo.findById(42L)).thenReturn(Optional.of(completedOrder));
        when(orderRequestRepo.existsByOrderIdAndTypeAndStatusIn(eq(42L), eq(RequestType.RETURN), anyList()))
                .thenReturn(false);

        orderService.requestReturnByCustomer(42L, "alice@example.com", "Damaged item");

        assertEquals("Damaged item", completedOrder.getReturnReason());
        assertNotNull(completedOrder.getReturnRequestedAt());
        verify(orderRequestRepo).save(any(OrderRequest.class));
        verify(orderRepo).save(completedOrder);
    }

    @Test
    void approveReturnRestoresStockAndResolveMarksPaidReturned() {
        OrderRequest pendingReq = new OrderRequest();
        pendingReq.setStatus(RequestStatus.PENDING);

        when(orderRepo.findById(42L)).thenReturn(Optional.of(completedOrder));
        when(orderRequestRepo.findTopByOrderIdAndTypeOrderByCreatedAtDesc(42L, RequestType.RETURN))
                .thenReturn(Optional.of(pendingReq));
        when(productRepo.findTotalStock(shop)).thenReturn(7L);
        when(stockHistoryRepo.findByShopAndDate(eq(shop), any())).thenReturn(Optional.empty());

        orderService.approveReturnByOwner(42L, "Approved", true, false);

        assertEquals(OrderStatus.RETURNED, completedOrder.getStatus());
        assertEquals(7, product.getStock());
        assertEquals(ReturnRefundStatus.PENDING_REFUND, completedOrder.getReturnRefundStatus());
        assertEquals(new BigDecimal("1800.00"), completedOrder.getReturnRefundAmount());

        orderService.resolveReturnRefundByOwner(42L, "UTR123456", "Refund sent");

        assertEquals(ReturnRefundStatus.RESOLVED, completedOrder.getReturnRefundStatus());
        assertEquals("UTR123456", completedOrder.getReturnRefundRef());
        assertNotNull(completedOrder.getReturnResolvedAt());
    }
}

