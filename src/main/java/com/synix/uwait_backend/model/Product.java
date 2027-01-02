package com.synix.uwait_backend.model;

import com.fasterxml.jackson.annotation.JsonBackReference;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.synix.uwait_backend.config.BooleanToIntegerConverter;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
@Entity
@Table(
        name = "products",
        indexes = {
                @Index(name = "idx_product_shop_active", columnList = "shop_id, active"),
                @Index(name = "idx_product_category_active", columnList = "category_id, active")
        }
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class Product {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String name;

    @Column(length = 1000)
    private String description;

    private BigDecimal mrpPrice;        // original price
    private BigDecimal sellingPrice;   // price after product offer
    private Integer offerPercent;      // optional

    @Column(name = "delivery_charge", precision = 10, scale = 2)
    private BigDecimal deliveryCharge;

    @Column(nullable = false)
    private Integer stock = 0;

    @Column(nullable = false)
    private int stockThreshold = 5;

    /* ================= FLAGS ================= */
    @Convert(converter = BooleanToIntegerConverter.class)
    @Column(nullable = false)
    private boolean active;

    @Convert(converter = BooleanToIntegerConverter.class)
    @Column(nullable = false)
    private boolean bestSeller;

    @Convert(converter = BooleanToIntegerConverter.class)
    @Column(nullable = false)
    private boolean allowUpi;

    @Convert(converter = BooleanToIntegerConverter.class)
    @Column(nullable = false)
    private boolean allowCod;

    @OneToMany(mappedBy = "product", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<ProductImage> images = new ArrayList<>();


    @Column(length = 500)
    private String deliveryDetails;

    @Column(length = 500)
    private String highlights;

    @Column(length = 300)
    private String warrantyInfo;

    /* ================= OPTIONAL DETAILS (brand, origin, options) ================= */
    @Column(length = 80)
    private String brand;

    @Column(length = 60)
    private String countryOfOrigin;

    /** Manufacturer, packer or importer name and address (an Indian listing rule). */
    @Column(length = 300)
    private String manufacturer;

    /** Names of the variant options, for example "Colour" and "Size". Empty when the product has no variants. */
    @Column(length = 40)
    private String option1Name;

    @Column(length = 40)
    private String option2Name;

    // BatchSize: a shop page with many products loads these for 50 products at a time, not one query per product
    @JsonIgnore
    @OneToMany(mappedBy = "product", cascade = CascadeType.ALL)
    @OrderBy("sortOrder ASC, id ASC")
    @org.hibernate.annotations.BatchSize(size = 50)
    private List<ProductVariant> variants = new ArrayList<>();

    @JsonIgnore
    @OneToMany(mappedBy = "product", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("sortOrder ASC, id ASC")
    @org.hibernate.annotations.BatchSize(size = 50)
    private List<ProductSpecification> specifications = new ArrayList<>();

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "category_id")
    @JsonBackReference
    private Category category;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "shop_id", nullable = false)
    @JsonBackReference
    private Shop shop;

    @OneToMany(mappedBy = "product", cascade = CascadeType.ALL)
    private List<ProductReview> reviews = new ArrayList<>();

    private LocalDateTime createdAt = LocalDateTime.now();
    @PrePersist
    protected void onCreate() {
        this.createdAt = LocalDateTime.now();
    }

    /** The variants that can be bought right now. */
    @Transient
    public List<ProductVariant> activeVariants() {
        if (variants == null) return List.of();
        return variants.stream().filter(ProductVariant::isActive).toList();
    }

    /** True when the customer must pick a variant (for example a size) before ordering. */
    @Transient
    public boolean hasVariants() {
        return !activeVariants().isEmpty();
    }

    /** With variants the product stock is the sum of their stocks, so the totals and alerts keep working. */
    public void recalculateStockFromVariants() {
        List<ProductVariant> active = activeVariants();
        if (!active.isEmpty()) {
            this.stock = active.stream().mapToInt(v -> v.getStock() == null ? 0 : v.getStock()).sum();
        }
    }

    @Transient
    public boolean isInStock() {
        return stock != null && stock > 0;
    }

}
