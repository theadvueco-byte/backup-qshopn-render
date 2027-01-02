package com.synix.uwait_backend.controller;

import com.synix.uwait_backend.config.PlanConfig;
import com.synix.uwait_backend.dto.ProductResponse;
import com.synix.uwait_backend.model.Category;
import com.synix.uwait_backend.model.Product;
import com.synix.uwait_backend.model.subscription.Subscription;
import com.synix.uwait_backend.model.subscription.SubscriptionPlan;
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

import java.math.BigDecimal;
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

    private Shop shopWithPlan() {
        Shop shop = new Shop();
        shop.setId(UUID.randomUUID());
        shop.setPublicCode("VAR01");
        Subscription sub = new Subscription();
        sub.setPlan(SubscriptionPlan.GROWTH);
        shop.setSubscription(sub);
        when(shopRepo.findByOwner_Email("owner@qshopn.com")).thenReturn(Optional.of(shop));
        Category category = new Category();
        category.setId(5L);
        category.setShop(shop);
        when(categoryRepo.findById(5L)).thenReturn(Optional.of(category));
        lenient().when(productRepo.save(any(Product.class))).thenAnswer(inv -> inv.getArgument(0));
        return shop;
    }

    private ResponseEntity<?> add(String brand, String variantsJson, String specsJson) throws java.io.IOException {
        return controller.addProduct(
                "Linen Shirt", "desc", new BigDecimal("999"), null, new BigDecimal("799"), null, 0, 5L, false,
                null, null, null, brand, "India", "Lenin Clothing, Chennai", "Colour", "Size", variantsJson, specsJson, null, auth);
    }

    @Test
    void addProductSavesTheDetailsAndVariantsAndReturnsThem() throws Exception {
        shopWithPlan();
        ResponseEntity<?> response = add("LENIN",
                "[{\"option1\":\"Olive\",\"option2\":\"M\",\"stock\":3},{\"option1\":\"Olive\",\"option2\":\"L\",\"stock\":10,\"sellingPrice\":849}]",
                "[{\"name\":\"Fabric\",\"value\":\"Linen blend\"}]");

        assertEquals(200, response.getStatusCode().value());
        ProductResponse body = (ProductResponse) response.getBody();
        assertNotNull(body);
        assertEquals("LENIN", body.getBrand());
        assertEquals("India", body.getCountryOfOrigin());
        assertEquals("Lenin Clothing, Chennai", body.getManufacturer());
        assertEquals("Colour", body.getOption1Name());
        assertEquals("Size", body.getOption2Name());
        assertEquals(13, body.getStock());
        assertTrue(body.isInStock());
        assertEquals(2, body.getVariants().size());
        assertEquals("Olive / M", body.getVariants().get(0).getLabel());
        // no own price: the variant uses the product's price; an own price is kept
        assertEquals(new BigDecimal("799"), body.getVariants().get(0).getSellingPrice());
        assertEquals(new BigDecimal("849"), body.getVariants().get(1).getSellingPrice());
        // the owner's form gets only the prices the owner typed, so saving does not turn the product price into an own price
        assertNull(body.getVariants().get(0).getOwnSellingPrice());
        assertEquals(new BigDecimal("849"), body.getVariants().get(1).getOwnSellingPrice());
        assertEquals(1, body.getSpecifications().size());
        assertEquals("Fabric", body.getSpecifications().get(0).getName());
    }

    @Test
    void addProductWithoutTheNewFieldsStillWorksAsBefore() throws Exception {
        shopWithPlan();
        ResponseEntity<?> response = controller.addProduct(
                "Mug", "desc", new BigDecimal("150"), null, new BigDecimal("150"), null, 7, 5L, false,
                null, null, null, null, null, null, null, null, null, null, null, auth);

        ProductResponse body = (ProductResponse) response.getBody();
        assertNotNull(body);
        assertEquals(7, body.getStock());
        assertTrue(body.getVariants().isEmpty());
        assertTrue(body.getSpecifications().isEmpty());
        assertNull(body.getBrand());
        assertNull(body.getOption1Name());
    }

    @Test
    void addProductRejectsBadVariantsBeforeAnythingIsSaved() throws Exception {
        shopWithPlan();
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> add("LENIN",
                "[{\"option1\":\"Olive\",\"option2\":\"M\",\"stock\":-2}]", null));
        assertTrue(ex.getMessage().contains("negative"));
        verify(productRepo, never()).save(any());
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
