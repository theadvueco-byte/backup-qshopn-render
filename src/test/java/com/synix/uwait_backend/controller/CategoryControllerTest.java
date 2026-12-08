package com.synix.uwait_backend.controller;

import com.synix.uwait_backend.model.Category;
import com.synix.uwait_backend.model.Shop;
import com.synix.uwait_backend.repository.CategoryRepository;
import com.synix.uwait_backend.repository.ProductRepository;
import com.synix.uwait_backend.repository.ShopRepository;
import com.synix.uwait_backend.service.SubscriptionGuardService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.Authentication;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CategoryControllerTest {

    @Mock private CategoryRepository categoryRepo;
    @Mock private ShopRepository shopRepo;
    @Mock private SubscriptionGuardService guard;
    @Mock private ProductRepository productRepository;
    @Mock private Authentication auth;

    private CategoryController controller;

    @BeforeEach
    void setUp() {
        controller = new CategoryController(categoryRepo, shopRepo, guard, productRepository);
        when(auth.getName()).thenReturn("owner@qshopn.com");
    }

    @Test
    void createChecksPlanLimitAndSavesCategory() {
        Shop shop = new Shop();
        shop.setId(UUID.randomUUID());
        Category input = new Category();
        input.setName("Electronics");

        when(shopRepo.findByOwner_Email("owner@qshopn.com")).thenReturn(Optional.of(shop));
        when(categoryRepo.save(input)).thenReturn(input);

        Category saved = controller.create(input, auth);

        verify(guard).checkCategoryLimit(shop);
        assertEquals(shop, saved.getShop());
        assertEquals("Electronics", saved.getName());
    }

    @Test
    void updateRejectsDifferentShopOwner() {
        Shop ownerShop = new Shop();
        ownerShop.setId(UUID.randomUUID());

        Shop otherShop = new Shop();
        otherShop.setId(UUID.randomUUID());

        Category existing = new Category();
        existing.setId(10L);
        existing.setShop(otherShop);

        Category updated = new Category();
        updated.setName("Tampered");

        when(shopRepo.findByOwner_Email("owner@qshopn.com")).thenReturn(Optional.of(ownerShop));
        when(categoryRepo.findById(10L)).thenReturn(Optional.of(existing));

        RuntimeException ex = assertThrows(RuntimeException.class,
                () -> controller.update(10L, updated, auth));
        assertTrue(ex.getMessage().toLowerCase().contains("unauthorized"));
        verify(categoryRepo, never()).save(any());
    }
}
