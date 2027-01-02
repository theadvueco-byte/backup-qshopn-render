package com.synix.uwait_backend.service;

import com.synix.uwait_backend.model.Product;
import com.synix.uwait_backend.model.ProductVariant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** The optional product details: brand, origin, specifications and variants. */
class ProductDetailsServiceTest {

    private ProductDetailsService service;
    private Product product;

    @BeforeEach
    void setUp() {
        service = new ProductDetailsService();
        product = new Product();
        product.setStock(7);
    }

    private static final String TWO_VARIANTS = "[{\"option1\":\"Olive\",\"option2\":\"M\",\"stock\":3,\"sku\":\"OL-M\"},"
            + "{\"option1\":\"Olive\",\"option2\":\"L\",\"stock\":10,\"sellingPrice\":849}]";

    private void assertRejected(String json, String part) {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> service.applyVariants(product, "Colour", "Size", json, 2));
        assertTrue(ex.getMessage().toLowerCase().contains(part.toLowerCase()), ex.getMessage());
    }

    @Test
    void brandOriginAndManufacturerAreSavedTrimmedAndAnEmptyTextClearsThem() {
        service.applyBasics(product, "  LENIN  ", "India", "Lenin Clothing, Chennai");
        assertEquals("LENIN", product.getBrand());
        assertEquals("India", product.getCountryOfOrigin());

        service.applyBasics(product, null, "", null);
        assertEquals("LENIN", product.getBrand());
        assertNull(product.getCountryOfOrigin());
        assertEquals("Lenin Clothing, Chennai", product.getManufacturer());
    }

    @Test
    void tooLongBasicsAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> service.applyBasics(product, "x".repeat(81), null, null));
        assertThrows(IllegalArgumentException.class, () -> service.applyBasics(product, null, "x".repeat(61), null));
        assertThrows(IllegalArgumentException.class, () -> service.applyBasics(product, null, null, "x".repeat(301)));
    }

    @Test
    void specificationsAreReplacedAndBlankRowsSkipped() {
        service.applySpecifications(product, "[{\"name\":\"Fabric\",\"value\":\"Linen\"},{\"name\":\" \",\"value\":\"\"},{\"name\":\"Fit\",\"value\":\"Regular\"}]");
        assertEquals(2, product.getSpecifications().size());
        assertEquals("Fabric", product.getSpecifications().get(0).getAttributeName());
        assertEquals(1, product.getSpecifications().get(1).getSortOrder());

        service.applySpecifications(product, "[{\"name\":\"Sleeve\",\"value\":\"Full\"}]");
        assertEquals(1, product.getSpecifications().size());

        service.applySpecifications(product, null);
        assertEquals(1, product.getSpecifications().size());

        service.applySpecifications(product, "[]");
        assertTrue(product.getSpecifications().isEmpty());
    }

    @Test
    void aSpecificationNeedsBothANameAndAValue() {
        assertThrows(IllegalArgumentException.class, () -> service.applySpecifications(product, "[{\"name\":\"Fabric\",\"value\":\"\"}]"));
        assertThrows(IllegalArgumentException.class, () -> service.applySpecifications(product, "not json"));
    }

    @Test
    void variantsAreCreatedAndTheProductStockBecomesTheirSum() {
        assertTrue(service.applyVariants(product, "Colour", "Size", TWO_VARIANTS, 2));

        assertEquals(2, product.getVariants().size());
        assertEquals("Olive / M", product.getVariants().get(0).getLabel());
        assertEquals("Colour", product.getOption1Name());
        assertEquals("Size", product.getOption2Name());
        assertEquals(13, product.getStock());
        assertTrue(product.hasVariants());
    }

    @Test
    void notSendingVariantsChangesNothing() {
        service.applyVariants(product, "Colour", "Size", TWO_VARIANTS, 2);
        assertTrue(service.applyVariants(product, null, null, null, 2));
        assertEquals(2, product.getVariants().size());
        assertEquals(13, product.getStock());
    }

    @Test
    void updatingKeepsTheSameVariantAndSwitchesOffOnesLeftOut() {
        service.applyVariants(product, "Colour", "Size", TWO_VARIANTS, 2);
        ProductVariant first = product.getVariants().get(0);
        ProductVariant second = product.getVariants().get(1);
        first.setId(11L);
        second.setId(12L);

        service.applyVariants(product, "Colour", "Size",
                "[{\"id\":11,\"option1\":\"Olive\",\"option2\":\"M\",\"stock\":9}]", 2);

        assertEquals(2, product.getVariants().size());
        assertTrue(first.isActive());
        assertEquals(9, first.getStock());
        assertFalse(second.isActive());
        assertEquals(9, product.getStock());
        assertEquals(1, product.activeVariants().size());
    }

    @Test
    void sendingAnEmptyListSwitchesAllVariantsOffAndKeepsTheProductsOwnStock() {
        service.applyVariants(product, "Colour", "Size", TWO_VARIANTS, 2);
        product.getVariants().get(0).setId(11L);
        product.getVariants().get(1).setId(12L);
        product.setStock(20);

        assertFalse(service.applyVariants(product, "Colour", "Size", "[]", 2));

        assertFalse(product.hasVariants());
        assertNull(product.getOption1Name());
        assertEquals(20, product.getStock());
    }

    @Test
    void oneOptionOnlyIsAllowed() {
        assertTrue(service.applyVariants(product, "Size", "", "[{\"option1\":\"S\",\"stock\":2},{\"option1\":\"M\",\"stock\":4}]", 1));
        assertNull(product.getOption2Name());
        assertEquals("S", product.getVariants().get(0).getLabel());
        assertEquals(6, product.getStock());
    }

    @Test
    void badVariantsAreRejectedWithAClearMessage() {
        assertRejected("[{\"option1\":\"\",\"option2\":\"M\",\"stock\":1}]", "needs a Colour");
        assertRejected("[{\"option1\":\"Olive\",\"option2\":\"\",\"stock\":1}]", "needs a Size");
        assertRejected("[{\"option1\":\"Olive\",\"option2\":\"M\",\"stock\":1},{\"option1\":\"olive\",\"option2\":\"m\",\"stock\":2}]", "listed twice");
        assertRejected("[{\"option1\":\"Olive\",\"option2\":\"M\",\"stock\":-1}]", "negative");
        assertRejected("[{\"option1\":\"Olive\",\"option2\":\"M\",\"stock\":1,\"mrpPrice\":500,\"sellingPrice\":600}]", "above its MRP");
        assertRejected("[{\"option1\":\"Olive\",\"option2\":\"M\",\"stock\":1,\"sellingPrice\":-5}]", "valid amount");
        assertRejected("[{\"id\":999,\"option1\":\"Olive\",\"option2\":\"M\",\"stock\":1}]", "does not belong");
        assertRejected("{bad", "could not be read");
    }

    @Test
    void theOptionNamesAreChecked() {
        assertThrows(IllegalArgumentException.class, () -> service.applyVariants(product, " ", "Size", TWO_VARIANTS, 2));
        assertThrows(IllegalArgumentException.class, () -> service.applyVariants(product, "Size", "size", TWO_VARIANTS, 2));
    }

    @Test
    void anImageNumberThatDoesNotExistIsDropped() {
        service.applyVariants(product, "Colour", "Size",
                "[{\"option1\":\"Olive\",\"option2\":\"M\",\"stock\":1,\"imageIndex\":4},{\"option1\":\"Navy\",\"option2\":\"M\",\"stock\":1,\"imageIndex\":1}]", 2);
        assertNull(product.getVariants().get(0).getImageIndex());
        assertEquals(1, product.getVariants().get(1).getImageIndex());
    }
}
