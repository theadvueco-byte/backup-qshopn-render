package com.synix.uwait_backend.controller;

import com.synix.uwait_backend.config.PlanConfig;
import com.synix.uwait_backend.dto.ProductResponse;
import com.synix.uwait_backend.dto.ownerorder.OwnerOrderSummaryResponse;
import com.synix.uwait_backend.model.Category;
import com.synix.uwait_backend.model.OrderStatus;
import com.synix.uwait_backend.model.PaymentMode;
import com.synix.uwait_backend.model.Product;
import com.synix.uwait_backend.model.Shop;
import com.synix.uwait_backend.model.subscription.Subscription;
import com.synix.uwait_backend.model.subscription.SubscriptionPlan;
import com.synix.uwait_backend.repository.*;
import com.synix.uwait_backend.service.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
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
class OwnerPageableEndpointsTest {

    @Mock private OrderService orderService;
    @Mock private OrderRepository orderRepo;
    @Mock private ShopRepository shopRepo;
    @Mock private ProductRepository productRepo;
    @Mock private StockHistoryRepository stockHistoryRepo;
    @Mock private BillingService billingService;
    @Mock private AdminNotificationService adminNotificationService;
    @Mock private AdminRepository adminRepo;
    @Mock private CategoryRepository categoryRepo;
    @Mock private SubscriptionGuardService guard;
    @Mock private SubscriptionRepository subscriptionRepository;
    @Mock private PlanConfig planConfig;
    @Mock private OrderItemRepository orderItemRepository;
    @Mock private FileStorageService fileStorageService;
    @Mock private FeatureGuardService featureGuard;
    @Mock private OwnerService ownerService;
    @Mock private Authentication auth;

    private OwnerOrderController orderController;
    private ProductController productController;
    private CategoryController categoryController;
    private OwnerEarningsController earningsController;

    private Shop shopA;
    private Shop shopB;

    @BeforeEach
    void setUp() {
        orderController = new OwnerOrderController(
                orderService, orderRepo, shopRepo, productRepo, stockHistoryRepo,
                billingService, adminNotificationService, adminRepo, ZoneId.of("Asia/Kolkata")
        );
        productController = new ProductController(
                productRepo, categoryRepo, shopRepo, guard, subscriptionRepository,
                planConfig, orderItemRepository, fileStorageService, featureGuard
        );
        categoryController = new CategoryController(
                categoryRepo, shopRepo, guard, productRepo
        );
        earningsController = new OwnerEarningsController(
                ownerService, shopRepo, orderRepo
        );

        shopA = new Shop();
        shopA.setId(UUID.randomUUID());
        Subscription subA = new Subscription();
        subA.setPlan(SubscriptionPlan.GROWTH);
        shopA.setSubscription(subA);

        shopB = new Shop();
        shopB.setId(UUID.randomUUID());
    }

    @Test
    void ordersPagedUsesAuthenticatedShopIdAndClampsPageable() {
        when(auth.isAuthenticated()).thenReturn(true);
        when(auth.getName()).thenReturn("shopA@qshopn.com");
        when(shopRepo.findByOwner_Email("shopA@qshopn.com")).thenReturn(Optional.of(shopA));

        OwnerOrderSummaryResponse row = new OwnerOrderSummaryResponse(
                101L, "ORD-101", "Alice", "9876543210",
                PaymentMode.UPI, OrderStatus.NEW, BigDecimal.valueOf(250), LocalDateTime.now()
        );
        Page<OwnerOrderSummaryResponse> repoPage = new PageImpl<>(List.of(row));
        when(orderRepo.findOwnerOrdersPaged(eq(shopA.getId()), eq(OrderStatus.NEW), eq("Alice"), any(Pageable.class)))
                .thenReturn(repoPage);

        @SuppressWarnings("unchecked")
        Page<OwnerOrderSummaryResponse> result = (Page<OwnerOrderSummaryResponse>) orderController
                .list(-2, 500, OrderStatus.NEW, "  Alice  ", auth).getBody();

        assertNotNull(result);

        assertEquals(1, result.getTotalElements());
        assertEquals("ORD-101", result.getContent().get(0).getOrderNumber());

        ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);
        verify(orderRepo).findOwnerOrdersPaged(eq(shopA.getId()), eq(OrderStatus.NEW), eq("Alice"), pageableCaptor.capture());
        verify(orderRepo, never()).findOwnerOrdersPaged(eq(shopB.getId()), any(), any(), any());
        assertEquals(0, pageableCaptor.getValue().getPageNumber());
        assertEquals(100, pageableCaptor.getValue().getPageSize());
    }

    @Test
    void ordersPagedRejectsUnauthenticatedCaller() {
        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> orderController.list(0, 10, null, null, null));
        assertEquals(HttpStatus.UNAUTHORIZED, ex.getStatusCode());
        verifyNoInteractions(orderRepo);
    }

    @Test
    void ordersWithoutPageParamsReturnsList() {
        when(auth.isAuthenticated()).thenReturn(true);
        when(auth.getName()).thenReturn("shopA@qshopn.com");
        when(shopRepo.findByOwner_Email("shopA@qshopn.com")).thenReturn(Optional.of(shopA));
        when(orderRepo.findOwnerOrders(shopA.getId())).thenReturn(List.of());

        Object body = orderController.list(null, null, null, null, auth).getBody();
        assertTrue(body instanceof List);
        verify(orderRepo).findOwnerOrders(shopA.getId());
    }

    @Test
    void productsPagedUsesAuthenticatedShopIdAndClampsPageable() {
        when(auth.isAuthenticated()).thenReturn(true);
        when(auth.getName()).thenReturn("shopA@qshopn.com");
        when(shopRepo.findByOwner_Email("shopA@qshopn.com")).thenReturn(Optional.of(shopA));

        Product p = new Product();
        p.setId(55L);
        p.setName("Test Mug");
        p.setMrpPrice(BigDecimal.valueOf(250));
        p.setSellingPrice(BigDecimal.valueOf(200));
        p.setStock(10);
        p.setActive(true);
        p.setShop(shopA);

        when(productRepo.findOwnerProductsPaged(eq(shopA.getId()), eq(7L), eq("Mug"), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(p)));

        @SuppressWarnings("unchecked")
        Page<ProductResponse> result = (Page<ProductResponse>) productController
                .list(0, 0, 7L, " Mug ", auth).getBody();

        assertNotNull(result);

        assertEquals(1, result.getTotalElements());
        assertEquals("Test Mug", result.getContent().get(0).getName());

        ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);
        verify(productRepo).findOwnerProductsPaged(eq(shopA.getId()), eq(7L), eq("Mug"), pageableCaptor.capture());
        verify(productRepo, never()).findOwnerProductsPaged(eq(shopB.getId()), any(), any(), any());
        assertEquals(0, pageableCaptor.getValue().getPageNumber());
        assertEquals(1, pageableCaptor.getValue().getPageSize());
    }

    @Test
    void categoriesPagedUsesAuthenticatedShopIdAndClampsPageable() {
        when(auth.isAuthenticated()).thenReturn(true);
        when(auth.getName()).thenReturn("shopA@qshopn.com");
        when(shopRepo.findByOwner_Email("shopA@qshopn.com")).thenReturn(Optional.of(shopA));

        Category c = new Category();
        c.setId(9L);
        c.setName("Beverages");
        c.setShop(shopA);

        when(categoryRepo.findOwnerCategoriesPaged(eq(shopA.getId()), eq("Bev"), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(c)));

        @SuppressWarnings("unchecked")
        Page<Category> result = (Page<Category>) categoryController
                .list(1, 20, " Bev ", auth).getBody();

        assertNotNull(result);

        assertEquals(1, result.getTotalElements());
        assertEquals("Beverages", result.getContent().get(0).getName());
        assertNotNull(result.getContent().get(0).getCreatedAt());

        ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);
        verify(categoryRepo).findOwnerCategoriesPaged(eq(shopA.getId()), eq("Bev"), pageableCaptor.capture());
        verify(categoryRepo, never()).findOwnerCategoriesPaged(eq(shopB.getId()), any(), any());
        assertEquals(1, pageableCaptor.getValue().getPageNumber());
        assertEquals(20, pageableCaptor.getValue().getPageSize());
    }

    @Test
    void earningsOrdersPagedUsesAuthenticatedShopId() {
        when(auth.isAuthenticated()).thenReturn(true);
        when(auth.getName()).thenReturn("shopA@qshopn.com");
        when(shopRepo.findByOwner_Email("shopA@qshopn.com")).thenReturn(Optional.of(shopA));

        when(orderRepo.findOwnerOrdersPaged(eq(shopA.getId()), isNull(), isNull(), any(Pageable.class)))
                .thenReturn(Page.empty());

        ResponseEntity<?> response = earningsController.getOrders(0, 10, null, "   ", auth);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertTrue(response.getBody() instanceof Page);
        verify(orderRepo).findOwnerOrdersPaged(eq(shopA.getId()), isNull(), isNull(), any(Pageable.class));
        verify(orderRepo, never()).findOwnerOrdersPaged(eq(shopB.getId()), any(), any(), any());
    }
}

