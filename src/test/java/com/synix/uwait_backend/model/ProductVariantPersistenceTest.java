package com.synix.uwait_backend.model;

import com.synix.uwait_backend.repository.ProductRepository;
import com.synix.uwait_backend.service.ProductDetailsService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Variants and specifications are saved, reloaded in order, and switched off instead of deleted. */
@SpringBootTest
@Transactional
class ProductVariantPersistenceTest {

    @PersistenceContext private EntityManager em;
    @Autowired private ProductRepository productRepo;
    @Autowired private ProductDetailsService details;

    private Shop shop;
    private Category category;

    @BeforeEach
    void setUp() {
        User owner = new User();
        owner.setFullName("Owner");
        owner.setEmail("owner@example.com");
        owner.setPassword("x");
        owner.setRole(Role.CLIENT);
        em.persist(owner);

        shop = new Shop();
        shop.setPublicCode("VAR01");
        shop.setShopName("Variant Shop");
        shop.setOwner(owner);
        shop.setActive(true);
        em.persist(shop);

        category = new Category();
        category.setName("Shirts");
        category.setShop(shop);
        em.persist(category);
    }

    /** Saves and sends it to the database, then forgets it, so the next read really comes from the database. */
    private void save(Product p) {
        em.persist(p);
        em.flush();
    }

    private Product newProduct() {
        Product p = new Product();
        p.setName("Linen Shirt");
        p.setShop(shop);
        p.setCategory(category);
        p.setActive(true);
        p.setAllowCod(true);
        p.setAllowUpi(true);
        p.setStock(0);
        p.setMrpPrice(new BigDecimal("999"));
        p.setSellingPrice(new BigDecimal("799"));
        return p;
    }

    private static final String VARIANTS = "[{\"option1\":\"Olive\",\"option2\":\"M\",\"stock\":3,\"sku\":\"OL-M\"},"
            + "{\"option1\":\"Olive\",\"option2\":\"L\",\"stock\":10,\"sellingPrice\":849},"
            + "{\"option1\":\"Navy\",\"option2\":\"L\",\"stock\":4}]";

    @Test
    void variantsSpecificationsAndDetailsAreSavedAndReadBackInOrder() {
        Product p = newProduct();
        details.applyBasics(p, "LENIN", "India", "Lenin Clothing, Chennai");
        details.applySpecifications(p, "[{\"name\":\"Fabric\",\"value\":\"Linen blend\"},{\"name\":\"Fit\",\"value\":\"Regular\"}]");
        details.applyVariants(p, "Colour", "Size", VARIANTS, 2);
        save(p);
        em.clear();

        Product loaded = productRepo.findById(p.getId()).orElseThrow();
        assertEquals("LENIN", loaded.getBrand());
        assertEquals("India", loaded.getCountryOfOrigin());
        assertEquals("Colour", loaded.getOption1Name());
        assertEquals(17, loaded.getStock());
        assertEquals(List.of("Olive / M", "Olive / L", "Navy / L"),
                loaded.getVariants().stream().map(ProductVariant::getLabel).toList());
        assertEquals("OL-M", loaded.getVariants().get(0).getSku());
        assertEquals(new BigDecimal("849.00"), loaded.getVariants().get(1).getSellingPrice());
        assertEquals(List.of("Fabric", "Fit"),
                loaded.getSpecifications().stream().map(ProductSpecification::getAttributeName).toList());
    }

    @Test
    void savingAgainUpdatesTheSameVariantsAndSwitchesOffTheOnesLeftOut() {
        Product p = newProduct();
        details.applyVariants(p, "Colour", "Size", VARIANTS, 2);
        save(p);
        em.clear();

        Product loaded = productRepo.findById(p.getId()).orElseThrow();
        Long keepId = loaded.getVariants().get(0).getId();
        Long droppedId = loaded.getVariants().get(1).getId();
        details.applyVariants(loaded, "Colour", "Size",
                "[{\"id\":" + keepId + ",\"option1\":\"Olive\",\"option2\":\"M\",\"stock\":9}]", 2);
        em.flush();
        em.clear();

        Product again = productRepo.findById(p.getId()).orElseThrow();
        assertEquals(3, again.getVariants().size());
        assertEquals(1, again.activeVariants().size());
        assertEquals(keepId, again.activeVariants().get(0).getId());
        assertEquals(9, again.getStock());
        ProductVariant dropped = again.getVariants().stream().filter(v -> v.getId().equals(droppedId)).findFirst().orElseThrow();
        assertFalse(dropped.isActive());
        assertEquals(10, dropped.getStock());
    }

    @Test
    void removingAllVariantsGoesBackToOneStockNumber() {
        Product p = newProduct();
        details.applyVariants(p, "Colour", "Size", VARIANTS, 2);
        save(p);
        em.clear();

        Product loaded = productRepo.findById(p.getId()).orElseThrow();
        loaded.setStock(40);
        details.applyVariants(loaded, null, null, "[]", 0);
        em.flush();
        em.clear();

        Product again = productRepo.findById(p.getId()).orElseThrow();
        assertFalse(again.hasVariants());
        assertEquals(40, again.getStock());
        assertNull(again.getOption1Name());
    }

    @Test
    void anOrderItemKeepsTheVariantAndShowsItInTheProductName() {
        Product p = newProduct();
        details.applyVariants(p, "Colour", "Size", VARIANTS, 2);
        save(p);

        OrderItem item = new OrderItem();
        item.setProduct(p);
        item.setVariantId(p.getVariants().get(1).getId());
        item.setVariantLabel(p.getVariants().get(1).getLabel());
        item.setQuantity(1);
        assertEquals("Linen Shirt (Olive / L)", item.getProductName());
        item.setVariantLabel(null);
        assertEquals("Linen Shirt", item.getProductName());
    }
}
