package com.synix.uwait_backend.service;

import com.synix.uwait_backend.dto.ownerearnings.EarningsKpiResponse;
import com.synix.uwait_backend.dto.ownerearnings.TopProductResponse;
import com.synix.uwait_backend.model.*;
import com.synix.uwait_backend.model.subscription.SubscriptionFeature;
import com.synix.uwait_backend.repository.*;
import com.synix.uwait_backend.service.emailsend.EmailService;
import com.synix.uwait_backend.service.emailsend.OtpMailSender;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OwnerEarningsServiceTest {

    @Mock private OrderRepository orderRepo;
    @Mock private ShopRepository shopRepo;
    @Mock private ProductRepository productRepo;
    @Mock private OrderItemRepository orderItemRepo;
    @Mock private SubscriptionRepository subscriptionRepo;
    @Mock private CategoryRepository categoryRepo;
    @Mock private UserRepository userRepo;
    @Mock private EmailService emailService;
    @Mock private EmailOtpRepository emailOtpRepo;
    @Mock private OtpMailSender otpMailSender;
    @Mock private PasswordEncoder passwordEncoder;
    @Mock private StockHistoryRepository stockHistoryRepo;
    @Mock private FeatureGuardService featureGuard;
    @Mock private EmailNotificationService emailNotificationService;

    private OwnerServiceImpl ownerService;
    private Shop shop;

    @BeforeEach
    void setUp() {
        ownerService = new OwnerServiceImpl(
                orderRepo,
                shopRepo,
                productRepo,
                orderItemRepo,
                subscriptionRepo,
                ZoneId.of("Asia/Kolkata"),
                categoryRepo,
                userRepo,
                emailService,
                emailOtpRepo,
                otpMailSender,
                passwordEncoder,
                stockHistoryRepo,
                featureGuard,
                org.mockito.Mockito.mock(RefreshTokenService.class),
                org.mockito.Mockito.mock(LoginAttemptService.class),
                emailNotificationService
        );
        shop = new Shop();
        shop.setId(UUID.randomUUID());
        shop.setPublicCode("SHOP_EARN");
    }

    @Test
    void getKpisUsesCompletedOrderCountForAvgAndIstMonthRangeForMonthly() {
        when(shopRepo.findByOwner_Email("owner@qshopn.com")).thenReturn(Optional.of(shop));
        when(orderRepo.sumCompletedOrdersAmount(shop)).thenReturn(new BigDecimal("1000.00"));
        when(orderRepo.sumSalesBetween(eq(shop), any(LocalDateTime.class), any(LocalDateTime.class)))
                .thenReturn(new BigDecimal("400.00"));
        when(orderRepo.sumPendingPayments(shop)).thenReturn(new BigDecimal("250.00"));
        when(orderRepo.countByShop(shop)).thenReturn(10L);
        when(orderRepo.countByShopAndStatus(shop, OrderStatus.COMPLETED)).thenReturn(4L);

        EarningsKpiResponse kpis = ownerService.getKpis("owner@qshopn.com");

        assertEquals(new BigDecimal("1000.00"), kpis.getTotalEarnings());
        assertEquals(new BigDecimal("400.00"), kpis.getMonthlyEarnings());
        assertEquals(new BigDecimal("250.00"), kpis.getPendingPayments());
        assertEquals(10L, kpis.getTotalOrders());
        assertEquals(new BigDecimal("250.00"), kpis.getAvgOrderValue());
    }

    @Test
    void getTopProductsUsesStoredOrderItemPriceEvenIfProductPriceChanged() {
        Product p = new Product();
        p.setId(55L);
        p.setName("Mug");
        p.setSellingPrice(new BigDecimal("999.00"));

        OrderItem item = new OrderItem();
        item.setProduct(p);
        item.setQuantity(2);
        item.setUnitPrice(new BigDecimal("200.00"));
        item.setTotalPrice(new BigDecimal("400.00"));

        when(shopRepo.findByOwner_Email("owner@qshopn.com")).thenReturn(Optional.of(shop));
        when(featureGuard.hasFeature(shop, SubscriptionFeature.TOP_SELLING_3)).thenReturn(true);
        when(featureGuard.hasFeature(shop, SubscriptionFeature.TOP_SELLING_5)).thenReturn(false);
        when(orderItemRepo.findByOrderShopAndOrderStatus(shop, OrderStatus.COMPLETED)).thenReturn(List.of(item));

        List<TopProductResponse> top = ownerService.getTopProducts("owner@qshopn.com");

        assertEquals(1, top.size());
        assertEquals(new BigDecimal("400.00"), top.get(0).getRevenue());
        assertEquals(2L, top.get(0).getQuantitySold());
    }
}
