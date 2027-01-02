package com.synix.uwait_backend.dto;

import com.synix.uwait_backend.model.Product;
import com.synix.uwait_backend.model.ProductImage;
import com.synix.uwait_backend.model.Shop;
import com.synix.uwait_backend.model.subscription.SubscriptionPlan;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;

@Getter
@Setter
public class ProductResponse {

    private Long id;
    private String name;
    private String description;
    private BigDecimal mrpPrice;
    private BigDecimal sellingPrice;
    private Integer offerPercent;
    private BigDecimal deliveryCharge;

    private int stock;
    private boolean inStock;
    private boolean bestSeller;
    private boolean active;

    private List<String> imageUrls; // gallery
    private String deliveryDetails;
    private String highlights;
    private String warrantyInfo;

    // Payment visibility (PLAN CONTROLLED)
    private boolean allowUpi;
    private boolean allowCod;
    private boolean editPaymentMode;

    // Category info
    private Long categoryId;
    private String categoryName;

    // Optional details
    private String brand;
    private String countryOfOrigin;
    private String manufacturer;
    private String option1Name;
    private String option2Name;
    private List<VariantResponse> variants;
    private List<SpecResponse> specifications;

    /** One buyable variant (size, colour...) with its stock and the price the customer pays for it. */
    @Getter
    @Setter
    public static class VariantResponse {
        private Long id;
        private String option1;
        private String option2;
        private String label;
        private String sku;
        /** The price the customer pays: the variant's own price, or the product's price when it has none. */
        private BigDecimal mrpPrice;
        private BigDecimal sellingPrice;
        /** Only what the owner typed for this variant (empty = it follows the product's price); used by the owner's form. */
        private BigDecimal ownMrpPrice;
        private BigDecimal ownSellingPrice;
        private int stock;
        private boolean inStock;
        private Integer imageIndex;
    }

    /** One row of the product details table. */
    @Getter
    @Setter
    public static class SpecResponse {
        private String name;
        private String value;
    }

    public static ProductResponse from(Product product, Shop shop) {

        SubscriptionPlan plan = shop.getSubscription().getPlan();

        ProductResponse r = new ProductResponse();

        r.setId(product.getId());
        r.setName(product.getName());
        r.setDescription(product.getDescription());
        r.setMrpPrice(product.getMrpPrice());
        r.setSellingPrice(product.getSellingPrice());
        r.setOfferPercent(product.getOfferPercent());
        r.setDeliveryCharge(product.getDeliveryCharge());

        r.setStock(product.getStock());
        r.setActive(product.isActive());
        r.setInStock(product.isInStock());
        r.setBestSeller(product.isBestSeller());

        List<ProductImage> images = product.getImages()
                .stream()
                .sorted(Comparator.comparingInt(ProductImage::getOrderIndex))
                .toList();

        r.setImageUrls(
                images.stream()
                        .map(ProductImage::getImageUrl)
                        .toList()
        );


        r.setDeliveryDetails(product.getDeliveryDetails());
        r.setHighlights(product.getHighlights());
        r.setWarrantyInfo(product.getWarrantyInfo());

        r.setAllowUpi(
                plan.hasProductPaymentControl()
                        ? product.isAllowUpi()
                        : plan.isUpiAllowed()
        );

        r.setAllowCod(
                plan.hasProductPaymentControl()
                        ? product.isAllowCod()
                        : plan.isCodAllowed()
        );

        r.setEditPaymentMode(plan.hasProductPaymentControl());


        // ✅ Category
        if (product.getCategory() != null) {
            r.setCategoryId(product.getCategory().getId());
            r.setCategoryName(product.getCategory().getName());
        }

        r.setBrand(product.getBrand());
        r.setCountryOfOrigin(product.getCountryOfOrigin());
        r.setManufacturer(product.getManufacturer());

        List<com.synix.uwait_backend.model.ProductVariant> active = product.activeVariants();
        if (!active.isEmpty()) {
            r.setOption1Name(product.getOption1Name());
            r.setOption2Name(product.getOption2Name());
        }
        r.setVariants(active.stream().map(v -> {
            VariantResponse vr = new VariantResponse();
            vr.setId(v.getId());
            vr.setOption1(v.getOption1Value());
            vr.setOption2(v.getOption2Value());
            vr.setLabel(v.getLabel());
            vr.setSku(v.getSku());
            vr.setMrpPrice(v.getMrpPrice() != null ? v.getMrpPrice() : product.getMrpPrice());
            vr.setSellingPrice(v.getSellingPrice() != null ? v.getSellingPrice() : product.getSellingPrice());
            vr.setOwnMrpPrice(v.getMrpPrice());
            vr.setOwnSellingPrice(v.getSellingPrice());
            int vs = v.getStock() == null ? 0 : v.getStock();
            vr.setStock(vs);
            vr.setInStock(vs > 0);
            vr.setImageIndex(v.getImageIndex());
            return vr;
        }).toList());

        r.setSpecifications(product.getSpecifications().stream().map(s -> {
            SpecResponse sr = new SpecResponse();
            sr.setName(s.getAttributeName());
            sr.setValue(s.getAttributeValue());
            return sr;
        }).toList());

        return r;
    }
}
