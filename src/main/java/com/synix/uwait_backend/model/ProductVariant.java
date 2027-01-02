package com.synix.uwait_backend.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

/**
 * One buyable combination of a product, for example Colour "Olive" and Size "M".
 * It has its own stock, and optionally its own price and a picture (one of the product's images).
 * A variant is never deleted, only switched off, so old orders can still put their stock back.
 */
@Entity
@Table(
        name = "product_variants",
        indexes = @Index(name = "idx_variant_product", columnList = "product_id")
)
@Getter
@Setter
public class ProductVariant {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false)
    private Product product;

    /** Value of the product's first option (for example "Olive"). */
    @Column(nullable = false, length = 60)
    private String option1Value;

    /** Value of the product's second option (for example "M"); empty when the product has one option. */
    @Column(length = 60)
    private String option2Value;

    @Column(length = 60)
    private String sku;

    /** Own prices; empty means the variant uses the product's price. */
    @Column(precision = 12, scale = 2)
    private BigDecimal mrpPrice;

    @Column(precision = 12, scale = 2)
    private BigDecimal sellingPrice;

    @Column(nullable = false)
    private Integer stock = 0;

    /** Which of the product's pictures to show for this variant (0 = first); empty means none in particular. */
    private Integer imageIndex;

    @Column(nullable = false)
    private int sortOrder = 0;

    @Column(nullable = false)
    private boolean active = true;

    /** The text shown to the customer and saved on the order, for example "Olive / M". */
    @Transient
    public String getLabel() {
        if (option2Value != null && !option2Value.isBlank()) {
            return option1Value + " / " + option2Value;
        }
        return option1Value;
    }
}
