package com.synix.uwait_backend.controller;

import com.synix.uwait_backend.model.*;
import com.synix.uwait_backend.repository.*;
import com.synix.uwait_backend.service.AdminNotificationService;
import com.synix.uwait_backend.service.BillingService;
import com.synix.uwait_backend.service.OrderService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.server.ResponseStatusException;

import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OwnerOrderControllerSecurityAndTransitionTest {

    @Mock private OrderService orderService;
    @Mock private OrderRepository orderRepo;
    @Mock private ShopRepository shopRepo;
    @Mock private ProductRepository productRepo;
    @Mock private StockHistoryRepository stockHistoryRepo;
    @Mock private BillingService billingService;
    @Mock private AdminNotificationService adminNotificationService;
    @Mock private AdminRepository adminRepo;
    @Mock private Authentication auth;

    private OwnerOrderController controller;
    private Shop ownerShop;
    private Shop otherShop;

    @BeforeEach
    void setUp() {
        controller = new OwnerOrderController(
                orderService,
                orderRepo,
                shopRepo,
                productRepo,
                stockHistoryRepo,
                billingService,
                adminNotificationService,
                adminRepo,
                ZoneId.of("Asia/Kolkata")
        );
        ownerShop = new Shop();
        ownerShop.setId(UUID.randomUUID());
        ownerShop.setPublicCode("SHOP1");

        otherShop = new Shop();
        otherShop.setId(UUID.randomUUID());
        otherShop.setPublicCode("SHOP2");

        lenient().when(auth.isAuthenticated()).thenReturn(true);
        lenient().when(auth.getName()).thenReturn("owner@shop1.com");
        lenient().when(shopRepo.findByOwner_Email("owner@shop1.com")).thenReturn(Optional.of(ownerShop));
    }

    @Test
    void completeRejectsAnotherShopsOrder() {
        Order foreignOrder = new Order();
        foreignOrder.setId(10L);
        foreignOrder.setShop(otherShop);
        foreignOrder.setStatus(OrderStatus.OUT_FOR_DELIVERY);
        when(orderRepo.findById(10L)).thenReturn(Optional.of(foreignOrder));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> controller.complete(10L, auth));
        assertEquals(HttpStatus.FORBIDDEN, ex.getStatusCode());
        verify(orderRepo, never()).save(any());
    }

    @Test
    void completeRejectsSkippingFromNewAndFinishedOrders() {
        for (OrderStatus invalid : List.of(OrderStatus.NEW, OrderStatus.PAID, OrderStatus.CANCELLED, OrderStatus.REFUNDED)) {
            Order order = new Order();
            order.setId(11L);
            order.setShop(ownerShop);
            order.setStatus(invalid);
            when(orderRepo.findById(11L)).thenReturn(Optional.of(order));

            ResponseEntity<?> res = controller.complete(11L, auth);
            assertEquals(HttpStatus.BAD_REQUEST, res.getStatusCode(), "Expected 400 for status " + invalid);
        }
        verify(orderRepo, never()).save(any());
    }

    @Test
    void completeSucceedsForOutForDeliveryOwnedOrder() {
        Order order = new Order();
        order.setId(12L);
        order.setShop(ownerShop);
        order.setStatus(OrderStatus.OUT_FOR_DELIVERY);

        when(orderRepo.findById(12L)).thenReturn(Optional.of(order));
        when(productRepo.findTotalStock(ownerShop)).thenReturn(10L);
        when(stockHistoryRepo.findByShopAndDate(eq(ownerShop), any())).thenReturn(Optional.empty());
        when(adminRepo.findAll()).thenReturn(List.of());

        ResponseEntity<?> res = controller.complete(12L, auth);

        assertEquals(HttpStatus.OK, res.getStatusCode());
        assertEquals(OrderStatus.COMPLETED, order.getStatus());
        assertNotNull(order.getCompletedAt());
        verify(orderRepo).save(order);
    }
}

