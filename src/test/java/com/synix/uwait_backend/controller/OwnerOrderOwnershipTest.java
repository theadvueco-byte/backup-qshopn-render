package com.synix.uwait_backend.controller;

import com.synix.uwait_backend.model.Order;
import com.synix.uwait_backend.model.OrderStatus;
import com.synix.uwait_backend.model.Shop;
import com.synix.uwait_backend.repository.*;
import com.synix.uwait_backend.service.AdminNotificationService;
import com.synix.uwait_backend.service.BillingService;
import com.synix.uwait_backend.service.OrderService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/** Cancel / Return / Refund sheet CRR-REG-009 and Settings SET-REG-011: an owner can only act on his own shop's orders. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class OwnerOrderOwnershipTest {

    @Mock private OrderService orderService;
    @Mock private OrderRepository orderRepo;
    @Mock private ShopRepository shopRepo;
    @Mock private ProductRepository productRepo;
    @Mock private StockHistoryRepository stockHistoryRepo;
    @Mock private BillingService billingService;
    @Mock private AdminNotificationService adminNotificationService;
    @Mock private AdminRepository adminRepo;
    @InjectMocks private OwnerOrderController controller;

    private final Authentication shop1Owner = new TestingAuthenticationToken("owner1@example.com", "x", "ROLE_CLIENT");
    private final Authentication shop2Owner = new TestingAuthenticationToken("owner2@example.com", "x", "ROLE_CLIENT");

    @BeforeEach
    void setUp() {
        Shop shop1 = new Shop();
        shop1.setId(UUID.randomUUID());
        Shop shop2 = new Shop();
        shop2.setId(UUID.randomUUID());
        when(shopRepo.findByOwner_Email("owner1@example.com")).thenReturn(Optional.of(shop1));
        when(shopRepo.findByOwner_Email("owner2@example.com")).thenReturn(Optional.of(shop2));

        Order of1 = new Order();
        of1.setId(10L);
        of1.setShop(shop1);
        of1.setStatus(OrderStatus.NEW);
        when(orderRepo.findById(10L)).thenReturn(Optional.of(of1));
        when(orderRepo.findById(99L)).thenReturn(Optional.empty());
    }

    private void assertRefused(Runnable action) {
        ResponseStatusException e = assertThrows(ResponseStatusException.class, action::run);
        assertEquals(403, e.getStatusCode().value());
        verifyNoInteractions(orderService);
    }

    @Test
    void anotherShopsOwnerCannotCancelDispatchVerifyOrReturnTheOrder() {
        assertRefused(() -> {
            try { controller.cancelOrder(10L, Map.of("reason", "x"), shop2Owner); } catch (java.io.IOException e) { throw new RuntimeException(e); }
        });
        assertRefused(() -> {
            try { controller.markOutForDelivery(10L, shop2Owner); } catch (java.io.IOException e) { throw new RuntimeException(e); }
        });
        assertRefused(() -> {
            try { controller.verifyPayment(10L, shop2Owner); } catch (java.io.IOException e) { throw new RuntimeException(e); }
        });
        assertRefused(() -> controller.rejectPayment(10L, Map.of("reason", "x"), shop2Owner));
        assertRefused(() -> controller.approveReturn(10L, Map.of(), shop2Owner));
        assertRefused(() -> controller.rejectReturn(10L, Map.of("responseMessage", "no"), shop2Owner));
        assertRefused(() -> controller.resolveReturnRefund(10L, Map.of("refundRef", "R1"), shop2Owner));
        assertRefused(() -> controller.approveCancellation(10L, Map.of("responseMessage", "ok"), shop2Owner));
        assertRefused(() -> controller.rejectCancellation(10L, Map.of("responseMessage", "no"), shop2Owner));
    }

    @Test
    void anotherShopsOwnerCannotCompleteTheOrder() {
        ResponseStatusException e = assertThrows(ResponseStatusException.class, () -> controller.complete(10L, shop2Owner));
        assertEquals(403, e.getStatusCode().value());
        verify(orderRepo, never()).save(any());
    }

    @Test
    void anUnknownOrderIsNotFound() {
        ResponseStatusException e = assertThrows(ResponseStatusException.class, () -> {
            try { controller.cancelOrder(99L, Map.of(), shop1Owner); } catch (java.io.IOException io) { throw new RuntimeException(io); }
        });
        assertEquals(404, e.getStatusCode().value());
    }

    @Test
    void theOwnerOfTheShopCanActOnHisOwnOrder() throws Exception {
        controller.cancelOrder(10L, Map.of("reason", "Out of stock"), shop1Owner);
        verify(orderService).cancelOrderByOwner(10L, "Out of stock");
        controller.approveReturn(10L, Map.of("markResolved", "false"), shop1Owner);
        verify(orderService).approveReturnByOwner(eq10(), any(), anyBoolean(), anyBoolean());
    }

    private static Long eq10() {
        return org.mockito.ArgumentMatchers.eq(10L);
    }

    @Test
    void someoneNotSignedInIsRefused() {
        assertThrows(ResponseStatusException.class, () -> {
            try { controller.cancelOrder(10L, Map.of(), null); } catch (java.io.IOException io) { throw new RuntimeException(io); }
        });
        verifyNoInteractions(orderService);
    }
}
