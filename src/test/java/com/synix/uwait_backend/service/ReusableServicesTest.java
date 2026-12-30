package com.synix.uwait_backend.service;

import com.synix.uwait_backend.config.DateTimeProvider;
import com.synix.uwait_backend.exception.ResourceNotFoundException;
import com.synix.uwait_backend.model.*;
import com.synix.uwait_backend.repository.AdminNotificationRepository;
import com.synix.uwait_backend.repository.AdminRepository;
import com.synix.uwait_backend.repository.ProductRepository;
import com.synix.uwait_backend.repository.ShopRepository;
import com.synix.uwait_backend.repository.StockHistoryRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ReusableServicesTest {

    @Mock private ShopRepository shopRepo;
    @Mock private ProductRepository productRepo;
    @Mock private StockHistoryRepository stockHistoryRepo;
    @Mock private AdminNotificationRepository adminNotificationRepo;
    @Mock private AdminRepository adminRepo;
    @Mock private Authentication auth;

    @Test
    void shopAuthorizationServiceEnforcesAuthAndSameShop() {
        ShopAuthorizationService service = new ShopAuthorizationService(shopRepo);

        ResponseStatusException unauthEx = assertThrows(ResponseStatusException.class,
                () -> service.requireOwnedShop((Authentication) null));
        assertEquals(HttpStatus.UNAUTHORIZED, unauthEx.getStatusCode());

        Shop shopA = new Shop();
        shopA.setId(UUID.randomUUID());
        Shop shopB = new Shop();
        shopB.setId(UUID.randomUUID());

        when(auth.isAuthenticated()).thenReturn(true);
        when(auth.getName()).thenReturn("ownerA@qshopn.com");
        when(shopRepo.findByOwner_Email("ownerA@qshopn.com")).thenReturn(Optional.of(shopA));

        assertEquals(shopA.getId(), service.requireOwnedShopId(auth));
        assertDoesNotThrow(() -> service.assertSameShop(shopA, shopA, "order"));
        assertThrows(AccessDeniedException.class, () -> service.assertSameShop(shopB, shopA, "order"));

        when(shopRepo.findByOwner_Email("missing@qshopn.com")).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class, () -> service.requireOwnedShop("missing@qshopn.com"));
    }

    @Test
    void moneyCalculationServiceRoundsHalfUpAndFloorsAtZero() {
        MoneyCalculationService calc = new MoneyCalculationService();

        // 199.00 with 33% off -> 199 * 0.33 = 65.67 -> 133.33 (never ArithmeticException)
        assertEquals(new BigDecimal("133.33"), calc.calculateSellingPrice(new BigDecimal("199.00"), 33));
        assertEquals(new BigDecimal("150.00"), calc.resolveSellingPrice(new BigDecimal("200.00"), new BigDecimal("150.00"), null));
        assertEquals(new BigDecimal("0.00"), calc.calculateSellingPrice(new BigDecimal("100.00"), 150));
    }

    @Test
    void dateTimeProviderUsesConfiguredZone() {
        DateTimeProvider provider = new DateTimeProvider(ZoneId.of("Asia/Kolkata"));
        assertEquals(ZoneId.of("Asia/Kolkata"), provider.zoneId());
        assertEquals(LocalDate.now(ZoneId.of("Asia/Kolkata")), provider.today());
    }

    @Test
    void stockManagementServiceRestoresStockAndRecordsSnapshot() {
        DateTimeProvider provider = new DateTimeProvider(ZoneId.of("Asia/Kolkata"));
        StockManagementService stockService = new StockManagementService(productRepo, stockHistoryRepo, provider);

        Shop shop = new Shop();
        shop.setId(UUID.randomUUID());

        Product product = new Product();
        product.setId(10L);
        product.setStock(5);

        OrderItem item = new OrderItem();
        item.setProduct(product);
        item.setQuantity(3);

        Order order = new Order();
        order.setShop(shop);
        order.setItems(List.of(item));

        when(productRepo.findById(10L)).thenReturn(Optional.of(product));
        when(productRepo.findTotalStock(shop)).thenReturn(8L);
        when(stockHistoryRepo.findByShopAndDate(eq(shop), any(LocalDate.class))).thenReturn(Optional.empty());

        stockService.restoreOrderStock(order);

        assertEquals(8, product.getStock());
        verify(productRepo).save(product);
        verify(stockHistoryRepo).save(any(StockHistory.class));
    }

    @Test
    void adminNotificationServiceBatchesNotifyAllAdmins() {
        AdminNotificationServiceImpl service = new AdminNotificationServiceImpl(adminNotificationRepo, adminRepo);
        Admin a1 = new Admin();
        Admin a2 = new Admin();
        when(adminRepo.findAll()).thenReturn(List.of(a1, a2));

        service.notifyAllAdmins("Title", "Body", NotificationSourceType.SYSTEM);

        verify(adminNotificationRepo).saveAll(argThat(list -> {
            int count = 0;
            for (AdminNotification ignored : list) count++;
            return count == 2;
        }));
    }
}

