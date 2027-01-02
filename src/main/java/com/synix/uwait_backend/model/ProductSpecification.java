package com.synix.uwait_backend.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

/** One row of the "Product details" table, for example Fabric: Linen blend. */
@Entity
@Table(
        name = "product_specifications",
        indexes = @Index(name = "idx_spec_product", columnList = "product_id")
)
@Getter
@Setter
public class ProductSpecification {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false)
    private Product product;

    @Column(nullable = false, length = 60)
    private String attributeName;

    @Column(nullable = false, length = 300)
    private String attributeValue;

    @Column(nullable = false)
    private int sortOrder = 0;
}
