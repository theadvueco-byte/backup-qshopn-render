package com.synix.uwait_backend.model;

import com.fasterxml.jackson.annotation.JsonBackReference;
import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
@Entity
@Table(
        name = "order_items",
        indexes = {
                @Index(name = "idx_order_item_order", columnList = "order_id"),
                @Index(name = "idx_order_item_product", columnList = "product_id")
        }
)
@Getter
@Setter
public class OrderItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // REAL product reference
    @ManyToOne(optional = false,fetch = FetchType.EAGER)
    @JoinColumn(name = "product_id", nullable = false)
    private Product product;

    // Back reference
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "order_id")
    private Order order;

    private Integer quantity;

    // 🔥 PRICE SNAPSHOT (VERY IMPORTANT)
    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal unitPrice;


    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal totalPrice;

    // 🔹 Transient field to accept productId from JSON
    @Transient
    private Long productId;

    /** The variant that was bought, and its label at that time (for example "Olive / M"). Empty for a plain product. */
    @Column(name = "variant_id")
    private Long variantId;

    @Column(name = "variant_label", length = 130)
    private String variantLabel;

    // Optional helpers (DO NOT persist)
    /** The product name, with the chosen variant in brackets, so emails, invoices and lists all show it. */
    public String getProductName() {
        if (product == null) return null;
        return variantLabel != null && !variantLabel.isBlank()
                ? product.getName() + " (" + variantLabel + ")"
                : product.getName();
    }


}


