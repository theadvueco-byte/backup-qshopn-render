package com.synix.uwait_backend.controller;

import com.synix.uwait_backend.dto.CreateOrderRequest;
import com.synix.uwait_backend.dto.PublicShopResponse;
import com.synix.uwait_backend.model.Category;
import com.synix.uwait_backend.model.Order;
import com.synix.uwait_backend.model.PaymentMode;
import com.synix.uwait_backend.model.Shop;
import com.synix.uwait_backend.model.subscription.Subscription;
import com.synix.uwait_backend.model.subscription.SubscriptionPlan;
import com.synix.uwait_backend.repository.CategoryRepository;
import com.synix.uwait_backend.repository.OrderRepository;
import com.synix.uwait_backend.repository.ShopRepository;
import com.synix.uwait_backend.service.OrderService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.ResponseEntity;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PublicOrderControllerTest {

    @Mock private OrderService orderService;
    @Mock private ShopRepository shopRepo;
    @Mock private CategoryRepository categoryRepo;
    @Mock private OrderRepository orderRepo;

    private PublicOrderController controller;

    @BeforeEach
    void setUp() {
        controller = new PublicOrderController(orderService, shopRepo, categoryRepo, orderRepo, new com.synix.uwait_backend.service.OrderTrackAccess());
    }

    @Test
    void getProductsDelegatesToOrderService() {
        when(orderService.getPublicProducts("SHOP123", null)).thenReturn(List.of());

        ResponseEntity<?> res = controller.getProducts("SHOP123", null);

        assertEquals(200, res.getStatusCode().value());
        verify(orderService).getPublicProducts("SHOP123", null);
    }

    @Test
    void listPublicReturnsCategoriesForShop() {
        UUID shopId = UUID.randomUUID();
        Shop shop = new Shop();
        shop.setId(shopId);
        Category cat = new Category();
        cat.setName("Snacks");

        when(shopRepo.findByPublicCode("SHOP123")).thenReturn(Optional.of(shop));
        when(categoryRepo.findByShopId(shopId)).thenReturn(List.of(cat));

        List<Category> categories = controller.listPublic("SHOP123");
        assertEquals(1, categories.size());
        assertEquals("Snacks", categories.get(0).getName());
    }

    @Test
    void getShopOfferReturnsOfferFields() {
        Shop shop = new Shop();
        shop.setShopOfferName("Diwali Sale");
        shop.setShopOfferPercent(BigDecimal.valueOf(20));
        shop.setOfferActive(true);

        when(shopRepo.findByPublicCode("SHOP123")).thenReturn(Optional.of(shop));

        ResponseEntity<?> res = controller.getShopOffer("SHOP123");
        @SuppressWarnings("unchecked")
        Map<String, Object> body = (Map<String, Object>) res.getBody();
        assertNotNull(body);
        assertEquals("Diwali Sale", body.get("offerName"));
        assertEquals(BigDecimal.valueOf(20), body.get("offerPercent"));
        assertEquals(true, body.get("active"));
    }

    @Test
    void getShopPublicReturnsPublicShopResponse() {
        Subscription sub = new Subscription();
        sub.setPlan(SubscriptionPlan.FREE_TRIAL);

        Shop shop = new Shop();
        shop.setPublicCode("SHOP123");
        shop.setShopName("Demo Mart");
        shop.setSubscription(sub);

        when(shopRepo.findByPublicCode("SHOP123")).thenReturn(Optional.of(shop));

        ResponseEntity<?> res = controller.getShopPublic("SHOP123");
        assertEquals(200, res.getStatusCode().value());
        assertInstanceOf(PublicShopResponse.class, res.getBody());
    }

    @Test
    void placeOrderReturnsSavedOrderId() throws Exception {
        CreateOrderRequest req = new CreateOrderRequest();
        Order order = new Order();
        order.setId(55L);

        when(orderService.placeOrder("SHOP123", req, PaymentMode.COD)).thenReturn(order);

        org.springframework.mock.web.MockHttpServletRequest http = new org.springframework.mock.web.MockHttpServletRequest();
        http.setRemoteAddr("10.20.30.40");

        ResponseEntity<?> res = controller.placeOrder("SHOP123", req, PaymentMode.COD, http);
        @SuppressWarnings("unchecked")
        Map<String, Object> body = (Map<String, Object>) res.getBody();
        assertNotNull(body);
        assertEquals(55L, body.get("orderId"));
    }

    @Test
    void placeOrderRateLimitsAfterTwentyRequestsPerMinute() throws Exception {
        CreateOrderRequest req = new CreateOrderRequest();
        Order order = new Order();
        order.setId(56L);
        when(orderService.placeOrder("SHOP123", req, PaymentMode.COD)).thenReturn(order);

        org.springframework.mock.web.MockHttpServletRequest http = new org.springframework.mock.web.MockHttpServletRequest();
        http.setRemoteAddr("10.99.88.77");

        for (int i = 0; i < 20; i++) {
            controller.placeOrder("SHOP123", req, PaymentMode.COD, http);
        }
        assertThrows(com.synix.uwait_backend.exception.TooManyRequestsException.class,
                () -> controller.placeOrder("SHOP123", req, PaymentMode.COD, http));
    }

    @Test
    void payViaUpiReturnsLinkAndBackendExpiryMetadata() {
        Shop shop = new Shop();
        shop.setPublicCode("SHOP123");
        Order order = new Order();
        order.setId(45L);
        order.setShop(shop);

        when(orderRepo.findById(45L)).thenReturn(Optional.of(order));
        when(orderService.generateUpiLink(45L)).thenReturn("upi://pay?pa=demo@upi&am=99.50");

        ResponseEntity<?> res = controller.payViaUpi("SHOP123", 45L);
        @SuppressWarnings("unchecked")
        Map<String, Object> body = (Map<String, Object>) res.getBody();
        assertNotNull(body);
        assertEquals("upi://pay?pa=demo@upi&am=99.50", body.get("upiLink"));
        assertEquals(300, body.get("expiresInSeconds"));
        assertNotNull(body.get("expiresAt"));
    }
}
