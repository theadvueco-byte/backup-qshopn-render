package com.synix.uwait_backend.service;

import com.synix.uwait_backend.model.*;
import com.synix.uwait_backend.repository.*;
import com.synix.uwait_backend.service.emailsend.EmailService;
import com.synix.uwait_backend.util.PaymentImageValidator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.time.ZoneId;
import com.synix.uwait_backend.config.DateTimeProvider;
import com.synix.uwait_backend.dto.ReturnItemSelection;
import org.mockito.ArgumentCaptor;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/** Cancel / Return / Refund sheet: CRR-NEG-001..005, 009..011, 014, REG-001. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class CancelReturnRefundRulesTest {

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
    @Mock private ShopAuthorizationService shopAuthorizationService;
    @Mock private PromoCodeService promoCodeService;
    @InjectMocks private OrderServiceImpl service;

    private Shop shop;
    private Product product;
    private Product product2;
    private Order order;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(service, "returnWindowDays", 7);
        ReflectionTestUtils.setField(service, "stockManagementService",
                new StockManagementService(productRepo, stockHistoryRepo, new DateTimeProvider(ZoneId.of("Asia/Kolkata"))));
        shop = new Shop();
        shop.setId(UUID.randomUUID());
        shop.setShopName("Demo Shop");
        shop.setOwnerEmail("owner@example.com");
        product = new Product();
        product.setId(5L);
        product.setName("Headphones");
        product.setStock(10);
        OrderItem item = new OrderItem();
        item.setProduct(product);
        item.setQuantity(2);
        item.setId(1L);
        item.setUnitPrice(new BigDecimal("100.00"));
        item.setTotalPrice(new BigDecimal("200.00"));
        product2 = new Product();
        product2.setId(6L);
        product2.setName("Case");
        product2.setStock(5);
        OrderItem item2 = new OrderItem();
        item2.setProduct(product2);
        item2.setQuantity(1);
        item2.setId(2L);
        item2.setUnitPrice(new BigDecimal("20.00"));
        item2.setTotalPrice(new BigDecimal("20.00"));
        order = new Order();
        order.setId(42L);
        order.setCustomerName("Alice");
        order.setCustomerEmail("alice@example.com");
        order.setStatus(OrderStatus.NEW);
        order.setTotalAmount(new BigDecimal("240.00"));
        order.setShop(shop);
        order.setItems(List.of(item, item2));
        order.setPaymentMode(PaymentMode.COD);
        when(orderRepo.findById(42L)).thenReturn(Optional.of(order));
        when(orderRepo.findByIdForUpdate(42L)).thenReturn(Optional.of(order));
        when(shopAuthorizationService.requireOwnedShop("owner@example.com")).thenReturn(shop);
        when(productRepo.findById(5L)).thenReturn(Optional.of(product));
        when(productRepo.findById(6L)).thenReturn(Optional.of(product2));
        when(orderRepo.findByIdAndShop(42L, shop)).thenReturn(Optional.of(order));
        when(shopRepo.findByOwner_Email("owner@example.com")).thenReturn(Optional.of(shop));
    }

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    private String cancelMessage(String reason) {
        return assertThrows(RuntimeException.class,
                () -> service.requestCancellationByCustomer(42L, "alice@example.com", reason)).getMessage();
    }

    private OrderRequest pending(String type, String message) {
        OrderRequest r = new OrderRequest();
        r.setOrder(order);
        r.setType(RequestType.valueOf(type));
        r.setStatus(RequestStatus.PENDING);
        r.setMessage(message);
        return r;
    }

    // ----- customer asks to cancel (the owner decides) -----

    @Test
    void aCancelRequestIsSavedAndNothingChangesUntilTheOwnerDecides() {
        service.requestCancellationByCustomer(42L, "alice@example.com", "  Changed my mind  ");
        ArgumentCaptor<OrderRequest> saved = ArgumentCaptor.forClass(OrderRequest.class);
        verify(orderRequestRepo).save(saved.capture());
        assertEquals(RequestType.CANCEL_REQUEST, saved.getValue().getType());
        assertEquals(RequestStatus.PENDING, saved.getValue().getStatus());
        assertEquals("Changed my mind", saved.getValue().getMessage());
        assertEquals(OrderStatus.NEW, order.getStatus());
        assertEquals(10, product.getStock());
    }

    @Test
    void aPaidOrderCanAskToCancelToo() {
        order.setStatus(OrderStatus.PAID);
        order.setPaymentMode(PaymentMode.UPI);
        service.requestCancellationByCustomer(42L, "alice@example.com", "Wrong item");
        verify(orderRequestRepo).save(any(OrderRequest.class));
        assertEquals(OrderStatus.PAID, order.getStatus());
    }

    @Test
    void aSecondPendingRequestIsRefused() {
        when(orderRequestRepo.existsByOrderIdAndTypeAndStatusIn(eq(42L), eq(RequestType.CANCEL_REQUEST), anyList())).thenReturn(true);
        assertEquals("A cancellation request has already been sent for this order", cancelMessage("Again"));
        verify(orderRequestRepo, never()).save(any(OrderRequest.class));
    }

    @Test
    void aBlankOrTooLongReasonIsRefusedAndNothingIsSaved() {
        assertEquals("Please enter a reason for cancelling", cancelMessage(null));
        assertEquals("Please enter a reason for cancelling", cancelMessage("   "));
        assertEquals("Reason must be 300 characters or less", cancelMessage("x".repeat(301)));
        verify(orderRequestRepo, never()).save(any(OrderRequest.class));
    }

    @Test
    void outForDeliveryDeliveredReturnedAndRefundedOrdersCannotAskToCancel() {
        for (OrderStatus s : List.of(OrderStatus.OUT_FOR_DELIVERY, OrderStatus.COMPLETED, OrderStatus.RETURNED, OrderStatus.REFUNDED, OrderStatus.CANCELLED)) {
            order.setStatus(s);
            assertNotNull(cancelMessage("Too late"));
        }
        order.setStatus(OrderStatus.OUT_FOR_DELIVERY);
        assertTrue(cancelMessage("Too late").contains("out for delivery"));
        verify(orderRequestRepo, never()).save(any(OrderRequest.class));
    }

    @Test
    void anotherEmailCannotAskToCancel() {
        RuntimeException e = assertThrows(RuntimeException.class,
                () -> service.requestCancellationByCustomer(42L, "bob@example.com", "x reason"));
        assertEquals("Email does not match order details", e.getMessage());
    }

    // ----- the owner decides on a cancellation request -----

    @Test
    void approvingCancelsTheOrderAndPutsTheStockBackOnce() {
        OrderRequest req = pending("CANCEL_REQUEST", "Changed my mind");
        when(orderRequestRepo.findTopByOrderIdAndTypeOrderByCreatedAtDesc(42L, RequestType.CANCEL_REQUEST)).thenReturn(Optional.of(req));
        service.approveCancellationByOwner(42L, "Ok, cancelled");
        assertEquals(OrderStatus.CANCELLED, order.getStatus());
        assertEquals(CancelledBy.CUSTOMER, order.getCancelledBy());
        assertEquals("Changed my mind", order.getCancelReason());
        assertEquals(12, product.getStock());
        assertEquals(6, product2.getStock());
        assertEquals(RequestStatus.APPROVED, req.getStatus());
        assertEquals("Ok, cancelled", req.getOwnerResponse());
        verify(promoCodeService).reverseShopOrderPromos(eq(shop), eq(42L), any(), any());
        assertNull(order.getReturnRefundStatus()); // cash on delivery: nothing was paid
        // approving again finds no pending request
        req.setStatus(RequestStatus.APPROVED);
        assertEquals("There is no pending cancellation request for this order",
                assertThrows(RuntimeException.class, () -> service.approveCancellationByOwner(42L, null)).getMessage());
        assertEquals(12, product.getStock());
    }

    @Test
    void approvingAPaidUpiOrderLeavesARefundToPay() {
        order.setStatus(OrderStatus.PAID);
        order.setPaymentMode(PaymentMode.UPI);
        OrderRequest req = pending("CANCEL_REQUEST", "Wrong item");
        when(orderRequestRepo.findTopByOrderIdAndTypeOrderByCreatedAtDesc(42L, RequestType.CANCEL_REQUEST)).thenReturn(Optional.of(req));
        service.approveCancellationByOwner(42L, null);
        assertEquals(OrderStatus.CANCELLED, order.getStatus());
        assertEquals(ReturnRefundStatus.PENDING_REFUND, order.getReturnRefundStatus());
        assertEquals(new BigDecimal("240.00"), order.getReturnRefundAmount());
        // the owner then pays part of it back, and later cannot pay more than is due
        assertThrows(IllegalArgumentException.class, () -> service.resolveReturnRefundByOwner(42L, "R1", null, new BigDecimal("240.01")));
        service.resolveReturnRefundByOwner(42L, "UTR9", null, new BigDecimal("200"));
        assertEquals(ReturnRefundStatus.RESOLVED, order.getReturnRefundStatus());
        assertEquals(new BigDecimal("200.00"), order.getReturnRefundAmount());
    }

    @Test
    void anOrderThatLeftTheShopCannotBeCancelledByApproval() {
        order.setStatus(OrderStatus.OUT_FOR_DELIVERY);
        OrderRequest req = pending("CANCEL_REQUEST", "Late");
        when(orderRequestRepo.findTopByOrderIdAndTypeOrderByCreatedAtDesc(42L, RequestType.CANCEL_REQUEST)).thenReturn(Optional.of(req));
        assertTrue(assertThrows(RuntimeException.class, () -> service.approveCancellationByOwner(42L, null)).getMessage().contains("can no longer be cancelled"));
        assertEquals(OrderStatus.OUT_FOR_DELIVERY, order.getStatus());
        assertEquals(10, product.getStock());
        assertEquals(RequestStatus.PENDING, req.getStatus());
    }

    @Test
    void rejectingKeepsTheOrderAndTellsTheCustomer() {
        OrderRequest req = pending("CANCEL_REQUEST", "Changed my mind");
        when(orderRequestRepo.findTopByOrderIdAndTypeOrderByCreatedAtDesc(42L, RequestType.CANCEL_REQUEST)).thenReturn(Optional.of(req));
        service.rejectCancellationByOwner(42L, "Already packed");
        assertEquals(RequestStatus.REJECTED, req.getStatus());
        assertEquals("Already packed", req.getOwnerResponse());
        assertEquals(OrderStatus.NEW, order.getStatus());
        assertEquals(10, product.getStock());
        verify(emailNotificationService).sendMail(eq("alice@example.com"), any(), any());
    }

    // ----- owner cancel -----

    @Test
    void anOwnerCannotCancelAReturnedOrReFundedOrderAgainAndStockIsNotAddedTwice() {
        SecurityContextHolder.getContext().setAuthentication(new TestingAuthenticationToken("owner@example.com", "x"));
        for (OrderStatus s : List.of(OrderStatus.RETURNED, OrderStatus.REFUNDED, OrderStatus.COMPLETED, OrderStatus.CANCELLED)) {
            order.setStatus(s);
            assertThrows(RuntimeException.class, () -> service.cancelOrderByOwner(42L, "Oops"));
        }
        assertEquals(10, product.getStock());
    }

    @Test
    void anOwnerCancelWithoutAReasonStillWorksAndSaysNoReasonGiven() throws Exception {
        SecurityContextHolder.getContext().setAuthentication(new TestingAuthenticationToken("owner@example.com", "x"));
        service.cancelOrderByOwner(42L, null);
        assertEquals(OrderStatus.CANCELLED, order.getStatus());
        assertEquals("No reason given", order.getCancelReason());
        assertEquals(12, product.getStock());
    }

    // ----- return -----

    @Test
    void aReturnBeforeDeliveryIsRefused() {
        RuntimeException e = assertThrows(RuntimeException.class,
                () -> service.requestReturnByCustomer(42L, "alice@example.com", "Damaged"));
        assertEquals("Returns can only be requested for delivered orders", e.getMessage());
    }

    @Test
    void aReturnOnTheLastDayIsAcceptedAndAfterThePeriodRefused() {
        order.setStatus(OrderStatus.COMPLETED);
        order.setCompletedAt(LocalDateTime.now().minusDays(7).plusHours(1));
        service.requestReturnByCustomer(42L, "alice@example.com", "Damaged");
        verify(orderRequestRepo).save(any(OrderRequest.class));

        order.setCompletedAt(LocalDateTime.now().minusDays(8));
        assertTrue(assertThrows(RuntimeException.class,
                () -> service.requestReturnByCustomer(42L, "alice@example.com", "Damaged")).getMessage().contains("expired"));
    }

    @Test
    void theSameOrderCannotBeReturnedTwiceAndTheReasonRulesApply() {
        order.setStatus(OrderStatus.COMPLETED);
        order.setCompletedAt(LocalDateTime.now().minusDays(1));
        when(orderRequestRepo.existsByOrderIdAndTypeAndStatusIn(eq(42L), eq(RequestType.RETURN), anyList())).thenReturn(true);
        assertEquals("A return request has already been submitted for this order",
                assertThrows(RuntimeException.class, () -> service.requestReturnByCustomer(42L, "alice@example.com", "Damaged")).getMessage());

        when(orderRequestRepo.existsByOrderIdAndTypeAndStatusIn(eq(42L), eq(RequestType.RETURN), anyList())).thenReturn(false);
        assertEquals("Return reason is required",
                assertThrows(RuntimeException.class, () -> service.requestReturnByCustomer(42L, "alice@example.com", " ")).getMessage());
        assertEquals("Reason must be 500 characters or less",
                assertThrows(RuntimeException.class, () -> service.requestReturnByCustomer(42L, "alice@example.com", "x".repeat(501))).getMessage());
    }

    // ----- refund -----

    @Test
    void aRefundCannotBeCompletedTwiceOrOnAnActiveOrder() {
        order.setStatus(OrderStatus.COMPLETED);
        assertEquals("Order must be in RETURNED status before resolving refund",
                assertThrows(RuntimeException.class, () -> service.resolveReturnRefundByOwner(42L, "R1", null)).getMessage());

        order.setStatus(OrderStatus.RETURNED);
        service.resolveReturnRefundByOwner(42L, "UTR1", "sent");
        assertEquals(ReturnRefundStatus.RESOLVED, order.getReturnRefundStatus());
        assertEquals("Refund has already been resolved for this order",
                assertThrows(RuntimeException.class, () -> service.resolveReturnRefundByOwner(42L, "UTR2", "again")).getMessage());
        assertEquals("UTR1", order.getReturnRefundRef());
        assertEquals(new BigDecimal("240.00"), order.getReturnRefundAmount());
    }

    // ----- part returns -----

    private OrderRequest returnRequest(String items) {
        OrderRequest r = pending("RETURN", "Damaged");
        r.setReturnItems(items);
        return r;
    }

    private void completed() {
        order.setStatus(OrderStatus.COMPLETED);
        order.setCompletedAt(LocalDateTime.now().minusDays(1));
        order.setPaymentMode(PaymentMode.UPI);
    }

    @Test
    void aReturnOfOneItemIsSavedWithTheChosenItemAndQuantity() {
        completed();
        service.requestReturnByCustomer(42L, "alice@example.com", "Damaged", List.of(new ReturnItemSelection(1L, 1)));
        ArgumentCaptor<OrderRequest> saved = ArgumentCaptor.forClass(OrderRequest.class);
        verify(orderRequestRepo).save(saved.capture());
        assertEquals("1:1", saved.getValue().getReturnItems());
    }

    @Test
    void choosingEverythingIsTheSameAsAWholeOrderReturn() {
        completed();
        service.requestReturnByCustomer(42L, "alice@example.com", "Damaged",
                List.of(new ReturnItemSelection(1L, 2), new ReturnItemSelection(2L, 1)));
        ArgumentCaptor<OrderRequest> saved = ArgumentCaptor.forClass(OrderRequest.class);
        verify(orderRequestRepo).save(saved.capture());
        assertNull(saved.getValue().getReturnItems());
    }

    @Test
    void wrongItemChoicesAreRefused() {
        completed();
        for (List<ReturnItemSelection> bad : List.of(
                List.of(new ReturnItemSelection(99L, 1)),
                List.of(new ReturnItemSelection(1L, 0)),
                List.of(new ReturnItemSelection(1L, 3)),
                List.of(new ReturnItemSelection(1L, null)),
                List.of(new ReturnItemSelection(null, 1)),
                List.of(new ReturnItemSelection(1L, 1), new ReturnItemSelection(1L, 1)))) {
            assertThrows(IllegalArgumentException.class,
                    () -> service.requestReturnByCustomer(42L, "alice@example.com", "Damaged", bad));
        }
        verify(orderRequestRepo, never()).save(any(OrderRequest.class));
    }

    @Test
    void approvingAPartReturnPutsBackOnlyThoseItemsAndRefundsOnlyTheirPrice() {
        completed();
        OrderRequest req = returnRequest("1:1");
        when(orderRequestRepo.findTopByOrderIdAndTypeOrderByCreatedAtDesc(42L, RequestType.RETURN)).thenReturn(Optional.of(req));
        when(productRepo.findTotalStock(shop)).thenReturn(1L);
        when(stockHistoryRepo.findByShopAndDate(eq(shop), any())).thenReturn(Optional.empty());
        service.approveReturnByOwner(42L, "ok", true, false);
        assertEquals(OrderStatus.RETURNED, order.getStatus());
        assertEquals(11, product.getStock());   // one of two came back
        assertEquals(5, product2.getStock());   // the other product stays as it was
        assertEquals(new BigDecimal("100.00"), order.getReturnRefundAmount());
        assertEquals(ReturnRefundStatus.PENDING_REFUND, order.getReturnRefundStatus());
        // only some items came back: nothing is given back to the customer
        verify(promoCodeService, never()).reverseShopOrderPromos(any(), any(), any(), any());
    }

    @Test
    void approvingAWholeReturnRefundsTheOrderTotal() {
        completed();
        OrderRequest req = returnRequest(null);
        when(orderRequestRepo.findTopByOrderIdAndTypeOrderByCreatedAtDesc(42L, RequestType.RETURN)).thenReturn(Optional.of(req));
        when(productRepo.findTotalStock(shop)).thenReturn(1L);
        when(stockHistoryRepo.findByShopAndDate(eq(shop), any())).thenReturn(Optional.empty());
        service.approveReturnByOwner(42L, "ok", true, false);
        assertEquals(12, product.getStock());
        assertEquals(6, product2.getStock());
        assertEquals(new BigDecimal("240.00"), order.getReturnRefundAmount());
        // the whole order came back: the coupon and the gift card are given back, once
        verify(promoCodeService, times(1)).reverseShopOrderPromos(eq(shop), eq(42L), any(), any());
    }

    // ----- the refund amount -----

    @Test
    void thePartRefundIsRecordedAndNothingAboveWhatIsDueIsAccepted() {
        order.setStatus(OrderStatus.RETURNED);
        order.setReturnRefundStatus(ReturnRefundStatus.PENDING_REFUND);
        order.setReturnRefundAmount(new BigDecimal("100.00"));
        for (String bad : new String[]{"0", "-5", "100.01", "250"}) {
            assertThrows(IllegalArgumentException.class,
                    () -> service.resolveReturnRefundByOwner(42L, "R1", null, new BigDecimal(bad)), bad);
        }
        assertThrows(IllegalArgumentException.class,
                () -> service.resolveReturnRefundByOwner(42L, "R1", null, new BigDecimal("10.123")));
        assertEquals(ReturnRefundStatus.PENDING_REFUND, order.getReturnRefundStatus());
        assertEquals(new BigDecimal("100.00"), order.getReturnRefundAmount());

        service.resolveReturnRefundByOwner(42L, "UTR5", "sent", new BigDecimal("60.5"));
        assertEquals(ReturnRefundStatus.RESOLVED, order.getReturnRefundStatus());
        assertEquals(new BigDecimal("60.50"), order.getReturnRefundAmount());
        assertEquals("UTR5", order.getReturnRefundRef());
        // the customer is told the amount that was really paid back, not the order total
        verify(emailNotificationService).sendMail(eq("alice@example.com"), anyString(),
                org.mockito.ArgumentMatchers.argThat(body -> body.contains("refund of ₹60.50") && body.contains("part of the order total ₹240.00")));
    }
}
