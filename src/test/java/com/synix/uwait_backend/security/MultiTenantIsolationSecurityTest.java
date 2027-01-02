package com.synix.uwait_backend.security;

import com.synix.uwait_backend.config.PlanConfig;
import com.synix.uwait_backend.controller.NotificationController;
import com.synix.uwait_backend.controller.OwnerController;
import com.synix.uwait_backend.controller.ProductController;
import com.synix.uwait_backend.controller.PublicOrderController;
import com.synix.uwait_backend.controller.supports.OwnerSupportController;
import com.synix.uwait_backend.dto.TicketResponseRequest;
import com.synix.uwait_backend.model.*;
import com.synix.uwait_backend.model.supports.SupportTicket;
import com.synix.uwait_backend.repository.*;
import com.synix.uwait_backend.service.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class MultiTenantIsolationSecurityTest {

    @Mock private ShopRepository shopRepo;
    @Mock private SupportTicketRepository ticketRepo;
    @Mock private SupportTicketService ticketService;
    @Mock private NotificationService notificationService;
    @Mock private NotificationRepository notificationRepo;
    @Mock private OwnerService ownerService;
    @Mock private SubscriptionRepository subscriptionRepo;
    @Mock private SubscriptionService subscriptionService;
    @Mock private UserRepository userRepo;
    @Mock private PromoCodeService promoCodeService;
    @Mock private PlanConfig planConfig;
    @Mock private ShopOnboardingService onboardingService;
    @Mock private FileStorageService fileStorageService;
    @Mock private ProductRepository productRepo;
    @Mock private CategoryRepository categoryRepo;
    @Mock private SubscriptionGuardService guardService;
    @Mock private OrderItemRepository orderItemRepo;
    @Mock private FeatureGuardService featureGuard;
    @Mock private OrderService orderService;
    @Mock private OrderRepository orderRepo;
    @Mock private Authentication authA;

    private Shop shopA;
    private Shop shopB;
    private User ownerA;

    @BeforeEach
    void setUp() {
        shopA = new Shop();
        shopA.setId(UUID.randomUUID());
        shopA.setPublicCode("SHOP_A");
        shopA.setOwnerEmail("ownerA@qshopn.com");
        shopA.setBannerUrls(new ArrayList<>(List.of("https://r2.dev/banners/SHOP_A/b1.png")));

        shopB = new Shop();
        shopB.setId(UUID.randomUUID());
        shopB.setPublicCode("SHOP_B");
        shopB.setOwnerEmail("ownerB@qshopn.com");

        ownerA = new User();
        ownerA.setEmail("ownerA@qshopn.com");

        lenient().when(authA.isAuthenticated()).thenReturn(true);
        lenient().when(authA.getName()).thenReturn("ownerA@qshopn.com");
        lenient().when(shopRepo.findByOwner_Email("ownerA@qshopn.com")).thenReturn(Optional.of(shopA));
    }

    @Test
    void ownerSupportRejectsCrossShopTicketAccessAndMutations() {
        OwnerSupportController controller = new OwnerSupportController(ticketService, shopRepo, ticketRepo);

        ResponseStatusException listEx = assertThrows(ResponseStatusException.class,
                () -> controller.list("SHOP_B", authA));
        assertEquals(HttpStatus.FORBIDDEN, listEx.getStatusCode());

        SupportTicket ticketB = new SupportTicket();
        ticketB.setId(99L);
        ticketB.setShop(shopB);
        when(ticketRepo.findById(99L)).thenReturn(Optional.of(ticketB));

        ResponseStatusException respondEx = assertThrows(ResponseStatusException.class,
                () -> controller.respond(99L, new TicketResponseRequest(), authA));
        assertEquals(HttpStatus.FORBIDDEN, respondEx.getStatusCode());

        ResponseStatusException approveEx = assertThrows(ResponseStatusException.class,
                () -> controller.approveRequest(99L, "ok", authA));
        assertEquals(HttpStatus.FORBIDDEN, approveEx.getStatusCode());
    }

    @Test
    void notificationServiceRejectsCrossShopReadAndDelete() {
        NotificationServiceImpl realService = new NotificationServiceImpl(notificationRepo);
        Notification notifB = new Notification();
        notifB.setId(55L);
        notifB.setShop(shopB);
        when(notificationRepo.findById(55L)).thenReturn(Optional.of(notifB));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> realService.markAsReadForShop(55L, shopA));
        assertEquals(HttpStatus.FORBIDDEN, ex.getStatusCode());
        verify(notificationRepo, never()).save(any());

        NotificationController controller = new NotificationController(realService, shopRepo);
        ResponseStatusException delEx = assertThrows(ResponseStatusException.class,
                () -> controller.deleteNotification(55L, authA));
        assertEquals(HttpStatus.FORBIDDEN, delEx.getStatusCode());
    }

    @Test
    void ownerControllerRejectsCrossShopQrAndForeignBannerDelete() {
        OwnerController controller = new OwnerController(
                ownerService, subscriptionRepo, subscriptionService, userRepo,
                shopRepo, promoCodeService, planConfig, onboardingService, fileStorageService
        );
        when(userRepo.findByEmailIgnoreCase("ownerA@qshopn.com")).thenReturn(Optional.of(ownerA));
        when(shopRepo.findAllByOwner(ownerA)).thenReturn(List.of(shopA));

        ResponseStatusException qrEx = assertThrows(ResponseStatusException.class,
                () -> controller.downloadQr("SHOP_B", authA));
        assertEquals(HttpStatus.FORBIDDEN, qrEx.getStatusCode());

        ResponseStatusException bannerEx = assertThrows(ResponseStatusException.class,
                () -> controller.deleteOfferBanner("https://r2.dev/banners/SHOP_B/secret.png", authA));
        assertEquals(HttpStatus.FORBIDDEN, bannerEx.getStatusCode());
        verify(fileStorageService, never()).delete(any());
    }

    @Test
    void productControllerRejectsForeignCategoryOnAddProduct() {
        ProductController controller = new ProductController(
                productRepo, categoryRepo, shopRepo, guardService,
                subscriptionRepo, planConfig, orderItemRepo, fileStorageService, featureGuard
        );
        Category categoryB = new Category();
        categoryB.setId(77L);
        categoryB.setShop(shopB);
        when(categoryRepo.findById(77L)).thenReturn(Optional.of(categoryB));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> controller.addProduct(
                        "Mug", "Desc", new BigDecimal("100"), null, new BigDecimal("90"),
                        BigDecimal.ZERO, 5, 77L, false, null, null, null, null, null, null, null, null, null, null, null, authA
                ));
        assertEquals(HttpStatus.FORBIDDEN, ex.getStatusCode());
        verify(productRepo, never()).save(any());
    }

    @Test
    void publicOrderControllerRejectsOrderBelongingToDifferentShopCode() {
        PublicOrderController controller = new PublicOrderController(orderService, shopRepo, categoryRepo, orderRepo, new com.synix.uwait_backend.service.OrderTrackAccess());
        Order orderB = new Order();
        orderB.setId(500L);
        orderB.setShop(shopB);
        when(orderRepo.findById(500L)).thenReturn(Optional.of(orderB));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> controller.payViaUpi("SHOP_A", 500L));
        assertEquals(HttpStatus.NOT_FOUND, ex.getStatusCode());
    }
}

