package com.synix.uwait_backend.service;

import com.synix.uwait_backend.controller.PublicOrderController;
import com.synix.uwait_backend.dto.CancelOrderRequest;
import com.synix.uwait_backend.exception.TooManyRequestsException;
import com.synix.uwait_backend.model.Order;
import com.synix.uwait_backend.model.OrderStatus;
import com.synix.uwait_backend.model.Shop;
import com.synix.uwait_backend.repository.*;
import com.synix.uwait_backend.service.emailsend.EmailService;
import com.synix.uwait_backend.util.PaymentImageValidator;
import com.synix.uwait_backend.util.RateLimiter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/** Order Track sheet: TRK-NEG-003..005, 013..019 and TRK-REG-003/004. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class OrderTrackingSecurityTest {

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
    @Spy private OrderTrackAccess access = new OrderTrackAccess();

    @InjectMocks private OrderServiceImpl service;

    private Order order;

    @BeforeEach
    void setUp() {
        RateLimiter.reset();
        ReflectionTestUtils.setField(service, "returnWindowDays", 7);
        Shop shop = new Shop();
        shop.setShopName("Demo Shop");
        shop.setPublicCode("ABC123");
        order = new Order();
        order.setId(42L);
        order.setCustomerName("Alice");
        order.setCustomerEmail("alice@example.com");
        order.setStatus(OrderStatus.NEW);
        order.setTotalAmount(new BigDecimal("240.00"));
        order.setShop(shop);
        when(orderRepo.findById(42L)).thenReturn(Optional.of(order));
    }

    private String sentOtp() {
        var captor = org.mockito.ArgumentCaptor.forClass(String.class);
        verify(emailNotificationService, atLeastOnce()).sendMail(anyString(), anyString(), captor.capture());
        String body = captor.getValue();
        return body.replaceAll("(?s).*is: (\\d{6}).*", "$1");
    }

    private String message(Runnable r) {
        return assertThrows(RuntimeException.class, r::run).getMessage();
    }

    // ----- asking for a code (NEG-003, 004, 005) -----

    @Test
    void aMissingOrderAWrongEmailAndAnotherShopGetTheSameAnswerAndNoEmail() {
        when(orderRepo.findById(99L)).thenReturn(Optional.empty());
        String notFound = message(() -> service.sendOrderTrackOtp(99L, "alice@example.com", "ABC123"));
        String wrongEmail = message(() -> service.sendOrderTrackOtp(42L, "bob@example.com", "ABC123"));
        String otherShop = message(() -> service.sendOrderTrackOtp(42L, "alice@example.com", "ZZZ999"));
        assertEquals("Order not found or email does not match.", notFound);
        assertEquals(notFound, wrongEmail);
        assertEquals(notFound, otherShop);
        verify(emailNotificationService, never()).sendMail(anyString(), anyString(), anyString());
    }

    @Test
    void aMatchingOrderGetsASixDigitCodeByEmail() {
        service.sendOrderTrackOtp(42L, " Alice@Example.com ", "abc123");
        assertTrue(sentOtp().matches("\\d{6}"));
    }

    @Test
    void asksForAnotherCodeTooSoonAreRefused() {
        service.sendOrderTrackOtp(42L, "alice@example.com", "ABC123");
        assertEquals("Please wait a few seconds before asking for a new OTP",
                message(() -> service.sendOrderTrackOtp(42L, "alice@example.com", "ABC123")));
        verify(emailNotificationService, times(1)).sendMail(anyString(), anyString(), anyString());
    }

    // ----- checking the code (NEG-013..019) -----

    @Test
    void theRightCodeShowsTheOrderAndGivesATokenThatWorksOnlyForThisOrderAndEmail() {
        service.sendOrderTrackOtp(42L, "alice@example.com", "ABC123");
        Map<String, Object> result = service.verifyOrderTrackOtp(42L, "alice@example.com", sentOtp());
        String token = (String) result.get("trackToken");
        assertNotNull(token);
        assertEquals(42L, result.get("orderId"));
        assertTrue(access.isValid(42L, "ALICE@example.com", token));
        assertFalse(access.isValid(43L, "alice@example.com", token), "another order");
        assertFalse(access.isValid(42L, "bob@example.com", token), "another email");
    }

    @Test
    void aWrongCodeShowsNothingAndCountsAttempts() {
        service.sendOrderTrackOtp(42L, "alice@example.com", "ABC123");
        assertEquals("Invalid OTP. 4 attempts left", message(() -> service.verifyOrderTrackOtp(42L, "alice@example.com", "000000")));
        verify(orderRepo, never()).save(any());
    }

    @Test
    void fiveWrongCodesLockTheOrderEvenForTheRightCode() {
        service.sendOrderTrackOtp(42L, "alice@example.com", "ABC123");
        String right = sentOtp();
        String wrong = right.equals("000000") ? "111111" : "000000";
        for (int i = 0; i < 4; i++) {
            message(() -> service.verifyOrderTrackOtp(42L, "alice@example.com", wrong));
        }
        assertTrue(message(() -> service.verifyOrderTrackOtp(42L, "alice@example.com", wrong)).startsWith("Too many wrong attempts"));
        assertTrue(message(() -> service.verifyOrderTrackOtp(42L, "alice@example.com", right)).startsWith("Too many wrong attempts"));
        assertTrue(message(() -> service.sendOrderTrackOtp(42L, "alice@example.com", "ABC123")).startsWith("Too many wrong attempts"));
    }

    @Test
    void aCodeWorksOnlyOnce() {
        service.sendOrderTrackOtp(42L, "alice@example.com", "ABC123");
        String code = sentOtp();
        service.verifyOrderTrackOtp(42L, "alice@example.com", code);
        assertTrue(message(() -> service.verifyOrderTrackOtp(42L, "alice@example.com", code)).startsWith("OTP not requested or expired"));
    }

    @Test
    void aCodeForAnotherOrderDoesNotWork() {
        Order other = new Order();
        other.setId(43L);
        other.setCustomerEmail("alice@example.com");
        other.setShop(order.getShop());
        other.setStatus(OrderStatus.NEW);
        when(orderRepo.findById(43L)).thenReturn(Optional.of(other));
        service.sendOrderTrackOtp(42L, "alice@example.com", "ABC123");
        String code = sentOtp();
        assertTrue(message(() -> service.verifyOrderTrackOtp(43L, "alice@example.com", code)).startsWith("OTP not requested or expired"));
    }

    // ----- the status is closed without the code check (TRK-REG-003, TRK-REG-004) -----

    private PublicOrderController controller(OrderService orderService) {
        OrderRepository inShop = mock(OrderRepository.class);
        when(inShop.findById(any())).thenReturn(Optional.of(order));
        return new PublicOrderController(orderService, mock(ShopRepository.class), mock(CategoryRepository.class), inShop, access);
    }

    @Test
    void anOrderNumberAndEmailAloneShowNothing() {
        OrderService orderService = mock(OrderService.class);
        when(orderService.resolveOrderId("42")).thenReturn(42L);
        PublicOrderController c = controller(orderService);
        RuntimeException e = assertThrows(RuntimeException.class, () -> c.getOrderStatus("ABC123", "42", "alice@example.com", null, new MockHttpServletRequest()));
        assertTrue(e.getMessage().startsWith("Please verify with the OTP"));
        verify(orderService, never()).getPublicOrderStatus(any(), any());
    }

    @Test
    void withTheTokenTheStatusIsShownAndAnotherOrdersTokenIsRefused() {
        OrderService orderService = mock(OrderService.class);
        when(orderService.resolveOrderId("42")).thenReturn(42L);
        when(orderService.resolveOrderId("43")).thenReturn(43L);
        when(orderService.getPublicOrderStatus(42L, "alice@example.com")).thenReturn(Map.of("orderId", 42L));
        PublicOrderController c = controller(orderService);
        String token = access.grant(42L, "alice@example.com");
        assertEquals(200, c.getOrderStatus("ABC123", "42", "alice@example.com", token, new MockHttpServletRequest()).getStatusCode().value());
        assertThrows(RuntimeException.class, () -> c.getOrderStatus("ABC123", "43", "alice@example.com", token, new MockHttpServletRequest()));
        assertThrows(RuntimeException.class, () -> c.getOrderStatus("ABC123", "42", "bob@example.com", token, new MockHttpServletRequest()));
    }

    @Test
    void cancellingAndReturningNeedTheTokenToo() throws Exception {
        OrderService orderService = mock(OrderService.class);
        PublicOrderController c = controller(orderService);
        CancelOrderRequest req = new CancelOrderRequest();
        req.setEmail("alice@example.com");
        req.setReason("Changed my mind");
        assertThrows(RuntimeException.class, () -> c.requestCancellation("ABC123", 42L, req, null, new MockHttpServletRequest()));
        assertThrows(RuntimeException.class, () -> c.requestReturn("ABC123", 42L, req, "not-a-token", new MockHttpServletRequest()));
        verify(orderService, never()).requestCancellationByCustomer(any(), any(), any());
        String token = access.grant(42L, "alice@example.com");
        c.requestCancellation("ABC123", 42L, req, token, new MockHttpServletRequest());
        verify(orderService).requestCancellationByCustomer(42L, "alice@example.com", "Changed my mind");
    }

    @Test
    void guessingOrderNumbersIsLimitedToTwentyAMinute() {
        OrderService orderService = mock(OrderService.class);
        when(orderService.resolveOrderId(anyString())).thenReturn(42L);
        PublicOrderController c = controller(orderService);
        MockHttpServletRequest http = new MockHttpServletRequest();
        http.setRemoteAddr("7.7.7.7");
        for (int i = 0; i < 20; i++) {
            assertThrows(RuntimeException.class, () -> c.getOrderStatus("ABC123", "42", "x@y.com", null, http));
        }
        assertThrows(TooManyRequestsException.class, () -> c.getOrderStatus("ABC123", "42", "x@y.com", null, http));
    }

    @Test
    void anUnknownOrderNumberLooksTheSameAsAWrongEmail() {
        OrderService orderService = mock(OrderService.class);
        when(orderService.resolveOrderId("2026-12-99999")).thenThrow(new RuntimeException("Order not found"));
        PublicOrderController c = controller(orderService);
        RuntimeException e = assertThrows(RuntimeException.class, () ->
                c.requestOrderTrackOtp("ABC123", Map.of("orderId", "2026-12-99999", "email", "alice@example.com"), new MockHttpServletRequest()));
        assertEquals("Order not found or email does not match.", e.getMessage());
    }
}
