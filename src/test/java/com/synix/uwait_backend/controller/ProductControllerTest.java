package com.synix.uwait_backend.controller;

import com.synix.uwait_backend.config.PlanConfig;
import com.synix.uwait_backend.model.Product;
import com.synix.uwait_backend.model.Shop;
import com.synix.uwait_backend.repository.*;
import com.synix.uwait_backend.service.FeatureGuardService;
import com.synix.uwait_backend.service.FileStorageService;
import com.synix.uwait_backend.service.SubscriptionGuardService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ProductControllerTest {

    @Mock private ProductRepository productRepo;
    @Mock private CategoryRepository categoryRepo;
    @Mock private ShopRepository shopRepo;
    @Mock private SubscriptionGuardService guard;
    @Mock private SubscriptionRepository subscriptionRepository;
    @Mock private PlanConfig planConfig;
    @Mock private OrderItemRepository orderItemRepository;
    @Mock private FileStorageService fileStorageService;
    @Mock private FeatureGuardService featureGuard;
    @Mock private Authentication auth;

    private ProductController controller;

    @BeforeEach
    void setUp() {
        controller = new ProductController(
                productRepo, categoryRepo, shopRepo, guard,
                subscriptionRepository, planConfig, orderItemRepository,
                fileStorageService, featureGuard
        );
        when(auth.getName()).thenReturn("owner@qshopn.com");
    }

    @Test
    void toggleUpdatesProductActiveStatus() {
        UUID shopId = UUID.randomUUID();
        Shop shop = new Shop();
        shop.setId(shopId);
        Product product = new Product();
        product.setId(10L);
        product.setActive(true);

        when(shopRepo.findByOwner_Email("owner@qshopn.com")).thenReturn(Optional.of(shop));
        when(productRepo.findByIdAndShopId(10L, shopId)).thenReturn(product);

        ResponseEntity<?> response = controller.toggle(10L, false, auth);

        assertEquals(200, response.getStatusCode().value());
        assertFalse(product.isActive());
        verify(productRepo).save(product);
    }

    @Test
    void deleteSoftDeactivatesProductWhenOrdersExist() {
        UUID shopId = UUID.randomUUID();
        Shop shop = new Shop();
        shop.setId(shopId);
        Product product = new Product();
        product.setId(20L);
        product.setActive(true);

        when(shopRepo.findByOwner_Email("owner@qshopn.com")).thenReturn(Optional.of(shop));
        when(productRepo.findByIdAndShopId(20L, shopId)).thenReturn(product);
        when(orderItemRepository.existsByProduct_Id(20L)).thenReturn(true);

        ResponseEntity<?> response = controller.delete(20L, auth);

        assertEquals(200, response.getStatusCode().value());
        assertFalse(product.isActive());
        verify(productRepo).save(product);
        verify(productRepo, never()).delete(any());
    }

    @Test
    void deleteRemovesProductWhenNoOrdersExist() {
        UUID shopId = UUID.randomUUID();
        Shop shop = new Shop();
        shop.setId(shopId);
        Product product = new Product();
        product.setId(30L);

        when(shopRepo.findByOwner_Email("owner@qshopn.com")).thenReturn(Optional.of(shop));
        when(productRepo.findByIdAndShopId(30L, shopId)).thenReturn(product);
        when(orderItemRepository.existsByProduct_Id(30L)).thenReturn(false);

        ResponseEntity<?> response = controller.delete(30L, auth);

        assertEquals(200, response.getStatusCode().value());
        @SuppressWarnings("unchecked")
        Map<String, Object> body = (Map<String, Object>) response.getBody();
        assertNotNull(body);
        assertTrue(body.get("message").toString().contains("deleted"));
        verify(productRepo).delete(product);
    }

    @Test
    void deleteThrowsWhenProductNotFoundForShop() {
        UUID shopId = UUID.randomUUID();
        Shop shop = new Shop();
        shop.setId(shopId);
        when(shopRepo.findByOwner_Email("owner@qshopn.com")).thenReturn(Optional.of(shop));
        when(productRepo.findByIdAndShopId(99L, shopId)).thenReturn(null);

        RuntimeException ex = assertThrows(RuntimeException.class, () -> controller.delete(99L, auth));
        assertTrue(ex.getMessage().contains("Product not found"));
    }
}
