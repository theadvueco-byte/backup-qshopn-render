package com.synix.uwait_backend.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.synix.uwait_backend.model.Product;
import com.synix.uwait_backend.model.ProductSpecification;
import com.synix.uwait_backend.model.ProductVariant;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.*;

/**
 * Reads and checks the optional product details the owner sends with a product:
 * brand, country of origin, manufacturer, the variant options (for example Colour and Size)
 * with their stock, and the specifications list. Everything here is optional.
 */
@Service
public class ProductDetailsService {

    public static final int MAX_VARIANTS = 100;
    public static final int MAX_SPECS = 30;
    private static final BigDecimal MAX_PRICE = new BigDecimal("99999999");
    private static final int MAX_STOCK = 1_000_000;

    private final ObjectMapper mapper = new ObjectMapper();

    /** One variant row as the owner's form sends it. */
    public static class VariantInput {
        public Long id;
        public String option1;
        public String option2;
        public String sku;
        public BigDecimal mrpPrice;
        public BigDecimal sellingPrice;
        public Integer stock;
        public Integer imageIndex;
    }

    /** One specification row as the owner's form sends it. */
    public static class SpecInput {
        public String name;
        public String value;
    }

    /** null means "not sent, leave as it is"; an empty text clears the value. */
    private static String clean(String value, int max, String label) {
        if (value == null) return null;
        String t = value.trim();
        if (t.length() > max) {
            throw new IllegalArgumentException(label + " must be " + max + " characters or fewer");
        }
        return t;
    }

    /** Brand, country of origin and manufacturer. A null argument leaves that field as it is. */
    public void applyBasics(Product p, String brand, String countryOfOrigin, String manufacturer) {
        String b = clean(brand, 80, "Brand");
        if (b != null) p.setBrand(b.isEmpty() ? null : b);
        String c = clean(countryOfOrigin, 60, "Country of origin");
        if (c != null) p.setCountryOfOrigin(c.isEmpty() ? null : c);
        String m = clean(manufacturer, 300, "Manufacturer details");
        if (m != null) p.setManufacturer(m.isEmpty() ? null : m);
    }

    /**
     * Saves the specification rows. A null text means "not sent" and changes nothing;
     * "[]" removes them all. Blank rows are skipped.
     */
    public void applySpecifications(Product p, String specsJson) {
        if (specsJson == null) return;
        List<SpecInput> rows;
        try {
            String json = specsJson.isBlank() ? "[]" : specsJson;
            rows = mapper.readValue(json, new TypeReference<List<SpecInput>>() {});
        } catch (Exception e) {
            throw new IllegalArgumentException("The specifications could not be read");
        }
        List<SpecInput> kept = new ArrayList<>();
        for (SpecInput r : rows) {
            String name = r == null || r.name == null ? "" : r.name.trim();
            String value = r == null || r.value == null ? "" : r.value.trim();
            if (name.isEmpty() && value.isEmpty()) continue;
            if (name.isEmpty() || value.isEmpty()) {
                throw new IllegalArgumentException("Each specification needs a name and a value");
            }
            if (name.length() > 60) throw new IllegalArgumentException("A specification name must be 60 characters or fewer");
            if (value.length() > 300) throw new IllegalArgumentException("A specification value must be 300 characters or fewer");
            kept.add(r);
        }
        if (kept.size() > MAX_SPECS) {
            throw new IllegalArgumentException("You can add up to " + MAX_SPECS + " specifications");
        }
        p.getSpecifications().clear();
        int order = 0;
        for (SpecInput r : kept) {
            ProductSpecification s = new ProductSpecification();
            s.setProduct(p);
            s.setAttributeName(r.name.trim());
            s.setAttributeValue(r.value.trim());
            s.setSortOrder(order++);
            p.getSpecifications().add(s);
        }
    }

    /**
     * Saves the variants. A null variantsJson means "not sent" and changes nothing; "[]" switches every variant off
     * (the product goes back to a single stock number). Rows that carry an id update that variant,
     * rows without an id are new, and a variant missing from the list is switched off (never deleted).
     *
     * @return true when the product now has variants (so its stock is the sum of theirs)
     */
    public boolean applyVariants(Product p, String option1Name, String option2Name, String variantsJson, int imageCount) {
        if (variantsJson == null) return p.hasVariants();

        List<VariantInput> inputs = readVariants(variantsJson);
        Map<Long, ProductVariant> existing = new HashMap<>();
        for (ProductVariant v : p.getVariants()) existing.put(v.getId(), v);

        if (inputs.isEmpty()) {
            for (ProductVariant v : p.getVariants()) v.setActive(false);
            p.setOption1Name(null);
            p.setOption2Name(null);
            return false;
        }

        String name1 = option1Name == null ? "" : option1Name.trim();
        String name2 = option2Name == null ? "" : option2Name.trim();
        if (name1.isEmpty()) throw new IllegalArgumentException("Give the first option a name, for example Size or Colour");
        if (name1.length() > 40 || name2.length() > 40) throw new IllegalArgumentException("An option name must be 40 characters or fewer");
        if (!name2.isEmpty() && name2.equalsIgnoreCase(name1)) throw new IllegalArgumentException("The two options need different names");
        if (inputs.size() > MAX_VARIANTS) throw new IllegalArgumentException("A product can have up to " + MAX_VARIANTS + " variants");

        Set<String> seen = new HashSet<>();
        Set<Long> keep = new HashSet<>();
        List<ProductVariant> ordered = new ArrayList<>();
        int order = 0;
        for (VariantInput in : inputs) {
            String o1 = in.option1 == null ? "" : in.option1.trim();
            String o2 = in.option2 == null ? "" : in.option2.trim();
            if (o1.isEmpty()) throw new IllegalArgumentException("Every variant needs a " + name1);
            if (!name2.isEmpty() && o2.isEmpty()) throw new IllegalArgumentException("Every variant needs a " + name2);
            if (name2.isEmpty()) o2 = "";
            if (o1.length() > 60 || o2.length() > 60) throw new IllegalArgumentException("An option value must be 60 characters or fewer");
            String key = (o1 + "|" + o2).toLowerCase(Locale.ROOT);
            if (!seen.add(key)) throw new IllegalArgumentException("The variant " + o1 + (o2.isEmpty() ? "" : " / " + o2) + " is listed twice");
            int stock = in.stock == null ? 0 : in.stock;
            if (stock < 0) throw new IllegalArgumentException("Variant stock cannot be negative");
            if (stock > MAX_STOCK) throw new IllegalArgumentException("Variant stock is too large");
            checkPrice(in.mrpPrice, "Variant MRP");
            checkPrice(in.sellingPrice, "Variant price");
            if (in.mrpPrice != null && in.sellingPrice != null && in.sellingPrice.compareTo(in.mrpPrice) > 0) {
                throw new IllegalArgumentException("A variant price cannot be above its MRP");
            }
            String sku = in.sku == null ? "" : in.sku.trim();
            if (sku.length() > 60) throw new IllegalArgumentException("A SKU must be 60 characters or fewer");
            if (in.imageIndex != null && (in.imageIndex < 0 || in.imageIndex >= Math.max(imageCount, 1))) {
                in.imageIndex = null;
            }

            ProductVariant v = in.id != null ? existing.get(in.id) : null;
            if (in.id != null && v == null) throw new IllegalArgumentException("A variant does not belong to this product");
            if (v == null) {
                v = new ProductVariant();
                v.setProduct(p);
                p.getVariants().add(v);
            }
            v.setOption1Value(o1);
            v.setOption2Value(o2.isEmpty() ? null : o2);
            v.setSku(sku.isEmpty() ? null : sku);
            v.setMrpPrice(in.mrpPrice);
            v.setSellingPrice(in.sellingPrice);
            v.setStock(stock);
            v.setImageIndex(in.imageIndex);
            v.setSortOrder(order++);
            v.setActive(true);
            if (v.getId() != null) keep.add(v.getId());
            ordered.add(v);
        }
        for (ProductVariant v : p.getVariants()) {
            if (v.getId() != null && !keep.contains(v.getId())) v.setActive(false);
        }
        p.setOption1Name(name1);
        p.setOption2Name(name2.isEmpty() ? null : name2);
        p.recalculateStockFromVariants();
        return true;
    }

    private List<VariantInput> readVariants(String json) {
        try {
            String text = json.isBlank() ? "[]" : json;
            List<VariantInput> list = mapper.readValue(text, new TypeReference<List<VariantInput>>() {});
            return list == null ? List.of() : list;
        } catch (Exception e) {
            throw new IllegalArgumentException("The variants could not be read");
        }
    }

    private static void checkPrice(BigDecimal price, String label) {
        if (price == null) return;
        if (price.compareTo(BigDecimal.ZERO) < 0 || price.compareTo(MAX_PRICE) > 0) {
            throw new IllegalArgumentException(label + " is not a valid amount");
        }
    }
}
