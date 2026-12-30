package com.synix.uwait_backend.service;

import com.synix.uwait_backend.dto.SupportTicketRequest;
import com.synix.uwait_backend.model.Order;
import com.synix.uwait_backend.model.OrderStatus;
import com.synix.uwait_backend.model.Shop;
import com.synix.uwait_backend.model.supports.SupportTicket;
import com.synix.uwait_backend.model.supports.TicketTarget;
import com.synix.uwait_backend.model.supports.TicketType;
import com.synix.uwait_backend.repository.*;
import com.synix.uwait_backend.service.emailsend.EmailService;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Customer Support sheet: TKT-NEG-001..008, 011..013, 016 and TKT-POS-012. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class SupportTicketRulesTest {

    @Mock private SupportTicketRepository ticketRepo;
    @Mock private OrderRepository orderRepo;
    @Mock private ShopRepository shopRepo;
    @Mock private EmailService emailService;
    @Mock private ProductRepository productRepo;
    @Mock private StockHistoryRepository stockHistoryRepo;
    @Mock private AdminNotificationService adminNotificationService;
    @Mock private AdminRepository adminRepo;
    @Mock private EmailNotificationService emailNotificationService;
    @Mock private com.synix.uwait_backend.config.DateTimeProvider dateTimeProvider;
    @InjectMocks private SupportTicketServiceImpl service;

    private static final Validator VALIDATOR = Validation.buildDefaultValidatorFactory().getValidator();
    private Order order;

    private static SupportTicketRequest request(TicketType type, Long orderId) {
        SupportTicketRequest r = new SupportTicketRequest();
        r.setName("Asha K");
        r.setEmail("asha@example.com");
        r.setType(type);
        r.setTarget(TicketTarget.OWNER);
        r.setOrderId(orderId);
        r.setMessage("My order arrived damaged, please help me.");
        return r;
    }

    @BeforeEach
    void setUp() {
        Shop shop = new Shop();
        shop.setShopName("Demo Shop");
        shop.setOwnerEmail("owner@example.com");
        order = new Order();
        order.setId(42L);
        order.setCustomerEmail("asha@example.com");
        order.setStatus(OrderStatus.PAID);
        order.setShop(shop);
        when(orderRepo.findById(42L)).thenReturn(Optional.of(order));
        when(adminRepo.findAll()).thenReturn(List.of());
    }

    // ----- the form rules -----

    @Test
    void aGoodRequestPasses() {
        assertTrue(VALIDATOR.validate(request(TicketType.COMPLAINT, null)).isEmpty());
    }

    @Test
    void blankNameEmailAndMessageAreRefused() {
        SupportTicketRequest r = request(TicketType.QUERY, null);
        r.setName("     ");
        r.setEmail("");
        r.setMessage("   ");
        var fields = VALIDATOR.validate(r).stream().map(v -> v.getPropertyPath().toString()).toList();
        assertTrue(fields.containsAll(List.of("name", "email", "message")));
    }

    @Test
    void badEmailsAreRefused() {
        for (String bad : new String[]{"user@", "user.com", "user@@gmail.com", "us er@gmail.com"}) {
            SupportTicketRequest r = request(TicketType.QUERY, null);
            r.setEmail(bad);
            assertFalse(VALIDATOR.validate(r).isEmpty(), bad);
        }
    }

    @Test
    void theDescriptionHasAClearShortAndLongLimit() {
        SupportTicketRequest r = request(TicketType.QUERY, null);
        r.setMessage("short");
        assertFalse(VALIDATOR.validate(r).isEmpty());
        r.setMessage("x".repeat(2000));
        assertTrue(VALIDATOR.validate(r).isEmpty());
        r.setMessage("x".repeat(10_000));
        assertFalse(VALIDATOR.validate(r).isEmpty());
    }

    // ----- the order -----

    @Test
    void aRefundRequestNeedsAnOrder() {
        RuntimeException e = assertThrows(RuntimeException.class, () -> service.raiseTicket(request(TicketType.REFUND, null)));
        assertEquals("Order ID is required for a refund request", e.getMessage());
        verify(ticketRepo, never()).save(any());
    }

    @Test
    void aGeneralQueryDoesNotNeedAnOrder() throws Exception {
        service.raiseTicket(request(TicketType.QUERY, null));
        verify(ticketRepo).save(any(SupportTicket.class));
    }

    @Test
    void anUnknownOrderAndSomebodyElsesOrderGetTheSameAnswerAndNoTicket() {
        when(orderRepo.findById(99L)).thenReturn(Optional.empty());
        SupportTicketRequest other = request(TicketType.COMPLAINT, 42L);
        other.setEmail("bob@example.com");
        String unknown = assertThrows(RuntimeException.class, () -> service.raiseTicket(request(TicketType.COMPLAINT, 99L))).getMessage();
        String someoneElse = assertThrows(RuntimeException.class, () -> service.raiseTicket(other)).getMessage();
        assertEquals("Order not found or email does not match.", unknown);
        assertEquals(unknown, someoneElse);
        verify(ticketRepo, never()).save(any());
    }

    @Test
    void aRefundForAnUnpaidCancelledOrRefundedOrderIsRefused() {
        for (OrderStatus status : new OrderStatus[]{OrderStatus.NEW, OrderStatus.CANCELLED, OrderStatus.REFUNDED}) {
            order.setStatus(status);
            assertThrows(RuntimeException.class, () -> service.raiseTicket(request(TicketType.REFUND, 42L)), status.name());
        }
        verify(ticketRepo, never()).save(any());
    }

    @Test
    void theOrderNumberTheCustomerSeesFindsTheOrder() throws Exception {
        order.setOrderNumber("2026-12-00003");
        when(orderRepo.findByOrderNumber("2026-12-00003")).thenReturn(Optional.of(order));
        SupportTicketRequest r = request(TicketType.REFUND, null);
        r.setOrderNumber("2026-12-00003");
        service.raiseTicket(r);
        org.mockito.ArgumentCaptor<SupportTicket> saved = org.mockito.ArgumentCaptor.forClass(SupportTicket.class);
        verify(ticketRepo).save(saved.capture());
        assertEquals(42L, saved.getValue().getComplainOrder());
    }

    @Test
    void anUnknownOrderNumberGetsTheSameAnswerAsAnUnknownId() {
        when(orderRepo.findByOrderNumber("2026-12-09999")).thenReturn(Optional.empty());
        SupportTicketRequest r = request(TicketType.COMPLAINT, null);
        r.setOrderNumber("2026-12-09999");
        assertEquals("Order not found or email does not match.",
                assertThrows(RuntimeException.class, () -> service.raiseTicket(r)).getMessage());
        verify(ticketRepo, never()).save(any());
    }

    @Test
    void anOrderNumberInTheWrongShapeIsRefusedByTheForm() {
        SupportTicketRequest r = request(TicketType.QUERY, null);
        r.setOrderNumber("ORD-1");
        assertFalse(VALIDATOR.validate(r).isEmpty());
        r.setOrderNumber("2026-12-00003");
        assertTrue(VALIDATOR.validate(r).isEmpty());
    }

    @Test
    void aRefundForAPaidOrderIsAccepted() throws Exception {
        service.raiseTicket(request(TicketType.REFUND, 42L));
        verify(ticketRepo).save(any(SupportTicket.class));
    }

    // ----- tracking -----

    @Test
    void trackingFindsTheTicketWithCapitalsAndSpacesInTheEmail() {
        SupportTicket t = new SupportTicket();
        when(ticketRepo.findByIdAndSenderEmailIgnoreCase(7L, "Asha@Example.com")).thenReturn(Optional.of(t));
        assertSame(t, service.getTicketForCustomer(7L, "  Asha@Example.com "));
    }

    @Test
    void trackingWithAnotherEmailOrAnUnknownIdSaysTicketNotFound() {
        when(ticketRepo.findByIdAndSenderEmailIgnoreCase(any(), any())).thenReturn(Optional.empty());
        assertEquals("Ticket not found", assertThrows(RuntimeException.class, () -> service.getTicketForCustomer(7L, "bob@example.com")).getMessage());
        assertEquals("Ticket not found", assertThrows(RuntimeException.class, () -> service.getTicketForCustomer(99999L, "asha@example.com")).getMessage());
    }

    // ----- an owner can only see and decide tickets of his own shop (CRR-REG-009) -----

    @Test
    void anOwnerCannotOpenOrDecideAnotherShopsTicketOrList() {
        com.synix.uwait_backend.model.Shop mine = new com.synix.uwait_backend.model.Shop();
        mine.setId(java.util.UUID.randomUUID());
        mine.setPublicCode("MINE01");
        com.synix.uwait_backend.model.Shop other = new com.synix.uwait_backend.model.Shop();
        other.setId(java.util.UUID.randomUUID());
        other.setPublicCode("OTHER2");
        when(shopRepo.findByOwner_Email("me@example.com")).thenReturn(Optional.of(mine));
        com.synix.uwait_backend.model.supports.SupportTicket own = new com.synix.uwait_backend.model.supports.SupportTicket();
        own.setShop(mine);
        com.synix.uwait_backend.model.supports.SupportTicket foreign = new com.synix.uwait_backend.model.supports.SupportTicket();
        foreign.setShop(other);
        when(ticketRepo.findById(1L)).thenReturn(Optional.of(own));
        when(ticketRepo.findById(2L)).thenReturn(Optional.of(foreign));
        when(ticketRepo.findById(3L)).thenReturn(Optional.empty());

        assertDoesNotThrow(() -> service.assertOwnerOfTicket(1L, "me@example.com"));
        assertEquals("Ticket not found", assertThrows(RuntimeException.class, () -> service.assertOwnerOfTicket(2L, "me@example.com")).getMessage());
        assertEquals("Ticket not found", assertThrows(RuntimeException.class, () -> service.assertOwnerOfTicket(3L, "me@example.com")).getMessage());
        assertEquals("Ticket not found", assertThrows(RuntimeException.class, () -> service.assertOwnerOfTicket(1L, "someone@example.com")).getMessage());

        assertDoesNotThrow(() -> service.assertOwnerOfShop("mine01", "me@example.com"));
        assertEquals("Shop not found", assertThrows(RuntimeException.class, () -> service.assertOwnerOfShop("OTHER2", "me@example.com")).getMessage());
        assertEquals("Shop not found", assertThrows(RuntimeException.class, () -> service.assertOwnerOfShop(null, "me@example.com")).getMessage());
    }
}
